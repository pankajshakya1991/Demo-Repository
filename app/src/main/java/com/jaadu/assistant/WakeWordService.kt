package com.jaadu.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File

class WakeWordService : Service() {
    companion object {
        const val ACTION_START = "com.jaadu.assistant.WAKE_START"
        const val ACTION_PAUSE = "com.jaadu.assistant.WAKE_PAUSE"
        const val ACTION_STOP = "com.jaadu.assistant.WAKE_STOP"
        const val ACTION_WAKE_DETECTED = "com.jaadu.assistant.WAKE_DETECTED"
        const val ACTION_WAKE_ERROR = "com.jaadu.assistant.WAKE_ERROR"
        const val ACTION_WAKE_STOPPED = "com.jaadu.assistant.WAKE_STOPPED"
        private const val CHANNEL_ID = "jaadu_wake_mode"
        private const val NOTIFICATION_ID = 7104
        private const val SAMPLE_RATE = 16_000
    }

    @Volatile private var running = false
    @Volatile private var serviceStopping = false
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var worker: Thread? = null
    @Volatile private var spotter: KeywordSpotter? = null
    @Volatile private var stream: OnlineStream? = null
    private var lastWakeAt = 0L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val notification = buildNotification("Ready to listen for “Hey JAADU”")
        if (Build.VERSION.SDK_INT >= 29) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceStopping = true
                getSharedPreferences("jaadu_mobile", MODE_PRIVATE).edit().putBoolean("wake_enabled", false).putBoolean("wake_pending", false).apply()
                sendBroadcast(Intent(ACTION_WAKE_STOPPED).setPackage(packageName))
                stopCapture()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_PAUSE -> stopCapture()
            ACTION_START, null -> {
                getSharedPreferences("jaadu_mobile", MODE_PRIVATE).edit().putBoolean("wake_enabled", true).apply()
                startCapture()
            }
        }
        return START_NOT_STICKY
    }

    private fun startCapture() {
        if (running) return
        if (!WakeWordModelManager.isReady(this)) {
            sendBroadcast(Intent(ACTION_WAKE_ERROR).setPackage(packageName).putExtra("message", "Wake-word model is missing. Download it first."))
            stopSelf()
            return
        }
        running = true
        worker = Thread({ listenLoop() }, "JAADU-WakeWord").also { it.start() }
    }

    private fun listenLoop() {
        try {
            val dir = WakeWordModelManager.directory(this)
            val model = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = File(dir, "encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx").absolutePath,
                    decoder = File(dir, "decoder-epoch-12-avg-2-chunk-16-left-64.onnx").absolutePath,
                    joiner = File(dir, "joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx").absolutePath
                ),
                tokens = File(dir, "tokens.txt").absolutePath,
                modelType = "zipformer2",
                numThreads = 2,
                provider = "cpu"
            )
            val keywordFile = File(dir, "keywords.txt")
            BpeTokenizer.writeKeywordFile(listOf("HEY JAADU", "HEY JADU"), File(dir, "bpe.vocab"), keywordFile)
            val config = KeywordSpotterConfig(
                featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                modelConfig = model,
                keywordsFile = keywordFile.absolutePath,
                keywordsScore = 1.5f,
                keywordsThreshold = 0.25f
            )
            val kws = KeywordSpotter(config = config)
            spotter = kws
            val kwsStream = kws.createStream()
            stream = kwsStream

            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            check(minBuffer > 0) { "AudioRecord buffer size is unavailable." }
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, SAMPLE_RATE / 2 * 2)
            )
            check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone could not be initialized." }
            audioRecord = recorder
            recorder.startRecording()
            updateNotification("Listening for “Hey JAADU” · on-device")

            val buffer = ShortArray(1_600)
            while (running) {
                val count = recorder.read(buffer, 0, buffer.size)
                if (count <= 0) {
                    if (count == AudioRecord.ERROR_DEAD_OBJECT || count == AudioRecord.ERROR_INVALID_OPERATION) break
                    continue
                }
                val samples = FloatArray(count) { buffer[it] / 32768.0f }
                kwsStream.acceptWaveform(samples, sampleRate = SAMPLE_RATE)
                while (kws.isReady(kwsStream)) {
                    kws.decode(kwsStream)
                    val keyword = kws.getResult(kwsStream).keyword
                    if (keyword.isNotBlank()) {
                        kws.reset(kwsStream)
                        val now = System.currentTimeMillis()
                        if (now - lastWakeAt > 5_000L) {
                            lastWakeAt = now
                            onWakeDetected(keyword)
                            break
                        }
                    }
                }
            }
        } catch (error: Throwable) {
            sendBroadcast(Intent(ACTION_WAKE_ERROR).setPackage(packageName).putExtra("message", error.message ?: "Wake-word service failed."))
            getSharedPreferences("jaadu_mobile", MODE_PRIVATE).edit().putBoolean("wake_enabled", false).apply()
            stopSelf()
        } finally {
            running = false
            runCatching { audioRecord?.stop() }
            runCatching { audioRecord?.release() }
            audioRecord = null
            runCatching { stream?.release() }
            stream = null
            runCatching { spotter?.release() }
            spotter = null
            if (!serviceStopping) {
                val wakePending = getSharedPreferences("jaadu_mobile", MODE_PRIVATE).getBoolean("wake_pending", false)
                updateNotification(if (wakePending) "Wake word detected · tap to talk" else "Wake mode paused")
            }
        }
    }

    private fun onWakeDetected(keyword: String) {
        running = false
        getSharedPreferences("jaadu_mobile", MODE_PRIVATE).edit().putBoolean("wake_pending", true).apply()
        updateNotification("“Hey JAADU” detected · tap to talk")
        sendBroadcast(Intent(ACTION_WAKE_DETECTED).setPackage(packageName).putExtra("keyword", keyword))
    }

    private fun stopCapture() {
        running = false
        runCatching { audioRecord?.stop() }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "JAADU Wake Mode", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Visible notification while offline wake-word detection is active."
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val openPending = PendingIntent.getActivity(this, 7104, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stopIntent = Intent(this, WakeWordService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(this, 7105, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JAADU Wake Mode")
            .setContentText(message)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "STOP", stopPending)
            .build()
    }

    private fun updateNotification(message: String) {
        runCatching {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
        }
    }

    override fun onDestroy() {
        serviceStopping = true
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
