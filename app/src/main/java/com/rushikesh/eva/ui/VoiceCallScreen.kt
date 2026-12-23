package com.rushikesh.eva.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rushikesh.eva.voice.AudioOutputRoute
import com.rushikesh.eva.voice.CallStatus
import com.rushikesh.eva.voice.ScreenShareService
import com.rushikesh.eva.voice.VoiceCallState
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.sin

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
    val context = LocalContext.current
    val isScreenSharing by ScreenShareService.isSharing.collectAsState()
    var cameraEnabled by remember { mutableStateOf(false) }
    var useFrontCamera by remember { mutableStateOf(false) }

    val screenShareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            cameraEnabled = false
            ScreenShareService.start(context, res.resultCode, data)
        }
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

    val timerText = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EvaColors.EvaBg)
    ) {
        if (cameraEnabled) {
            LiveCameraPreview(
                useFrontCamera = useFrontCamera,
                isConnected = callState.status == CallStatus.CONNECTED,
                onFrameCaptured = onSendVision,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.55f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.78f)
                            )
                        )
                    )
            )
        } else {
            EvaAuroraBackdrop(
                aiSpeaking = callState.aiSpeaking,
                userSpeaking = callState.userSpeaking,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onMinimize,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(EvaColors.EvaSurface.copy(alpha = 0.75f))
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Minimize", tint = EvaColors.TextPrimary)
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = EvaColors.EvaSurface.copy(alpha = 0.8f),
                    modifier = Modifier.border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(50))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = EvaColors.EvaPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (callState.status == CallStatus.CONNECTED) "Eva Live • $timerText" else "Eva Live",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = EvaColors.TextPrimary
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (cameraEnabled) {
                        IconButton(
                            onClick = { useFrontCamera = !useFrontCamera },
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(EvaColors.EvaSurface.copy(alpha = 0.75f))
                        ) {
                            Icon(Icons.Rounded.FlipCameraAndroid, "Flip Camera", tint = EvaColors.TextPrimary)
                        }
                    }
                    IconButton(
                        onClick = onCycleAudioRoute,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(EvaColors.EvaSurface.copy(alpha = 0.75f))
                    ) {
                        val routeIcon = when (callState.audioRoute) {
                            AudioOutputRoute.AUTO_BT -> Icons.Rounded.BluetoothAudio
                            AudioOutputRoute.SPEAKER -> Icons.Rounded.VolumeUp
                            AudioOutputRoute.EARPIECE -> Icons.Rounded.Hearing
                        }
                        Icon(routeIcon, "Audio Route", tint = EvaColors.TextPrimary)
                    }
                }
            }

            // Center status / badges
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (isScreenSharing) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = EvaColors.EvaPrimary.copy(alpha = 0.18f),
                        modifier = Modifier.border(1.dp, EvaColors.EvaPrimary, RoundedCornerShape(50))
                    ) {
                        Text(
                            text = "Screen sharing active • Eva can see your screen",
                            color = EvaColors.EvaPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }

                if (!cameraEnabled) {
                    val stateLabel = when {
                        callState.error != null -> callState.error
                        callState.aiSpeaking -> "Eva boltey..."
                        callState.userSpeaking -> "Aikatey..."
                        callState.status == CallStatus.CONNECTED -> "Bola, mi aikatey"
                        else -> callState.statusText.ifBlank { "Connecting..." }
                    }
                    Text(
                        text = stateLabel,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Medium,
                        color = if (callState.error != null) EvaColors.Danger else EvaColors.TextPrimary
                    )
                }

                callState.visionStatus?.let { vs ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = vs,
                        style = MaterialTheme.typography.labelMedium,
                        color = EvaColors.EvaPrimary
                    )
                }

                if (callState.status == CallStatus.ERROR) {
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onRetryCall,
                        colors = ButtonDefaults.buttonColors(containerColor = EvaColors.EvaPrimary)
                    ) {
                        Text("Retry Live", color = Color.Black, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Bottom 5-button Live dock
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    onClick = onToggleMicMode,
                    shape = RoundedCornerShape(50),
                    color = EvaColors.EvaSurface.copy(alpha = 0.72f),
                    modifier = Modifier.padding(bottom = 14.dp)
                ) {
                    Text(
                        text = if (callState.micMode == "strict") "Mic: Strict Noise Gate" else "Mic: Natural",
                        style = MaterialTheme.typography.labelSmall,
                        color = EvaColors.TextMuted,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiveDockButton(
                        icon = if (cameraEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        label = "Video",
                        active = cameraEnabled,
                        onClick = {
                            if (!cameraEnabled && isScreenSharing) {
                                ScreenShareService.stop(context)
                            }
                            cameraEnabled = !cameraEnabled
                        }
                    )

                    LiveDockButton(
                        icon = if (isScreenSharing) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                        label = "Screen",
                        active = isScreenSharing,
                        onClick = {
                            if (isScreenSharing) {
                                ScreenShareService.stop(context)
                            } else {
                                val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                screenShareLauncher.launch(mgr.createScreenCaptureIntent())
                            }
                        }
                    )

                    LiveDockButton(
                        icon = if (callState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        label = if (callState.isMuted) "Muted" else "Mic",
                        active = callState.isMuted,
                        onClick = onToggleMute
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(
                            onClick = {
                                if (isScreenSharing) ScreenShareService.stop(context)
                                cameraEnabled = false
                                onEndCall()
                            },
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(EvaColors.Danger)
                        ) {
                            Icon(Icons.Rounded.Close, "End Live", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("End", style = MaterialTheme.typography.labelSmall, color = EvaColors.TextMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveDockButton(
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
                .background(if (active) Color.White else EvaColors.EvaCard.copy(alpha = 0.88f))
        ) {
            Icon(icon, label, tint = if (active) Color.Black else EvaColors.TextPrimary)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = EvaColors.TextMuted)
    }
}

@Composable
private fun EvaAuroraBackdrop(
    aiSpeaking: Boolean,
    userSpeaking: Boolean,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "aurora")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (aiSpeaking) 2600 else 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    val energy by inf.animateFloat(
        initialValue = 0.85f,
        targetValue = if (aiSpeaking || userSpeaking) 1.28f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (aiSpeaking) 650 else 1500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "energy"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val baseY = h * 0.86f
        val shift = sin(phase) * w * 0.14f
        val radius = w * 0.72f * energy

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    EvaColors.EvaPrimary.copy(alpha = if (aiSpeaking) 0.55f else 0.30f),
                    Color.Transparent
                ),
                center = Offset(w * 0.35f + shift, baseY),
                radius = radius
            ),
            radius = radius,
            center = Offset(w * 0.35f + shift, baseY)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    EvaColors.EvaSecondary.copy(alpha = if (aiSpeaking) 0.48f else 0.25f),
                    Color.Transparent
                ),
                center = Offset(w * 0.68f - shift, baseY - h * 0.04f),
                radius = radius * 0.9f
            ),
            radius = radius * 0.9f,
            center = Offset(w * 0.68f - shift, baseY - h * 0.04f)
        )
        if (userSpeaking) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(EvaColors.Success.copy(alpha = 0.35f), Color.Transparent),
                    center = Offset(w * 0.5f, baseY),
                    radius = radius * 0.65f
                ),
                radius = radius * 0.65f,
                center = Offset(w * 0.5f, baseY)
            )
        }
    }
}
