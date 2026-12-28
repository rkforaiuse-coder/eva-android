package com.rushikesh.eva.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.LinearProgressIndicator
import android.widget.Toast
import android.content.pm.PackageManager
import android.Manifest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rushikesh.eva.config.AppSettings
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.TextButton
import com.rushikesh.eva.config.ServerConfig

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
    var autoSpeak by remember(uiState.settings) { mutableStateOf(uiState.settings.autoSpeakOverlay) }
    var apiToken by remember(uiState.settings) { mutableStateOf(uiState.settings.apiToken) }
    var showToken by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = EvaColors.EvaBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = EvaColors.EvaBg,
                    titleContentColor = EvaColors.TextPrimary,
                    navigationIconContentColor = EvaColors.TextPrimary
                ),
                title = { Text("E.G. Settings", fontWeight = FontWeight.SemiBold) },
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
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = EvaColors.EvaSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(18.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statusLabel = when (uiState.serverOnline) {
                        true -> "Eva Server: Connected"
                        false -> "Eva Server: Offline"
                        null -> "Checking Server..."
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
            }

            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                    }.onFailure {
                        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EvaColors.EvaPrimary),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Set Eva as Default Digital Assistant", color = Color.Black, fontWeight = FontWeight.SemiBold)
            }

            Text(
                text = "OnePlus tip: Default assistant -> Eva nivad, ani 'Use text from screen' + 'Use screenshot' ON kar.",
                style = MaterialTheme.typography.bodySmall,
                color = EvaColors.TextMuted
            )

            HorizontalDivider(color = EvaColors.BorderSubtle)

            Text(
                text = "Connection Mode (1-Tap Fill)",
                style = MaterialTheme.typography.labelLarge,
                color = EvaColors.TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        workerUrl = ServerConfig.PUBLIC_WORKER_URL
                        honchoUrl = ServerConfig.PUBLIC_HONCHO_URL
                        liveKitUrl = ServerConfig.PUBLIC_LIVEKIT_URL
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EvaColors.EvaPrimary),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Public HTTPS (No VPN)", color = Color.Black, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        workerUrl = ServerConfig.DEFAULT_WORKER_URL
                        honchoUrl = ServerConfig.DEFAULT_HONCHO_URL
                        liveKitUrl = ServerConfig.DEFAULT_LIVEKIT_URL
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(0.85f)
                ) {
                    Text("Tailscale VPN", maxLines = 1)
                }
            }

            OutlinedTextField(
                value = apiToken,
                onValueChange = { apiToken = it },
                label = { Text("API Security Token (X-EG-Token)") },
                placeholder = { Text("Paste EG_API_TOKEN from VPS") },
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showToken = !showToken }) {
                        Text(if (showToken) "Hide" else "Show")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            OutlinedTextField(
                value = workerUrl,
                onValueChange = { workerUrl = it },
                label = { Text("Eva Worker HTTPS URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = honchoUrl,
                onValueChange = { honchoUrl = it },
                label = { Text("Honcho Memory URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = liveKitUrl,
                onValueChange = { liveKitUrl = it },
                label = { Text("LiveKit WSS URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = evaVoice,
                onValueChange = { evaVoice = it },
                label = { Text("Eva Voice (e.g. Aoede)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-Speak in Overlay", fontWeight = FontWeight.Medium, color = EvaColors.TextPrimary)
                    Text(
                        "Overlay reply alyavar /api/tts automatic play kar",
                        style = MaterialTheme.typography.bodySmall,
                        color = EvaColors.TextMuted
                    )
                }
                Switch(checked = autoSpeak, onCheckedChange = { autoSpeak = it })
            }

            // Offline Wake Word ("Hey Guru" / "Hey Eva") Card
            val wakeCtx = LocalContext.current
            val wakeState by com.rushikesh.eva.voice.WakeWordService.state.collectAsState()
            val wakeDl by com.rushikesh.eva.voice.WakeWordModelManager.downloadState.collectAsState()
            var wakeEnabled by remember { mutableStateOf(com.rushikesh.eva.voice.WakeWordService.isEnabled(wakeCtx)) }
            LaunchedEffect(Unit) {
                com.rushikesh.eva.voice.WakeWordModelManager.refreshState(wakeCtx)
            }
            Surface(
                color = EvaColors.EvaCard,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Offline Wake Word (Hey Guru / Hey Eva)",
                                fontWeight = FontWeight.SemiBold,
                                color = EvaColors.TextPrimary
                            )
                            Text(
                                "Phone lock astanahi direct voice call start hoil (Zero API key)",
                                style = MaterialTheme.typography.bodySmall,
                                color = EvaColors.TextMuted
                            )
                        }
                        Switch(
                            checked = wakeEnabled,
                            onCheckedChange = { on ->
                                if (on) {
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        wakeCtx, Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!hasMic) {
                                        Toast.makeText(wakeCtx, "Microphone permission allow kar aadhi.", Toast.LENGTH_SHORT).show()
                                    } else if (!com.rushikesh.eva.voice.WakeWordModelManager.isModelReady(wakeCtx)) {
                                        Toast.makeText(wakeCtx, "Downloading offline model (~36 MB)...", Toast.LENGTH_SHORT).show()
                                        com.rushikesh.eva.voice.WakeWordModelManager.downloadAndExtract(wakeCtx) { ok ->
                                            if (ok) {
                                                com.rushikesh.eva.voice.WakeWordService.setEnabled(wakeCtx, true)
                                            }
                                        }
                                        wakeEnabled = true
                                    } else {
                                        wakeEnabled = true
                                        com.rushikesh.eva.voice.WakeWordService.setEnabled(wakeCtx, true)
                                    }
                                } else {
                                    wakeEnabled = false
                                    com.rushikesh.eva.voice.WakeWordService.setEnabled(wakeCtx, false)
                                }
                            }
                        )
                    }

                    val statusLine = when {
                        wakeDl.isDownloading -> wakeDl.message
                        wakeState.running -> wakeState.statusText
                        wakeDl.isReady -> "Model ready (Off)"
                        else -> wakeDl.message.ifBlank { "Offline en-in model (~36 MB) download lagel" }
                    }
                    Text(
                        text = "Status: $statusLine",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (wakeState.listening) EvaColors.EvaPrimary else EvaColors.TextMuted
                    )

                    if (wakeDl.isDownloading) {
                        LinearProgressIndicator(
                            progress = { wakeDl.progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else if (!wakeDl.isReady) {
                        OutlinedButton(
                            onClick = { com.rushikesh.eva.voice.WakeWordModelManager.downloadAndExtract(wakeCtx) },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Download Offline Wake Model (~36 MB)")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        workerUrl = ServerConfig.DEFAULT_WORKER_URL
                        honchoUrl = ServerConfig.DEFAULT_HONCHO_URL
                        liveKitUrl = ServerConfig.DEFAULT_LIVEKIT_URL
                        onSave(
                            AppSettings(
                                workerBaseUrl = workerUrl,
                                honchoBaseUrl = honchoUrl,
                                liveKitFallbackUrl = liveKitUrl,
                                evaVoice = evaVoice,
                                guruVoice = uiState.settings.guruVoice,
                                autoSpeakOverlay = autoSpeak,
                                apiToken = apiToken.trim()
                            )
                        )
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reset HTTPS")
                }

                Button(
                    onClick = {
                        onSave(
                            AppSettings(
                                workerBaseUrl = workerUrl,
                                honchoBaseUrl = honchoUrl,
                                liveKitFallbackUrl = liveKitUrl,
                                evaVoice = evaVoice,
                                guruVoice = uiState.settings.guruVoice,
                                autoSpeakOverlay = autoSpeak,
                                apiToken = apiToken.trim()
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EvaColors.EvaPrimary),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save Settings", color = Color.Black, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = EvaColors.BorderSubtle)

            OutlinedButton(
                onClick = onClearChat,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = EvaColors.Danger),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Clear Local Eva Chat Cache")
            }
        }
    }
}
