package com.meghna.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.net.URLEncoder

class MeghnaActionExecutor(private val context: Context) {

    fun executeAction(
        intentType: String,
        target: String,
        extra: String,
        language: String,
        onFeedback: (String) -> Unit
    ) {
        when (intentType.lowercase()) {
            "call" -> placeOrDialCall(target, language, onFeedback)
            "whatsapp" -> sendWhatsAppMessage(phoneOrName = target, message = extra, language = language, onFeedback = onFeedback)
            "open_app", "setting" -> openAppOrSetting(target, language, onFeedback)
            "alarm" -> setAlarmOrTimer(target = target, label = extra, language = language, onFeedback = onFeedback)
            "chat", "none", "" -> Unit
        }
    }

    fun lookupContactPhone(nameOrQuery: String): String? {
        val trimmed = nameOrQuery.trim()
        if (trimmed.isEmpty()) return null

        val digitsOnly = trimmed.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length >= 6 && digitsOnly.all { it.isDigit() || it == '+' }) {
            return digitsOnly
        }

        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) return null

        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(trimmed)
        )
        context.contentResolver.query(
            uri,
            arrayOf(ContactsContract.PhoneLookup.NUMBER),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(ContactsContract.PhoneLookup.NUMBER)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return null
    }

    private fun placeOrDialCall(
        target: String,
        language: String,
        onFeedback: (String) -> Unit
    ) {
        val resolvedPhone = lookupContactPhone(target)
        if (resolvedPhone.isNullOrBlank()) {
            onFeedback(
                if (language == "en") "I couldn't find a contact or number for $target."
                else "$target కోసం కాంటాక్ట్ లేదా నంబర్ దొరకలేదు."
            )
            return
        }

        val canDirectCall = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val callIntent = if (canDirectCall) {
            Intent(Intent.ACTION_CALL, Uri.parse("tel:$resolvedPhone"))
        } else {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$resolvedPhone"))
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(callIntent)
    }

    private fun sendWhatsAppMessage(
        phoneOrName: String,
        message: String,
        language: String,
        onFeedback: (String) -> Unit
    ) {
        val rawNumber = lookupContactPhone(phoneOrName) ?: phoneOrName
        val cleanPhone = rawNumber.filter { it.isDigit() }
        val encodedText = URLEncoder.encode(message.ifBlank { "Hello" }, "UTF-8")

        val uri = if (cleanPhone.length >= 10) {
            val normalized = if (cleanPhone.length == 10) "91$cleanPhone" else cleanPhone
            Uri.parse("https://wa.me/$normalized?text=$encodedText")
        } else {
            Uri.parse("https://wa.me/?text=$encodedText")
        }

        val waIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.whatsapp")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(waIntent)
        } catch (_: Exception) {
            val businessIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.whatsapp.w4b")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(businessIntent)
            } catch (_: Exception) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(
                    Intent.createChooser(shareIntent, "Send Message")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                onFeedback(
                    if (language == "en") "WhatsApp isn't installed, opened share options."
                    else "వాట్సాప్ అందుబాటులో లేదు, షేర్ ఆప్షన్ ఓపెన్ చేశాను."
                )
            }
        }
    }

    private fun openAppOrSetting(
        target: String,
        language: String,
        onFeedback: (String) -> Unit
    ) {
        val normalized = target.trim().lowercase()

        val systemSettingIntent = when {
            normalized.contains("wifi") || normalized.contains("wi-fi") ->
                Intent(Settings.ACTION_WIFI_SETTINGS)
            normalized.contains("bluetooth") ->
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            normalized.contains("sound") || normalized.contains("volume") ->
                Intent(Settings.ACTION_SOUND_SETTINGS)
            normalized.contains("battery") ->
                Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            normalized.contains("settings") ->
                Intent(Settings.ACTION_SETTINGS)
            else -> null
        }

        if (systemSettingIntent != null) {
            systemSettingIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(systemSettingIntent)
            return
        }

        val pm = context.packageManager
        pm.getLaunchIntentForPackage(target.trim())?.let { direct ->
            direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(direct)
            return
        }

        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val match = pm.queryIntentActivities(mainIntent, 0).firstOrNull { resolveInfo ->
            resolveInfo.loadLabel(pm).toString().contains(target.trim(), ignoreCase = true)
        }

        val pkg = match?.activityInfo?.packageName
        val launchIntent = pkg?.let { pm.getLaunchIntentForPackage(it) }
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
        } else {
            onFeedback(
                if (language == "en") "Couldn't find app $target."
                else "$target యాప్ కనిపించలేదు."
            )
        }
    }

    private fun setAlarmOrTimer(
        target: String,
        label: String,
        language: String,
        onFeedback: (String) -> Unit
    ) {
        if (target.startsWith("timer:", ignoreCase = true)) {
            val seconds = target.substringAfter(":").trim().toIntOrNull() ?: 60
            val timerIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Meghna Timer" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(timerIntent)
            } catch (_: Exception) {
                onFeedback(
                    if (language == "en") "Unable to set timer."
                    else "టైమర్ సెట్ చేయలేకపోయాను."
                )
            }
            return
        }

        val parts = target.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()
        val minute = parts.getOrNull(1)?.toIntOrNull()

        val alarmIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            if (hour != null && minute != null) {
                putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            }
            if (label.isNotBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(alarmIntent)
        } catch (_: Exception) {
            onFeedback(
                if (language == "en") "Unable to set alarm."
                else "అలారం సెట్ చేయలేకపోయాను."
            )
        }
    }
}
