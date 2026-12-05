package com.meghna.assistant

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaSessionManager
import android.view.KeyEvent

class MeghnaMediaController(private val context: Context) {

    fun controlPlayback(command: String): Boolean {
        val sessionManager =
            context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return false

        val listenerComponent = ComponentName(context, MeghnaAlertListenerService::class.java)
        val controllers = try {
            sessionManager.getActiveSessions(listenerComponent)
        } catch (_: SecurityException) {
            emptyList()
        }

        val targetController = controllers.firstOrNull() ?: return false
        val controls = targetController.transportControls

        return when (command.trim().lowercase()) {
            "play", "resume" -> {
                controls.play()
                true
            }
            "pause", "stop" -> {
                controls.pause()
                true
            }
            "next", "skip" -> {
                controls.skipToNext()
                true
            }
            "previous", "prev", "back" -> {
                controls.skipToPrevious()
                true
            }
            else -> {
                targetController.dispatchMediaButtonEvent(
                    KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                )
                true
            }
        }
    }
}

class MeghnaConversationMemory(private val maxTurns: Int = 10) {
    private val turns = ArrayDeque<Pair<String, String>>()

    fun addTurn(role: String, message: String) {
        if (message.isBlank()) return
        if (turns.size >= maxTurns * 2) {
            turns.removeFirst()
        }
        turns.addLast(role to message)
    }

    fun snapshot(): List<Pair<String, String>> = turns.toList()

    fun clear() {
        turns.clear()
    }
}
