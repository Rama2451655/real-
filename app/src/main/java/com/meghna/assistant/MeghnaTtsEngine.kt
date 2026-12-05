package com.meghna.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class MeghnaTtsEngine(
    context: Context,
    private val onSpeakingStateChanged: (isSpeaking: Boolean) -> Unit
) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var isReady = false
    private var pendingSpeak: Triple<String, String, (() -> Unit)?>? = null
    private val completionCallbacks = ConcurrentHashMap<String, () -> Unit>()

    override fun onInit(status: Int) {
        isReady = (status == TextToSpeech.SUCCESS)
        if (!isReady) return

        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post { onSpeakingStateChanged(true) }
            }

            override fun onDone(utteranceId: String?) {
                val cb = utteranceId?.let { completionCallbacks.remove(it) }
                mainHandler.post {
                    onSpeakingStateChanged(false)
                    cb?.invoke()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                val cb = utteranceId?.let { completionCallbacks.remove(it) }
                mainHandler.post {
                    onSpeakingStateChanged(false)
                    cb?.invoke()
                }
            }
        })

        pendingSpeak?.let { (text, lang, after) ->
            pendingSpeak = null
            speak(text, lang, after)
        }
    }

    fun speak(text: String, language: String, onComplete: (() -> Unit)? = null) {
        if (text.isBlank()) {
            onComplete?.invoke()
            return
        }
        if (!isReady) {
            pendingSpeak = Triple(text, language, onComplete)
            return
        }

        val utteranceId = UUID.randomUUID().toString()
        if (onComplete != null) {
            completionCallbacks[utteranceId] = onComplete
        }

        val locale = if (language == "en") Locale("en", "IN") else Locale("te", "IN")
        tts?.language = locale
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stop() {
        completionCallbacks.clear()
        tts?.stop()
        mainHandler.post { onSpeakingStateChanged(false) }
    }

    fun shutdown() {
        completionCallbacks.clear()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
