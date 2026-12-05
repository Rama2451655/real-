package com.meghna.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

class MeghnaSpeechManager(
    private val context: Context,
    private val onWakeDetected: (inlineCommand: String) -> Unit,
    private val onCommandCaptured: (transcript: String, candidates: List<String>) -> Unit,
    private val onSpeechError: (errorCode: Int, isListeningActive: Boolean) -> Unit
) {

    enum class Mode {
        WAKE_LISTENING,
        COMMAND_LISTENING
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var currentMode: Mode = Mode.WAKE_LISTENING
    private var preferredLanguage: String = "te"
    private var isRunning = false
    private var isPausedForTts = false
    private var lastProcessedText = ""
    private var lastProcessedAtMs = 0L

    private val wakeRegex = Regex(
        pattern = """\b(?:hey|ok|okay|hi|o)?\s*(?:meghna|meghana|megna|meghnas|meghanaa|mayna)\b[\s,:-]*""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun setPreferredLanguage(lang: String) {
        preferredLanguage = if (lang == "en") "en" else "te"
    }

    fun setPausedForTts(paused: Boolean) {
        isPausedForTts = paused
        if (paused) {
            stopRecognizerInternal()
        } else if (isRunning) {
            mainHandler.postDelayed({ startRecognizerInternal() }, 400L)
        }
    }

    fun startWakeListening(language: String = preferredLanguage) {
        preferredLanguage = language
        currentMode = Mode.WAKE_LISTENING
        isRunning = true
        if (!isPausedForTts) {
            startRecognizerInternal()
        }
    }

    fun startCommandListening(language: String = preferredLanguage) {
        preferredLanguage = language
        currentMode = Mode.COMMAND_LISTENING
        isRunning = true
        if (!isPausedForTts) {
            stopRecognizerInternal()
            mainHandler.postDelayed({ startRecognizerInternal() }, 150L)
        }
    }

    fun stopAll() {
        isRunning = false
        stopRecognizerInternal()
        recognizer?.destroy()
        recognizer = null
    }

    private fun startRecognizerInternal() {
        if (!isRunning || isPausedForTts) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(listener)
            }
        }

        val langTag = if (preferredLanguage == "en") "en-IN" else "te-IN"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)

            if (currentMode == Mode.COMMAND_LISTENING) {
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 500L)
            } else {
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
            }
        }

        try {
            recognizer?.startListening(intent)
        } catch (_: Exception) {
            scheduleRestart(700L)
        }
    }

    private fun stopRecognizerInternal() {
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        if (!isRunning || isPausedForTts) return
        mainHandler.postDelayed({ startRecognizerInternal() }, delayMs)
    }

    private fun isDuplicateRecently(text: String): Boolean {
        val now = System.currentTimeMillis()
        val norm = text.lowercase(Locale.ROOT).trim()
        val duplicate = norm == lastProcessedText && (now - lastProcessedAtMs) < 1800L
        if (!duplicate) {
            lastProcessedText = norm
            lastProcessedAtMs = now
        }
        return duplicate
    }

    private fun findWakeInCandidates(candidates: List<String>): Pair<Boolean, String> {
        for (item in candidates) {
            if (wakeRegex.containsMatchIn(item)) {
                val remainder = wakeRegex.replace(item, "").trim()
                return true to remainder
            }
        }
        return false to ""
    }

    private fun handleFinalCandidates(candidates: List<String>) {
        if (candidates.isEmpty() || isPausedForTts) return
        val primary = candidates.first()
        if (isDuplicateRecently(primary)) return

        when (currentMode) {
            Mode.WAKE_LISTENING -> {
                val (woke, inlineCmd) = findWakeInCandidates(candidates)
                if (woke) {
                    currentMode = Mode.COMMAND_LISTENING
                    onWakeDetected(inlineCmd)
                }
            }
            Mode.COMMAND_LISTENING -> {
                val cleanedCandidates = candidates.map { wakeRegex.replace(it, "").trim() }
                    .filter { it.isNotEmpty() }
                val bestText = cleanedCandidates.firstOrNull() ?: primary
                currentMode = Mode.WAKE_LISTENING
                onCommandCaptured(bestText, cleanedCandidates.ifEmpty { candidates })
            }
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            onSpeechError(error, isRunning && !isPausedForTts)
            val delay = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 400L
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 900L
                else -> 750L
            }
            scheduleRestart(delay)
        }

        override fun onResults(results: Bundle?) {
            val list = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                .orEmpty()

            handleFinalCandidates(list)
            if (isRunning && !isPausedForTts && currentMode == Mode.WAKE_LISTENING) {
                scheduleRestart(350L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (currentMode != Mode.WAKE_LISTENING || isPausedForTts) return
            val partials = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

            val (woke, inlineCmd) = findWakeInCandidates(partials)
            if (woke && !isDuplicateRecently("wake:$inlineCmd")) {
                stopRecognizerInternal()
                currentMode = Mode.COMMAND_LISTENING
                onWakeDetected(inlineCmd)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
