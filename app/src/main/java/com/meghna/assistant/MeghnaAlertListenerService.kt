package com.meghna.assistant

import android.content.ComponentName
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class MeghnaAlertListenerService : NotificationListenerService() {

    private var ttsEngine: MeghnaTtsEngine? = null
    private var lastAlertSignature = ""
    private var lastAlertElapsedMs = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        if (ttsEngine == null) {
            ttsEngine = MeghnaTtsEngine(applicationContext) {}
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            requestRebind(ComponentName(this, MeghnaAlertListenerService::class.java))
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName.orEmpty()
        if (pkg == packageName) return

        val extras = notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        val combined = "$title $text".trim()

        val isPaymentOrAlert = combined.contains("₹") ||
            combined.contains("INR", ignoreCase = true) ||
            combined.contains("paid", ignoreCase = true) ||
            combined.contains("received", ignoreCase = true) ||
            combined.contains("upi", ignoreCase = true) ||
            combined.contains("payment", ignoreCase = true)

        if (!isPaymentOrAlert) return

        val now = SystemClock.elapsedRealtime()
        if (combined == lastAlertSignature && (now - lastAlertElapsedMs) < 5000L) return
        lastAlertSignature = combined
        lastAlertElapsedMs = now

        val spoken = "కొత్త పేమెంట్ లేదా అలర్ట్ వచ్చింది. $title. $text"
        ttsEngine?.speak(spoken, "te")
    }

    override fun onDestroy() {
        ttsEngine?.shutdown()
        ttsEngine = null
        super.onDestroy()
    }
}
