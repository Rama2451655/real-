package com.meghna.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MeghnaVoiceForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var apiKeyStore: MeghnaApiKeyStore
    private lateinit var languageState: MeghnaLanguageState
    private lateinit var geminiService: MeghnaGeminiService
    private lateinit var ttsEngine: MeghnaTtsEngine
    private lateinit var actionExecutor: MeghnaActionExecutor
    private lateinit var mediaController: MeghnaMediaController
    private lateinit var conversationMemory: MeghnaConversationMemory
    private lateinit var speechManager: MeghnaSpeechManager

    companion object {
        const val CHANNEL_ID = "meghna_voice_channel"
        const val NOTIFICATION_ID = 1047
        const val ACTION_START = "com.meghna.assistant.START_LISTENING"
        const val ACTION_STOP = "com.meghna.assistant.STOP_LISTENING"
        const val EXTRA_API_KEY = "extra_gemini_api_key"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        apiKeyStore = MeghnaApiKeyStore(applicationContext)
        languageState = MeghnaLanguageState()
        geminiService = MeghnaGeminiService(apiKeyProvider = { apiKeyStore.getApiKey() })
        actionExecutor = MeghnaActionExecutor(applicationContext)
        mediaController = MeghnaMediaController(applicationContext)
        conversationMemory = MeghnaConversationMemory(maxTurns = 10)

        ttsEngine = MeghnaTtsEngine(applicationContext) { isSpeaking ->
            speechManager.setPausedForTts(isSpeaking)
            pushLiveState(
                visualState = if (isSpeaking) MeghnaVisualState.SPEAKING else MeghnaVisualState.LISTENING
            )
        }

        speechManager = MeghnaSpeechManager(
            context = applicationContext,
            onWakeDetected = { inlineCommand ->
                updateNotification(statusText())
                if (inlineCommand.isNotBlank()) {
                    pushLiveState(visualState = MeghnaVisualState.LISTENING, lastHeard = inlineCommand)
                    processUserCommand(inlineCommand)
                } else {
                    val greeting = if (languageState.activeLanguage == "en") {
                        "Yes, I'm listening."
                    } else {
                        "చెప్పండి, నేను వింటున్నాను."
                    }
                    pushLiveState(visualState = MeghnaVisualState.SPEAKING, lastReply = greeting)
                    ttsEngine.speak(greeting, languageState.activeLanguage) {
                        speechManager.startCommandListening(languageState.activeLanguage)
                    }
                }
            },
            onCommandCaptured = { transcript, _ ->
                pushLiveState(visualState = MeghnaVisualState.LISTENING, lastHeard = transcript)
                processUserCommand(transcript)
            },
            onSpeechError = { _, _ ->
                updateNotification(statusText())
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_API_KEY)?.takeIf { it.isNotBlank() }?.let { customKey ->
            apiKeyStore.saveApiKey(customKey)
        }

        when (intent?.action) {
            ACTION_STOP -> {
                speechManager.stopAll()
                pushLiveState(visualState = MeghnaVisualState.IDLE, running = false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val notification = buildNotification(statusText())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                pushLiveState(visualState = MeghnaVisualState.LISTENING, running = true)
                speechManager.startWakeListening(languageState.activeLanguage)
            }
        }
        return START_STICKY
    }

    private fun processUserCommand(command: String) {
        val decision = languageState.evaluateUserInput(command)
        speechManager.setPreferredLanguage(decision.language)
        updateNotification(statusText())
        pushLiveState()

        if (decision.confirmationText != null && decision.isPureLanguageSwitch) {
            conversationMemory.addTurn("user", command)
            conversationMemory.addTurn("model", decision.confirmationText)
            pushLiveState(
                visualState = MeghnaVisualState.SPEAKING,
                lastReply = decision.confirmationText
            )
            ttsEngine.speak(decision.confirmationText, decision.language) {
                speechManager.startWakeListening(decision.language)
            }
            return
        }

        serviceScope.launch {
            val response = geminiService.sendCommand(
                userText = command,
                language = decision.language,
                history = conversationMemory.snapshot()
            )

            conversationMemory.addTurn("user", command)
            if (response.replyText.isNotBlank()) {
                conversationMemory.addTurn("model", response.replyText)
            }

            pushLiveState(
                visualState = MeghnaVisualState.SPEAKING,
                lastReply = response.replyText
            )

            ttsEngine.speak(response.replyText, decision.language) {
                speechManager.startWakeListening(decision.language)
            }

            if (response.intent.equals("media", ignoreCase = true)) {
                val handled = mediaController.controlPlayback(response.target)
                if (!handled) {
                    val msg = if (decision.language == "en") {
                        "Please enable Notification Listener access to control media."
                    } else {
                        "మీడియా కంట్రోల్ కోసం నోటిఫికేషన్ యాక్సెస్ అనుమతి ఇవ్వండి."
                    }
                    pushLiveState(visualState = MeghnaVisualState.SPEAKING, lastReply = msg)
                    ttsEngine.speak(msg, decision.language)
                }
            } else {
                actionExecutor.executeAction(
                    intentType = response.intent,
                    target = response.target,
                    extra = response.extra,
                    language = decision.language,
                    onFeedback = { feedback ->
                        pushLiveState(visualState = MeghnaVisualState.SPEAKING, lastReply = feedback)
                        ttsEngine.speak(feedback, decision.language)
                    }
                )
            }
        }
    }

    private fun pushLiveState(
        visualState: MeghnaVisualState? = null,
        lastHeard: String? = null,
        lastReply: String? = null,
        running: Boolean = true
    ) {
        MeghnaUiStateBus.update { current ->
            current.copy(
                isServiceRunning = running,
                visualState = visualState ?: current.visualState,
                activeLanguage = languageState.activeLanguage,
                lastHeardText = lastHeard ?: current.lastHeardText,
                lastReplyText = lastReply ?: current.lastReplyText
            )
        }
    }

    private fun statusText(): String {
        return if (languageState.activeLanguage == "en") {
            "Meghna active • Mode: English"
        } else {
            "మేఘన సిద్ధంగా ఉంది • భాష: తెలుగు (Default)"
        }
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Meghna Voice Assistant",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Meghna listening for wake words and voice commands"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(status: String): Notification {
        val stopIntent = Intent(this, MeghnaVoiceForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            10,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Meghna AI")
            .setContentText(status)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPendingIntent)
            .build()
    }

    override fun onDestroy() {
        speechManager.stopAll()
        ttsEngine.shutdown()
        pushLiveState(visualState = MeghnaVisualState.IDLE, running = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
