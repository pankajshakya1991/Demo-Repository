package com.jaadu.assistant

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object WakeWordModelManager {
    private const val MODEL_DIR = "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01"
    private data class ModelFile(val name: String, val sha256: String, val url: String)

    private val files = listOf(
        ModelFile("encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx", "7d5a25fbc14b423074fe0c58e1be388ccf3f1a815c649980232a0c47f81875e4", "https://huggingface.co/mobilebytesensei/sherpa-onnx-kws-zipformer-gigaspeech-3.3M/resolve/main/encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx?download=true"),
        ModelFile("decoder-epoch-12-avg-2-chunk-16-left-64.onnx", "f61ebd3eed3773a44d088d53dfae92dbb6aec4839f4dcaee2d402414741663a3", "https://huggingface.co/mobilebytesensei/sherpa-onnx-kws-zipformer-gigaspeech-3.3M/resolve/main/decoder-epoch-12-avg-2-chunk-16-left-64.onnx?download=true"),
        ModelFile("joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx", "eae9da0c7e1e6c6a3f4cc42d167899c388f6c6701b94cb96320e4f55df79624c", "https://huggingface.co/mobilebytesensei/sherpa-onnx-kws-zipformer-gigaspeech-3.3M/resolve/main/joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx?download=true"),
        ModelFile("tokens.txt", "fd2ded4050a55d2b1578870ba8697d02371980217806b7558bd0a5cc60f3ba53", "https://huggingface.co/mobilebytesensei/sherpa-onnx-kws-zipformer-gigaspeech-3.3M/resolve/main/tokens.txt?download=true"),
        ModelFile("bpe.vocab", "803718d32d9858e47a5f764ae58c538ea370ecb5db3d58e98a8cda0b31bf4111", "https://huggingface.co/ipsilondev/sherpa-onnx-kws-zipformer/resolve/main/en/bpe.vocab?download=true")
    )

    fun directory(context: Context): File =
        File(File(context.filesDir, "wakeword"), MODEL_DIR)

    fun isReady(context: Context): Boolean {
        val dir = directory(context)
        return files.all { spec ->
            val file = File(dir, spec.name)
            file.isFile && file.length() > 0 && sha256(file) == spec.sha256
        }
    }

    fun ensureDownloaded(context: Context, onProgress: (String) -> Unit) {
        val dir = directory(context).apply { mkdirs() }
        files.forEachIndexed { index, spec ->
            val destination = File(dir, spec.name)
            if (destination.isFile && sha256(destination) == spec.sha256) {
                onProgress("Wake model " + (index + 1) + "/" + files.size + " already verified.")
                return@forEachIndexed
            }
            val temp = File(dir, spec.name + ".part")
            onProgress("Downloading wake model file " + (index + 1) + "/" + files.size + "…")
            val url = URL(spec.url)
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 90_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "JAADU-Android")
            }
            try {
                connection.connect()
                check(connection.responseCode in 200..299) { "Download failed for " + spec.name + ": HTTP " + connection.responseCode }
                connection.inputStream.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                check(sha256(temp) == spec.sha256) { "Checksum mismatch for " + spec.name + "; file rejected." }
                if (destination.exists()) destination.delete()
                check(temp.renameTo(destination)) { "Could not save " + spec.name + "." }
            } finally {
                connection.disconnect()
                if (temp.exists()) temp.delete()
            }
        }
        check(isReady(context)) { "Wake-word model verification did not complete." }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
