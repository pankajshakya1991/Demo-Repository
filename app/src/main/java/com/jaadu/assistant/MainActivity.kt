package com.jaadu.assistant

import android.Manifest
import androidx.fragment.app.FragmentActivity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Intent
import android.content.Context
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.PermissionRequest
import androidx.core.app.ActivityCompat
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.util.Locale

class MainActivity : FragmentActivity(), TextToSpeech.OnInitListener {
    private lateinit var web: WebView
    private lateinit var localAi: LocalAiEngine
    private lateinit var ownerAuth: OwnerAuth
    private lateinit var memoryStore: SecureMemoryStore
    @Volatile private var ownerSessionActive = false
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    @Volatile private var voiceSessionActive = false
    private var recognitionLanguages = listOf("hi-IN", "en-IN")
    private val modelPickerRequest = 52
    private val imagePickerRequest = 53
    @Volatile private var pendingImagePrompt = "Describe this image in Hindi."
    @Volatile private var pendingImageHistory = "[]"
    @Volatile private var pendingWakeStart = false
    private var wakeReceiverRegistered = false
    private val prefs by lazy { getSharedPreferences("jaadu_mobile", MODE_PRIVATE) }
    private val modelFile by lazy { File(filesDir, "models/jaadu-model.litertlm") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (
            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
        if (prefs.getBoolean("wake_enabled", false) && !isWakeWordServiceRunning()) {
            prefs.edit().putBoolean("wake_enabled", false).putBoolean("wake_pending", false).apply()
        }
        localAi = LocalAiEngine(this)
        ownerAuth = OwnerAuth(this)
        memoryStore = SecureMemoryStore(this)
        tts = TextToSpeech(this, this)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.settings.allowContentAccess = false
        web.settings.allowUniversalAccessFromFileURLs = false
        web.settings.allowFileAccessFromFileURLs = false
        web.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return true
                if (uri.scheme == "file" && uri.path?.startsWith("/android_asset/") == true) return false
                if (uri.scheme == "https" || uri.scheme == "http") {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                }
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    val allowed = request.resources.filter { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE }
                    if (allowed.isNotEmpty() && ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) request.grant(allowed.toTypedArray()) else request.deny()
                }
            }
        }
        web.addJavascriptInterface(JaaduBridge(), "Android")
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
        registerWakeReceiver()
        if (modelFile.exists()) {
            localAi.load(modelFile, prefs.getBoolean("vision_enabled", false)) { success, message ->
                web.post {
                    web.evaluateJavascript("window.jaaduModelChanged && window.jaaduModelChanged(\u0024{JSONObject.quote(message)}, \u0024success);", null)
                }
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("hi", "IN"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) tts?.language = Locale.US
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    pauseWakeWordService()
                    web.post { web.evaluateJavascript("window.jaaduSpeechStarted && window.jaaduSpeechStarted();", null) }
                }
                override fun onDone(utteranceId: String?) {
                    resumeWakeWordService()
                    web.post {
                        web.evaluateJavascript("window.jaaduSpeechFinished && window.jaaduSpeechFinished();", null)
                        if (voiceSessionActive) web.postDelayed({ if (voiceSessionActive) beginRecognition() }, 450)
                    }
                }
                override fun onError(utteranceId: String?) {
                    resumeWakeWordService()
                    web.post { web.evaluateJavascript("window.jaaduSpeechFinished && window.jaaduSpeechFinished();", null) }
                }
                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    resumeWakeWordService()
                    web.post { web.evaluateJavascript("window.jaaduSpeechFinished && window.jaaduSpeechFinished();", null) }
                }
            })
        }
    }

    private inner class JaaduBridge {
        @JavascriptInterface fun isOwnerPinConfigured(): Boolean = ownerAuth.isConfigured()
        @JavascriptInterface fun createOwnerPin(pin: String): Boolean = ownerAuth.create(pin)
        @JavascriptInterface fun verifyOwnerPin(pin: String): Boolean = ownerAuth.verify(pin)
        @JavascriptInterface fun isBiometricAvailable(): Boolean {
            val manager = BiometricManager.from(this@MainActivity)
            return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        }
        @JavascriptInterface fun authenticateBiometric() {
            runOnUiThread {
                if (!ownerAuth.isConfigured()) { sendToPageStatus("Create an owner PIN first."); return@runOnUiThread }
                if (!isBiometricAvailable()) { sendToPageStatus("No enrolled phone biometric is available. Use your JAADU PIN."); return@runOnUiThread }
                val prompt = BiometricPrompt(
                    this@MainActivity,
                    ContextCompat.getMainExecutor(this@MainActivity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            ownerSessionActive = true
                            localAi.resetConversation()
                            web.post { web.evaluateJavascript("window.jaaduBiometricUnlocked && window.jaaduBiometricUnlocked();", null) }
                        }
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            sendToPageStatus("Biometric sign-in cancelled or unavailable. Use your JAADU PIN.")
                        }
                        override fun onAuthenticationFailed() {
                            sendToPageStatus("Biometric not recognized. Try again or use your JAADU PIN.")
                        }
                    }
                )
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle("Unlock JAADU")
                    .setSubtitle("Confirm with your phone fingerprint or face authentication")
                    .setNegativeButtonText("Use JAADU PIN")
                    .build()
                prompt.authenticate(info)
            }
        }
        @JavascriptInterface fun loadHistory(): String = if (ownerSessionActive) memoryStore.load() else "[]"
        @JavascriptInterface fun saveHistory(json: String): Boolean =
            if (ownerSessionActive) memoryStore.save(json.take(1_000_000)) else false
        @JavascriptInterface fun beginOwnerSession() { ownerSessionActive = true; localAi.resetConversation() }
        @JavascriptInterface fun beginGuestSession() { ownerSessionActive = false; localAi.resetConversation() }
        @JavascriptInterface fun getSpeechLanguage(): String = prefs.getString("speech_language", "hi-IN") ?: "hi-IN"
        @JavascriptInterface fun isWakeWordReady(): Boolean = WakeWordModelManager.isReady(this@MainActivity)
        @JavascriptInterface fun isWakeWordEnabled(): Boolean = prefs.getBoolean("wake_enabled", false)
        @JavascriptInterface fun downloadWakeWordModel() {
            if (!ownerSessionActive) { sendToPageStatus("Owner access is required to install wake-word files."); return }
            Thread {
                try {
                    WakeWordModelManager.ensureDownloaded(this@MainActivity) { message -> sendToPageStatus(message) }
                    sendToPageStatus("Offline wake-word model downloaded and checksum-verified.")
                    web.post { web.evaluateJavascript("window.jaaduWakeModelChanged && window.jaaduWakeModelChanged(true);", null) }
                } catch (error: Throwable) {
                    sendToPageStatus("Wake-word download failed: " + (error.message ?: "unknown error"))
                }
            }.start()
        }
        @JavascriptInterface fun toggleWakeWord() {
            if (!ownerSessionActive) { sendToPageStatus("Owner access is required for Wake Mode."); return }
            runOnUiThread {
                if (prefs.getBoolean("wake_enabled", false)) stopWakeWordService()
                else startWakeWordWithPermissions()
            }
        }
        @JavascriptInterface fun setSpeechLanguage(language: String): String {
            val normalized = when (language.lowercase(Locale.ROOT)) {
                "en-in", "english" -> "en-IN"
                "auto" -> "auto"
                else -> "hi-IN"
            }
            prefs.edit().putString("speech_language", normalized).apply()
            return normalized
        }
        @JavascriptInterface fun speak(text: String) {
            runOnUiThread {
                val locale = if (text.any { it in '\u0900'..'\u097F' }) Locale("hi", "IN") else Locale("en", "IN")
                tts?.language = locale
                pauseWakeWordService()
                val speakResult = tts?.speak(text.take(3000), TextToSpeech.QUEUE_FLUSH, null, "jaadu_reply")
                if (speakResult != TextToSpeech.SUCCESS) resumeWakeWordService()
            }
        }
        @JavascriptInterface fun stopSpeaking() { runOnUiThread { tts?.stop() } }
        @JavascriptInterface fun startListening() {
            runOnUiThread {
                voiceSessionActive = true
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this@MainActivity, arrayOf(Manifest.permission.RECORD_AUDIO), 41)
                    return@runOnUiThread
                }
                beginRecognition()
            }
        }
        @JavascriptInterface fun stopVoiceSession() {
            runOnUiThread {
                voiceSessionActive = false
                runCatching { recognizer?.cancel(); recognizer?.destroy() }
                recognizer = null
                tts?.stop()
                resumeWakeWordService()
                web.evaluateJavascript("window.jaaduVoiceStopped && window.jaaduVoiceStopped();", null)
            }
        }
        @JavascriptInterface fun selectImage(prompt: String, historyJson: String) {
            runOnUiThread {
                if (!ownerSessionActive) { sendToPageStatus("Owner access is required for image analysis."); return@runOnUiThread }
                if (!localAi.isVisionReady()) {
                    sendToPageStatus("Vision model is not ready. Import the Gemma 3n multimodal model first.")
                    return@runOnUiThread
                }
                pendingImagePrompt = prompt.take(2000)
                pendingImageHistory = historyJson.take(100000)
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
                startActivityForResult(intent, imagePickerRequest)
            }
        }
        @JavascriptInterface fun selectModel() {
            runOnUiThread {
                if (!ownerSessionActive) { sendToPageStatus("Owner access is required to change the model."); return@runOnUiThread }
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                startActivityForResult(intent, modelPickerRequest)
            }
        }
        @JavascriptInterface fun modelStatus(): String {
            val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            val memoryInfo = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memoryInfo)
            val memory = memoryInfo.totalMem / (1024L * 1024L * 1024L)
            return JSONObject().put("ready", localAi.isReady())
                .put("modelExists", modelFile.exists())
                .put("ramGb", memory)
                .put("recommendedRamGb", 6)
                .put("visionReady", localAi.isVisionReady())
                .put("modelName", prefs.getString("model_name", "No model selected"))
                .toString()
        }
        private fun findInstalledApp(query: String): android.content.pm.ApplicationInfo? {
            val wanted = query.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
            if (wanted.isBlank()) return null
            val apps = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
            return apps.mapNotNull { info ->
                val label = packageManager.getApplicationLabel(info).toString()
                val normalized = label.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
                Triple(info, normalized, label)
            }.firstOrNull { it.second == wanted }?.first
                ?: apps.mapNotNull { info ->
                    val label = packageManager.getApplicationLabel(info).toString()
                    val normalized = label.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
                    if (normalized.contains(wanted) || wanted.contains(normalized)) Triple(info, normalized, label) else null
                }.sortedBy { it.second.length }.firstOrNull()?.first
        }
        private fun launchInstalledAppInternal(app: String): Boolean {
            if (!ownerSessionActive || app.length > 100) return false
            val target = findInstalledApp(app) ?: run {
                sendToPageStatus("I could not find an installed app named $app.")
                return false
            }
            val launch = packageManager.getLaunchIntentForPackage(target.packageName) ?: return false
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runOnUiThread {
                runCatching { startActivity(launch) }
                    .onFailure { sendToPageStatus("Could not open $app.") }
            }
            return true
        }
        @JavascriptInterface fun chat(message: String, historyJson: String) {
            val collaborate = AgentRegistry.shouldCollaborate(message)
            val profile = AgentRegistry.select(message)
            val activeTitle = if (collaborate) "Agent Army · Head + 4 specialists" else profile.title
            sendToPageStatus(activeTitle + " is working…")
            localAi.chat(message.take(12000), historyJson.take(100000), if (collaborate) "collaborate" else profile.id) { success, result ->
                runOnUiThread {
                    val callback = if (success) "jaaduAiReply" else "jaaduAiError"
                    web.evaluateJavascript("window.$callback && window.$callback(${JSONObject.quote(result)});", null)
                }
            }
        }
        @JavascriptInterface fun agentsStatus(): String {
            val agents = JSONArray()
            AgentRegistry.all().forEach { profile ->
                agents.put(JSONObject().put("id", profile.id).put("title", profile.title))
            }
            agents.put(JSONObject().put("id", "device").put("title", "Device Action Agent · confirmation gated"))
            agents.put(JSONObject().put("id", "wake").put("title", "Wake Agent · offline keyword spotting"))
            return agents.toString()
        }
        @JavascriptInterface fun openWebsite(url: String) {
            runOnUiThread {
                if ((url.startsWith("https://") || url.startsWith("http://")) && url.length < 2048) {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        .onFailure { sendToPageStatus("Could not open link") }
                }
            }
        }
        @JavascriptInterface fun launchApp(app: String): Boolean = launchInstalledAppInternal(app)
        @JavascriptInterface fun launchInstalledApp(app: String): Boolean = launchInstalledAppInternal(app)
        @JavascriptInterface fun offlineAnswer(question: String): String = OfflineBrain.answer(question.take(500))
        @JavascriptInterface fun closeJaadu() {
            runOnUiThread {
                stopWakeWordService()
                voiceSessionActive = false
                finishAndRemoveTask()
            }
        }
        @JavascriptInterface fun openInstalledAppSettings(app: String): Boolean {
            if (!ownerSessionActive) return false
            val target = findInstalledApp(app) ?: return false
            runOnUiThread {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Android app control")
                    .setMessage("Android does not let JAADU force-stop another app. Open its App Info page so you can stop it manually?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Open App Info") { _, _ ->
                        runCatching {
                            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${target.packageName}")))
                        }
                    }.show()
            }
            return true
        }
        @JavascriptInterface fun openSettings() {
            runOnUiThread { if (ownerSessionActive) startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) else sendToPageStatus("Owner access is required.") }
        }
        @JavascriptInterface fun openPhoneAction(action: String) {
            if (!ownerSessionActive) { sendToPageStatus("Owner access is required for phone controls."); return }
            val key = action.lowercase(Locale.ROOT)
            val title: String
            val intent: Intent = when (key) {
                "settings" -> { title = "Android Settings"; Intent(android.provider.Settings.ACTION_SETTINGS) }
                "wifi" -> { title = "Wi-Fi Settings"; Intent(android.provider.Settings.ACTION_WIFI_SETTINGS) }
                "bluetooth" -> { title = "Bluetooth Settings"; Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS) }
                "camera" -> { title = "Camera"; Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE) }
                "dialer" -> { title = "Phone Dialer"; Intent(Intent.ACTION_DIAL) }
                "maps" -> { title = "Maps"; Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=nearby places")) }
                "clock" -> { title = "Clock / Alarms"; Intent("android.intent.action.SHOW_ALARMS") }
                "calendar" -> { title = "Calendar"; Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time")) }
                "gallery" -> { title = "Gallery"; Intent(Intent.ACTION_PICK, android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI) }
                "contacts" -> { title = "Contacts"; Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.contacts/contacts")) }
                else -> { sendToPageStatus("This phone action is not allowed."); return }
            }
            runOnUiThread {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Confirm phone action")
                    .setMessage("JAADU wants to open $title. Continue?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Continue") { _, _ ->
                        runCatching { startActivity(intent) }
                            .onFailure { sendToPageStatus("$title is not available on this phone.") }
                    }
                    .show()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun isWakeWordServiceRunning(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == WakeWordService::class.java.name
        }
    }

    private fun startWakeWordWithPermissions() {
        if (!WakeWordModelManager.isReady(this)) {
            sendToPageStatus("Download the offline wake-word model first using GET WAKE.")
            return
        }
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingWakeStart = true
            ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.RECORD_AUDIO), 41)
            return
        }
        requestWakeNotificationPermissionOrStart()
    }

    private fun requestWakeNotificationPermissionOrStart() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingWakeStart = true
            ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 42)
            return
        }
        pendingWakeStart = false
        startWakeWordService()
    }

    private fun startWakeWordService() {
        runCatching {
            val intent = Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_START)
            ContextCompat.startForegroundService(this, intent)
            prefs.edit().putBoolean("wake_enabled", true).apply()
            sendToPageStatus("Wake Mode starting. Keep the ongoing notification visible.")
            web.post { web.evaluateJavascript("window.jaaduWakeChanged && window.jaaduWakeChanged(true);", null) }
        }.onFailure { sendToPageStatus("Could not start Wake Mode: " + (it.message ?: "unknown error")) }
    }

    private fun pauseWakeWordService() {
        if (prefs.getBoolean("wake_enabled", false)) {
            runCatching { startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_PAUSE)) }
        }
    }

    private fun resumeWakeWordService() {
        if (!voiceSessionActive && prefs.getBoolean("wake_enabled", false) && WakeWordModelManager.isReady(this)) {
            runCatching { startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_START)) }
        }
    }

    private fun stopWakeWordService() {
        prefs.edit().putBoolean("wake_enabled", false).putBoolean("wake_pending", false).apply()
        runCatching { startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP)) }
        sendToPageStatus("Wake Mode stopped.")
        web.post { web.evaluateJavascript("window.jaaduWakeChanged && window.jaaduWakeChanged(false);", null) }
    }

    private val wakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WakeWordService.ACTION_WAKE_DETECTED -> {
                    prefs.edit().putBoolean("wake_pending", false).apply()
                    voiceSessionActive = true
                    web.post { web.evaluateJavascript("window.jaaduWakeDetected && window.jaaduWakeDetected();", null) }
                    sendToPageStatus("Hey JAADU detected. Listening for your command…")
                    beginRecognition()
                }
                WakeWordService.ACTION_WAKE_ERROR -> { voiceSessionActive = false; sendToPageStatus(intent.getStringExtra("message") ?: "Wake Mode error."); web.post { web.evaluateJavascript("window.jaaduWakeChanged && window.jaaduWakeChanged(false);", null) } }
                WakeWordService.ACTION_WAKE_STOPPED -> web.post { web.evaluateJavascript("window.jaaduWakeChanged && window.jaaduWakeChanged(false);", null) }
            }
        }
    }

    private fun registerWakeReceiver() {
        if (wakeReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WakeWordService.ACTION_WAKE_DETECTED)
            addAction(WakeWordService.ACTION_WAKE_ERROR)
            addAction(WakeWordService.ACTION_WAKE_STOPPED)
        }
        ContextCompat.registerReceiver(this, wakeReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        wakeReceiverRegistered = true
    }

    // Keep the receiver registered while the Activity is backgrounded so an active
    // microphone foreground service can hand a detected wake word to the voice session.
    override fun onStart() { super.onStart() }
    override fun onStop() { super.onStop() }

    override fun onResume() {
        super.onResume()
        if (prefs.getBoolean("wake_pending", false)) {
            prefs.edit().putBoolean("wake_pending", false).apply()
            voiceSessionActive = true
            web.post { web.evaluateJavascript("window.jaaduWakeDetected && window.jaaduWakeDetected();", null) }
            beginRecognition()
        }
        val wakeEnabled = prefs.getBoolean("wake_enabled", false)
        web.post { web.evaluateJavascript("window.jaaduWakeChanged && window.jaaduWakeChanged($wakeEnabled);", null) }
    }

    private fun beginRecognition() {
        pauseWakeWordService()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            voiceSessionActive = false
            sendToPageStatus("Speech service unavailable. Enable Google Speech Services or install a Hindi/English speech recognition pack.")
            web.post { web.evaluateJavascript("window.jaaduVoiceStopped && window.jaaduVoiceStopped();", null) }
            resumeWakeWordService()
            return
        }
        val selected = prefs.getString("speech_language", "hi-IN") ?: "hi-IN"
        recognitionLanguages = if (selected == "en-IN") listOf("en-IN", "hi-IN") else listOf("hi-IN", "en-IN")
        startRecognitionAttempt(0)
    }

    private fun startRecognitionAttempt(attempt: Int) {
        if (attempt >= recognitionLanguages.size) {
            voiceSessionActive = false
            sendToPageStatus("Voice not detected. Check microphone permission and install Hindi/English speech recognition in phone settings, then try again.")
            web.post { web.evaluateJavascript("window.jaaduVoiceStopped && window.jaaduVoiceStopped();", null) }
            resumeWakeWordService()
            return
        }
        runCatching { recognizer?.cancel(); recognizer?.destroy() }
        val language = recognitionLanguages[attempt]
        val useOnDevice = attempt == 0 && Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        val instance = try {
            if (useOnDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            else SpeechRecognizer.createSpeechRecognizer(this)
        } catch (error: Throwable) {
            if (attempt + 1 < recognitionLanguages.size) {
                startRecognitionAttempt(attempt + 1)
            } else {
                voiceSessionActive = false
                sendToPageStatus("Speech service could not start: ${error.message ?: "unknown error"}")
                web.post { web.evaluateJavascript("window.jaaduVoiceStopped && window.jaaduVoiceStopped();", null) }
                resumeWakeWordService()
            }
            return
        }
        recognizer = instance
        sendToPageStatus("Listening in ${if (language == "hi-IN") "Hindi" else "English"}…")
        instance.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { sendToPageStatus("JARVIS · LISTENING") }
            override fun onBeginningOfSpeech() { sendToPageStatus("I’m listening…") }
            override fun onRmsChanged(rmsdB: Float) {
                val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                web.post { web.evaluateJavascript("window.jaaduAudioLevel && window.jaaduAudioLevel($level);", null) }
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { sendToPageStatus("Understanding your command…") }
            override fun onError(error: Int) {
                if (!voiceSessionActive) return
                if (error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                    sendToPageStatus("Still listening…")
                    web.postDelayed({ if (voiceSessionActive) startRecognitionAttempt(attempt) }, 450)
                } else if (attempt + 1 < recognitionLanguages.size) {
                    sendToPageStatus("Trying the alternate Hindi/English speech engine…")
                    web.postDelayed({ if (voiceSessionActive) startRecognitionAttempt(attempt + 1) }, 250)
                } else {
                    sendToPageStatus("Speech recognition error ($error). Retrying while voice mode remains on…")
                    web.postDelayed({ if (voiceSessionActive) startRecognitionAttempt(0) }, 900)
                }
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                if (!text.isNullOrBlank()) {
                    sendToPage(text)
                    if (!voiceSessionActive) resumeWakeWordService()
                } else if (voiceSessionActive) {
                    sendToPageStatus("I did not catch that. Still listening…")
                    web.postDelayed({ if (voiceSessionActive) startRecognitionAttempt(attempt) }, 350)
                } else {
                    resumeWakeWordService()
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) {
                    web.post { web.evaluateJavascript("window.jaaduNativePartialResult && window.jaaduNativePartialResult(${JSONObject.quote(text)});", null) }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
        }
        runCatching { instance.startListening(intent) }.onFailure {
            if (attempt + 1 < recognitionLanguages.size) startRecognitionAttempt(attempt + 1)
            else {
                voiceSessionActive = false
                sendToPageStatus("Could not start microphone recognition: ${it.message ?: "unknown error"}")
                web.post { web.evaluateJavascript("window.jaaduVoiceStopped && window.jaaduVoiceStopped();", null) }
                resumeWakeWordService()
            }
        }
    }

    private fun importModel(uri: Uri) {
        Thread {
            try {
                val name = queryDisplayName(uri) ?: "selected-model.litertlm"
                if (!name.endsWith(".litertlm", ignoreCase = true)) {
                    sendToPageStatus("Please select a LiteRT-LM .litertlm model file.")
                    return@Thread
                }
                val dir = File(filesDir, "models").apply { mkdirs() }
                val temp = File(dir, "jaadu-model.part")
                contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "Could not open selected model file." }
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                require(temp.length() >= 100_000_000L) { "The selected file is too small to be a full language model." }
                val magic = temp.inputStream().use { stream -> ByteArray(4).also { stream.read(it) } }
                require(String(magic, Charsets.US_ASCII) == "RTLM") { "This file is not a valid LiteRT-LM model bundle." }
                if (modelFile.exists()) modelFile.delete()
                check(temp.renameTo(modelFile)) { "Could not save the model in JAADU storage." }
                val enableVision = name.contains("gemma-3n", ignoreCase = true) || name.contains("gemma3n", ignoreCase = true)
                prefs.edit().putString("model_name", name).putBoolean("vision_enabled", enableVision).apply()
                localAi.load(modelFile, enableVision) { success, message ->
                    sendToPageStatus(message)
                    web.post { web.evaluateJavascript("window.jaaduModelChanged && window.jaaduModelChanged(${JSONObject.quote(message)}, $success);", null) }
                }
            } catch (error: Throwable) {
                sendToPageStatus("Model import failed: ${error.message ?: "unknown error"}")
            }
        }.start()
    }

    private fun prepareImage(uri: Uri): File {
        val source = contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Could not open selected image." }
            BitmapFactory.decodeStream(input)
        } ?: throw IllegalArgumentException("Selected file is not a supported image.")
        val scale = minOf(1f, 1024f / source.width, 1024f / source.height)
        val target = if (scale < 1f) {
            Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true)
        } else source
        val output = File(cacheDir, "jaadu-vision-${System.currentTimeMillis()}.png")
        try {
            output.outputStream().use { stream ->
                check(target.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "Could not encode selected image." }
            }
        } finally {
            if (target !== source) target.recycle()
            source.recycle()
        }
        return output
    }

    private fun queryDisplayName(uri: Uri): String? {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
        return null
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == modelPickerRequest && resultCode == RESULT_OK) {
            data?.data?.let { importModel(it) }
        } else if (requestCode == imagePickerRequest && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                Thread {
                    try {
                        val imageFile = prepareImage(uri)
                        localAi.chatWithImage(pendingImagePrompt, imageFile, pendingImageHistory) { success, result ->
                            imageFile.delete()
                            runOnUiThread {
                                val callback = if (success) "jaaduAiReply" else "jaaduAiError"
                                web.evaluateJavascript("window.$callback && window.$callback(${JSONObject.quote(result)});", null)
                            }
                        }
                    } catch (error: Throwable) {
                        sendToPageStatus("Could not read image: ${error.message ?: "unknown error"}")
                    }
                }.start()
            }
        }
    }

    private fun sendToPage(value: String) {
        web.post { web.evaluateJavascript("window.jaaduNativeResult && window.jaaduNativeResult(${JSONObject.quote(value)});", null) }
    }
    private fun sendToPageStatus(value: String) {
        web.post { web.evaluateJavascript("window.jaaduNativeStatus && window.jaaduNativeStatus(${JSONObject.quote(value)});", null) }
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            if (pendingWakeStart) requestWakeNotificationPermissionOrStart() else beginRecognition()
        } else if (requestCode == 41) {
            pendingWakeStart = false
            voiceSessionActive = false
            sendToPageStatus("Microphone permission denied. Allow microphone access in Android App permissions.")
            web.post { web.evaluateJavascript("window.jaaduVoiceStopped && window.jaaduVoiceStopped();", null) }
        } else if (requestCode == 42) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && pendingWakeStart) {
                pendingWakeStart = false
                startWakeWordService()
            } else {
                pendingWakeStart = false
                sendToPageStatus("Notification permission is needed to show the Wake Mode foreground notification.")
            }
        }
    }
    override fun onDestroy() {
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        if (wakeReceiverRegistered) {
            runCatching { unregisterReceiver(wakeReceiver) }
            wakeReceiverRegistered = false
        }
        localAi.close()
        web.destroy()
        super.onDestroy()
    }
}
