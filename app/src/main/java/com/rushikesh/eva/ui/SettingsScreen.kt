package com.rushikesh.eva.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rushikesh.eva.config.AppSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onBack: () -> Unit,
    onSave: (AppSettings) -> Unit,
    onCheckHealth: () -> Unit,
    onClearChat: () -> Unit
) {
    val context = LocalContext.current
    var workerUrl by remember(uiState.settings) { mutableStateOf(uiState.settings.workerBaseUrl) }
    var honchoUrl by remember(uiState.settings) { mutableStateOf(uiState.settings.honchoBaseUrl) }
    var liveKitUrl by remember(uiState.settings) { mutableStateOf(uiState.settings.liveKitFallbackUrl) }
    var evaVoice by remember(uiState.settings) { mutableStateOf(uiState.settings.evaVoice) }
    var guruVoice by remember(uiState.settings) { mutableStateOf(uiState.settings.guruVoice) }
    var autoSpeak by remember(uiState.settings) { mutableStateOf(uiState.settings.autoSpeakOverlay) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = { Text("Eva Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val statusLabel = when (uiState.serverOnline) {
                    true -> "Server: Connected"
                    false -> "Server: Offline (Check Tailscale)"
                    null -> "Server: Checking..."
                }
                Text(
                    text = statusLabel,
                    color = when (uiState.serverOnline) {
                        true -> EvaColors.Success
                        false -> EvaColors.Danger
                        null -> EvaColors.TextMuted
                    },
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedButton(onClick = onCheckHealth) { Text("Test /health") }
            }

            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                    }.onFailure {
                        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Set Eva as Default Digital Assistant")
            }

            Text(
                text = "OnePlus tip: Default assistant -> Eva nivad, ani 'Use text from screen' + 'Use screenshot' ON kar.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            OutlinedTextField(
                value = workerUrl,
                onValueChange = { workerUrl = it },
                label = { Text("Worker Base URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = honchoUrl,
                onValueChange = { honchoUrl = it },
                label = { Text("Honcho Memory Base URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = liveKitUrl,
                onValueChange = { liveKitUrl = it },
                label = { Text("LiveKit Fallback WSS URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = evaVoice,
                    onValueChange = { evaVoice = it },
                    label = { Text("Eva Voice") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = guruVoice,
                    onValueChange = { guruVoice = it },
                    label = { Text("Guru Voice") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-Speak in Overlay", fontWeight = FontWeight.Medium)
                    Text(
                        "Overlay reply alyavar /api/tts automatic play kar",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = autoSpeak, onCheckedChange = { autoSpeak = it })
            }

            Button(
                onClick = {
                    onSave(
                        AppSettings(
                            workerBaseUrl = workerUrl,
                            honchoBaseUrl = honchoUrl,
                            liveKitFallbackUrl = liveKitUrl,
                            evaVoice = evaVoice,
                            guruVoice = guruVoice,
                            autoSpeakOverlay = autoSpeak
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Settings")
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider()

            OutlinedButton(
                onClick = onClearChat,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = EvaColors.Danger),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Clear Local ${uiState.persona.displayName} Chat Cache")
            }
        }
    }
}
