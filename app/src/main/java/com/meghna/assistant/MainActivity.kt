package com.meghna.assistant

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private lateinit var apiKeyStore: MeghnaApiKeyStore

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.RECORD_AUDIO] == true) {
            startVoiceService()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        apiKeyStore = MeghnaApiKeyStore(this)
        syncServiceState()

        setContent {
            val liveStatus by MeghnaUiStateBus.state.collectAsState()
            val effectiveRunning = liveStatus.isServiceRunning || isVoiceServiceRunning()
            val effectiveVisualState = if (effectiveRunning) {
                liveStatus.visualState
            } else {
                MeghnaVisualState.IDLE
            }

            var apiKeyInput by remember { mutableStateOf(apiKeyStore.getApiKey()) }
            var showApiKey by remember { mutableStateOf(false) }

            MaterialTheme(colorScheme = darkColorScheme()) {
                MeghnaAnimatedBackground(visualState = effectiveVisualState) {
                    MeghnaMainScreen(
                        isRunning = effectiveRunning,
                        visualState = effectiveVisualState,
                        activeLanguage = liveStatus.activeLanguage,
                        lastHeardText = liveStatus.lastHeardText,
                        lastReplyText = liveStatus.lastReplyText,
                        apiKeyValue = apiKeyInput,
                        showApiKey = showApiKey,
                        onApiKeyChange = { apiKeyInput = it },
                        onToggleShowApiKey = { showApiKey = !showApiKey },
                        onSaveApiKey = {
                            val trimmed = apiKeyInput.trim()
                            apiKeyStore.saveApiKey(trimmed)
                            Toast.makeText(
                                this,
                                if (trimmed.isNotEmpty()) "Gemini API Key saved" else "API Key cleared",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onStart = {
                            val trimmed = apiKeyInput.trim()
                            if (trimmed.isBlank()) {
                                Toast.makeText(
                                    this,
                                    "Please enter and save your Gemini API Key first",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                apiKeyStore.saveApiKey(trimmed)
                                ensurePermissionsAndStart()
                            }
                        },
                        onStop = { stopVoiceService() },
                        onCallScreening = {
                            MeghnaCallScreeningService.createRoleRequestIntent(this)?.let {
                                startActivity(it)
                            }
                        },
                        onNotificationAccess = {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncServiceState()
    }

    private fun syncServiceState() {
        val running = isVoiceServiceRunning()
        MeghnaUiStateBus.update { current ->
            current.copy(
                isServiceRunning = running,
                visualState = if (running && current.visualState == MeghnaVisualState.IDLE) {
                    MeghnaVisualState.LISTENING
                } else if (!running) {
                    MeghnaVisualState.IDLE
                } else {
                    current.visualState
                }
            )
        }
    }

    private fun isVoiceServiceRunning(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        @Suppress("DEPRECATION")
        return am.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == MeghnaVoiceForegroundService::class.java.name
        }
    }

    private fun ensurePermissionsAndStart() {
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isEmpty()) {
            startVoiceService()
        } else {
            permissionsLauncher.launch(missing.toTypedArray())
        }
    }

    private fun startVoiceService() {
        val intent = Intent(this, MeghnaVoiceForegroundService::class.java).apply {
            action = MeghnaVoiceForegroundService.ACTION_START
            putExtra(MeghnaVoiceForegroundService.EXTRA_API_KEY, apiKeyStore.getApiKey())
        }
        ContextCompat.startForegroundService(this, intent)
        MeghnaUiStateBus.update {
            it.copy(isServiceRunning = true, visualState = MeghnaVisualState.LISTENING)
        }
    }

    private fun stopVoiceService() {
        val intent = Intent(this, MeghnaVoiceForegroundService::class.java).apply {
            action = MeghnaVoiceForegroundService.ACTION_STOP
        }
        startService(intent)
        MeghnaUiStateBus.update {
            it.copy(isServiceRunning = false, visualState = MeghnaVisualState.IDLE)
        }
    }
}

@Composable
fun MeghnaMainScreen(
    isRunning: Boolean,
    visualState: MeghnaVisualState,
    activeLanguage: String,
    lastHeardText: String,
    lastReplyText: String,
    apiKeyValue: String,
    showApiKey: Boolean,
    onApiKeyChange: (String) -> Unit,
    onToggleShowApiKey: () -> Unit,
    onSaveApiKey: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onCallScreening: () -> Unit,
    onNotificationAccess: () -> Unit
) {
    val stateLabel = when {
        !isRunning -> "Offline"
        visualState == MeghnaVisualState.SPEAKING -> "Speaking..."
        visualState == MeghnaVisualState.LISTENING -> "Listening..."
        else -> "Ready"
    }

    val languageLabel = if (activeLanguage == "en") {
        "English Mode"
    } else {
        "తెలుగు (Default)"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Meghna AI",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White
            )
            Text(
                text = "$stateLabel • $languageLabel",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF67E8F9)
            )
            Text(
                text = "Wake: \"Meghna\", \"Hey Meghna\", \"Ok Meghna\"",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MeghnaAnimatedOrbIcon(visualState = visualState, orbSize = 136.dp)

            if (lastHeardText.isNotBlank()) {
                Text(
                    text = "You: $lastHeardText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center
                )
            }
            if (lastReplyText.isNotBlank()) {
                Text(
                    text = "Meghna: $lastReplyText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFF5D0FE),
                    textAlign = TextAlign.Center
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = apiKeyValue,
                onValueChange = onApiKeyChange,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Gemini API Key") },
                placeholder = { Text("AIza...") },
                visualTransformation = if (showApiKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = onToggleShowApiKey) {
                        Icon(
                            imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (showApiKey) "Hide API Key" else "Show API Key"
                        )
                    }
                }
            )

            OutlinedButton(
                onClick = onSaveApiKey,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (apiKeyValue.isNotBlank()) "Save API Key" else "Clear API Key")
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onStart,
                    enabled = !isRunning,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Start Meghna")
                }
                OutlinedButton(
                    onClick = onStop,
                    enabled = isRunning,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Stop")
                }
            }

            OutlinedButton(
                onClick = onCallScreening,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Enable Call Screening Role")
            }

            OutlinedButton(
                onClick = onNotificationAccess,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Enable Payment & Media Listener")
            }
        }
    }
}
