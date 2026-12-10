package com.jaadu.assistant

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import org.json.JSONArray
import java.io.File
import java.util.concurrent.Executors

class LocalAiEngine(context: Context) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor()
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    @Volatile private var ready = false
    @Volatile private var visionReady = false

    fun isReady(): Boolean = ready
    fun isVisionReady(): Boolean = ready && visionReady

    /** Clears only the active chat context; the model stays loaded. */
    fun resetConversation() {
        executor.execute {
            runCatching { conversation?.close() }
            conversation = null
        }
    }

    fun load(modelFile: File, enableVision: Boolean = false, callback: (Boolean, String) -> Unit) {
        executor.execute {
            try {
                conversation?.close()
                conversation = null
                engine?.close()
                engine = null
                if (!modelFile.exists() || modelFile.length() < 100_000_000L) {
                    throw IllegalArgumentException("Model file is missing or too small.")
                }
                var candidate = Engine(
                    EngineConfig(
                        modelPath = modelFile.absolutePath,
                        backend = Backend.CPU(),
                        visionBackend = if (enableVision) Backend.GPU() else null,
                        cacheDir = appContext.cacheDir.absolutePath
                    )
                )
                var visionActive = enableVision
                try {
                    candidate.initialize()
                } catch (visionError: Throwable) {
                    if (!enableVision) throw visionError
                    runCatching { candidate.close() }
                    candidate = Engine(
                        EngineConfig(
                            modelPath = modelFile.absolutePath,
                            backend = Backend.CPU(),
                            cacheDir = appContext.cacheDir.absolutePath
                        )
                    )
                    candidate.initialize()
                    visionActive = false
                }
                engine = candidate
                ready = true
                visionReady = visionActive
                callback(true, if (visionActive) "On-device text and vision model loaded." else if (enableVision) "Text model loaded; this device could not initialize its vision accelerator." else "On-device text model loaded and ready.")
            } catch (error: Throwable) {
                ready = false
                visionReady = false
                callback(false, "Model could not be loaded: ${error.message ?: error.javaClass.simpleName}")
            }
        }
    }

    fun chat(message: String, historyJson: String, callback: (Boolean, String) -> Unit) {
        executor.execute {
            try {
                if (!ready || engine == null) {
                    throw IllegalStateException("No local AI model is loaded. Import a compatible .litertlm model first.")
                }
                val activeConversation = getOrCreateConversation(historyJson)
                val answer = activeConversation.sendMessage(message).toString().trim()
                if (answer.isBlank()) throw IllegalStateException("The local model returned an empty answer.")
                callback(true, answer)
            } catch (error: Throwable) {
                callback(false, "Local AI error: ${error.message ?: error.javaClass.simpleName}")
            }
        }
    }

    fun chatWithImage(message: String, imageFile: File, historyJson: String, callback: (Boolean, String) -> Unit) {
        executor.execute {
            try {
                if (!ready || engine == null) throw IllegalStateException("No local AI model is loaded.")
                if (!visionReady) throw IllegalStateException("This model is text-only or its vision accelerator is unavailable. Import a compatible Gemma 3n multimodal .litertlm model.")
                if (!imageFile.exists()) throw IllegalArgumentException("The selected image could not be prepared.")
                val activeConversation = getOrCreateConversation(historyJson)
                val response = activeConversation.sendMessage(
                    Contents.of(Content.ImageFile(imageFile.absolutePath), Content.Text(message))
                ).toString().trim()
                if (response.isBlank()) throw IllegalStateException("The local model returned an empty answer.")
                callback(true, response)
            } catch (error: Throwable) {
                callback(false, "Vision error: ${error.message ?: error.javaClass.simpleName}")
            }
        }
    }

    private fun getOrCreateConversation(historyJson: String): Conversation {
        if (conversation == null) {
            val config = ConversationConfig(
                systemInstruction = Contents.of(
                    "You are JAADU, a personal AI assistant. Reply naturally in the same language as the user (Hindi or English). Be thoughtful, reason carefully, help with planning and problem solving, and be honest when you do not know. Do not claim to have performed actions or searched the internet unless a tool actually did so. Keep answers clear and useful."
                ),
                initialMessages = parseHistory(historyJson)
            )
            conversation = engine!!.createConversation(config)
        }
        return conversation!!
    }

    private fun parseHistory(json: String): List<Message> {
        val array = runCatching { JSONArray(json) }.getOrElse { JSONArray() }
        val result = mutableListOf<Message>()
        val start = (array.length() - 12).coerceAtLeast(0)
        for (index in start until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val text = item.optString("text").take(4000)
            if (text.isBlank()) continue
            when (item.optString("role")) {
                "You" -> result.add(Message.user(text))
                "JAADU" -> result.add(Message.model(text))
            }
        }
        return result
    }

    fun close() {
        executor.execute {
            runCatching { conversation?.close() }
            runCatching { engine?.close() }
            conversation = null
            engine = null
            ready = false
            visionReady = false
        }
        executor.shutdown()
    }
}
