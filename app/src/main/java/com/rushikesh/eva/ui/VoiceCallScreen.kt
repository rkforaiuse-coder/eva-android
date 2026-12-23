package com.rushikesh.eva.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rushikesh.eva.voice.AudioOutputRoute
import com.rushikesh.eva.voice.CallStatus
import com.rushikesh.eva.voice.VoiceCallState
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun VoiceCallScreen(
    callState: VoiceCallState,
    onToggleMute: () -> Unit,
    onToggleMicMode: () -> Unit,
    onCycleAudioRoute: () -> Unit,
    onSendVision: (Bitmap) -> Unit,
    onMinimize: () -> Unit,
    onEndCall: () -> Unit,
    onRetryCall: () -> Unit
) {
    val cameraVision = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) onSendVision(bmp)
    }

    var elapsedSec by remember { mutableLongStateOf(0L) }
    LaunchedEffect(callState.status, callState.connectedAtMs) {
        if (callState.status == CallStatus.CONNECTED && callState.connectedAtMs > 0L) {
            while (true) {
                elapsedSec = ((System.currentTimeMillis() - callState.connectedAtMs) / 1000L).coerceAtLeast(0L)
                delay(1000)
            }
        } else {
            elapsedSec = 0L
        }
    }

    val pulse = rememberInfiniteTransition(label = "orb")
    val orbScale by pulse.animateFloat(
        initialValue = 0.94f,
        targetValue = if (callState.aiSpeaking || callState.userSpeaking) 1.14f else 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (callState.aiSpeaking) 550 else 1100),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    val timerText = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onMinimize) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Minimize")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = callState.persona.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (callState.status == CallStatus.CONNECTED) timerText else callState.statusText,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                FilterChip(
                    selected = callState.micMode == "strict",
                    onClick = onToggleMicMode,
                    label = { Text(if (callState.micMode == "strict") "Strict Mic" else "Normal Mic") }
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val orbColors = when {
                    callState.aiSpeaking -> listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                    callState.userSpeaking -> listOf(EvaColors.Success, MaterialTheme.colorScheme.primary)
                    else -> listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                }
                Box(
                    modifier = Modifier
                        .size(185.dp)
                        .scale(orbScale)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(orbColors)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(64.dp)
                    )
                }
                Spacer(Modifier.height(22.dp))
                Text(
                    text = callState.error ?: callState.statusText.ifBlank { "Ready" },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (callState.error != null) EvaColors.Danger else MaterialTheme.colorScheme.onSurface
                )
                callState.visionStatus?.let { vs ->
                    Spacer(Modifier.height(8.dp))
                    Text(vs, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                if (callState.status == CallStatus.ERROR) {
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = onRetryCall) { Text("Retry Call") }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallActionCircle(
                        icon = if (callState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        label = if (callState.isMuted) "Unmute" else "Mute",
                        active = callState.isMuted,
                        onClick = onToggleMute
                    )
                    CallActionCircle(
                        icon = when (callState.audioRoute) {
                            AudioOutputRoute.AUTO_BT -> Icons.Rounded.BluetoothAudio
                            AudioOutputRoute.SPEAKER -> Icons.Rounded.VolumeUp
                            AudioOutputRoute.EARPIECE -> Icons.Rounded.Hearing
                        },
                        label = callState.audioRoute.label.substringBefore(" "),
                        active = callState.audioRoute == AudioOutputRoute.SPEAKER,
                        onClick = onCycleAudioRoute
                    )
                    CallActionCircle(
                        icon = Icons.Rounded.CameraAlt,
                        label = "Vision",
                        active = false,
                        onClick = { cameraVision.launch(null) }
                    )
                }
                Spacer(Modifier.height(24.dp))
                IconButton(
                    onClick = onEndCall,
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(EvaColors.Danger)
                ) {
                    Icon(Icons.Rounded.CallEnd, "End Call", tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }
        }
    }
}

@Composable
private fun CallActionCircle(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Icon(icon, label, tint = if (active) Color.Black else Color.White)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
