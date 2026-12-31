package com.rushikesh.eva.ui

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import android.content.Context
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rushikesh.eva.voice.AudioOutputRoute
import com.rushikesh.eva.voice.CallStatus
import com.rushikesh.eva.voice.LiveKitVoiceManager
import com.rushikesh.eva.voice.ScreenShareService
import com.rushikesh.eva.network.PendingApproval
import com.rushikesh.eva.voice.VoiceCallState
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sin

@Composable
fun VoiceCallScreen(
    callState: VoiceCallState,
    onToggleMute: () -> Unit,
    onToggleSleep: () -> Unit,
    onInterrupt: () -> Unit,
    onToggleEchoGuard: () -> Unit,
    onToggleMicMode: () -> Unit,
    onSelectVoice: (String) -> Unit,
    onCycleAudioRoute: () -> Unit,
    onSendText: (String) -> Unit,
    onSendVision: (Bitmap, Boolean) -> Unit,
    onMinimize: () -> Unit,
    onEndCall: () -> Unit,
    onRetryCall: () -> Unit,
    pendingApprovals: List<PendingApproval> = emptyList(),
    decidingApprovalId: String? = null,
    onApproveAction: (String) -> Unit = {},
    onRejectAction: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isScreenSharing by ScreenShareService.isSharing.collectAsState()
    var cameraEnabled by remember { mutableStateOf(false) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var showChatPanel by remember { mutableStateOf(false) }
    var showVoiceMenu by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val snapFlag = remember { AtomicBoolean(false) }
    val transcriptListState = rememberLazyListState()
    var liveMoodName by remember { mutableStateOf("") }
    var liveMoodSecret by remember { mutableStateOf(false) }
    val liveMoodCtx = LocalContext.current
    val liveMoodClient = remember { com.rushikesh.eva.network.EgAuth.newClientBuilder().build() }
    val liveMoodGson = remember { com.google.gson.Gson() }

    LaunchedEffect(callState.status) {
        if (!com.rushikesh.eva.config.AppBrandName.equals("Eva", ignoreCase = true)) return@LaunchedEffect
        while (true) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val bUrl = com.rushikesh.eva.data.SettingsStore(liveMoodCtx).settingsFlow.first().cleanWorkerUrl().trimEnd('/')
                    val req = okhttp3.Request.Builder().url("$bUrl/api/eva/mood").get().build()
                    liveMoodClient.newCall(req).execute().use { r ->
                        if (r.isSuccessful) {
                            val js = liveMoodGson.fromJson(r.body?.string().orEmpty(), com.google.gson.JsonObject::class.java)
                            liveMoodName = js?.get("mood")?.asString.orEmpty()
                            liveMoodSecret = js?.get("secret_active")?.asBoolean ?: false
                        }
                    }
                }
            }
            delay(5000)
        }
    }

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
        } else elapsedSec = 0L
    }

    LaunchedEffect(callState.transcripts.size, showChatPanel) {
        if (showChatPanel && callState.transcripts.isNotEmpty()) {
            transcriptListState.animateScrollToItem(callState.transcripts.lastIndex)
        }
    }

    val timerText = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)

    Box(modifier = Modifier.fillMaxSize().background(EvaColors.EvaBg)) {
        if (cameraEnabled) {
            LiveCameraPreview(
                useFrontCamera = useFrontCamera,
                isConnected = callState.status == CallStatus.CONNECTED,
                onFrameCaptured = { bmp ->
                    val manual = snapFlag.getAndSet(false)
                    onSendVision(bmp, !manual)
                },
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent, Color.Black.copy(alpha = 0.85f))
                    )
                )
            )
        } else {
            EvaAuroraBackdrop(
                aiSpeaking = callState.aiSpeaking,
                userSpeaking = callState.userSpeaking,
                sleeping = callState.isSleeping,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onMinimize,
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(EvaColors.EvaSurface.copy(alpha = 0.8f))
                ) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimize", tint = EvaColors.TextPrimary) }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = EvaColors.EvaSurface.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, EvaColors.BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(15.dp))
                            Text(
                                text = if (callState.status == CallStatus.CONNECTED) "${com.rushikesh.eva.config.AppBrandName} Live • $timerText" else "${com.rushikesh.eva.config.AppBrandName} Live",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = EvaColors.TextPrimary
                            )
                        }
                    }
                    val liveMoodMeta = remember(liveMoodName, liveMoodSecret) {
                        val m = liveMoodName.trim().lowercase()
                        when {
                            liveMoodSecret -> Triple("🔥", "Intense", Color(0xFFF43F5E))
                            m.contains("warm") || m.contains("happy") -> Triple("✨", "Warm", Color(0xFF34D399))
                            m.contains("playful") || m.contains("teas") -> Triple("😜", "Playful", Color(0xFFFBBF24))
                            m.contains("curious") -> Triple("✨", "Curious", Color(0xFFA78BFA))
                            m.contains("sulk") || m.contains("hurt") || m.contains("upset") -> Triple("🥺", "Sulking", Color(0xFFFB7185))
                            m.contains("angry") || m.contains("annoy") -> Triple("😤", "Annoyed", Color(0xFFEF4444))
                            m.isNotEmpty() -> Triple("✨", liveMoodName.replaceFirstChar { it.uppercase() }, Color(0xFFA78BFA))
                            else -> Triple("", "", Color.Transparent)
                        }
                    }
                    if (liveMoodMeta.second.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = liveMoodMeta.third.copy(alpha = 0.16f),
                            border = BorderStroke(0.8.dp, liveMoodMeta.third.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = "${liveMoodMeta.first} ${liveMoodMeta.second}",
                                color = liveMoodMeta.third,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.5.dp)
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Surface(
                            onClick = { showVoiceMenu = true },
                            shape = CircleShape,
                            color = EvaColors.EvaSurface.copy(alpha = 0.88f),
                            border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.RecordVoiceOver, "Voice", tint = EvaColors.EvaPrimary, modifier = Modifier.size(20.dp))
                            }
                        }
                        DropdownMenu(
                            expanded = showVoiceMenu,
                            onDismissRequest = { showVoiceMenu = false },
                            containerColor = EvaColors.EvaCard
                        ) {
                            LiveKitVoiceManager.AVAILABLE_VOICES.forEach { v ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (v == callState.currentVoice) "$v (Active)" else v,
                                            color = if (v == callState.currentVoice) EvaColors.EvaPrimary else EvaColors.TextPrimary
                                        )
                                    },
                                    onClick = { showVoiceMenu = false; onSelectVoice(v) }
                                )
                            }
                        }
                    }

                    if (cameraEnabled) {
                        Surface(
                            onClick = { useFrontCamera = !useFrontCamera },
                            shape = CircleShape,
                            color = EvaColors.EvaSurface.copy(alpha = 0.88f),
                            border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.FlipCameraAndroid, "Flip", tint = EvaColors.TextPrimary, modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    Surface(
                        onClick = onCycleAudioRoute,
                        shape = CircleShape,
                        color = EvaColors.EvaSurface.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            val icon = when (callState.audioRoute) {
                                AudioOutputRoute.AUTO_BT -> Icons.Rounded.BluetoothAudio
                                AudioOutputRoute.SPEAKER -> Icons.Rounded.VolumeUp
                                AudioOutputRoute.EARPIECE -> Icons.Rounded.Hearing
                            }
                            Icon(icon, "Audio Route", tint = EvaColors.TextPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            // Center state / captions / transcript panel
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = if (showChatPanel) Arrangement.Bottom else Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isScreenSharing) {
                    StatusChip("Screen sharing active", EvaColors.EvaPrimary)
                    Spacer(Modifier.height(8.dp))
                }
                if (callState.micDead) {
                    StatusChip("Mic silent — tap Mic to reset", EvaColors.Danger)
                    Spacer(Modifier.height(8.dp))
                }
                callState.visionStatus?.let {
                    StatusChip(it, EvaColors.EvaSecondary)
                    Spacer(Modifier.height(8.dp))
                }

                if (showChatPanel) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(20.dp))
                    ) {
                        if (callState.transcripts.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                Text("Live captions & text chat ithe distil...", color = EvaColors.TextMuted, fontSize = 14.sp)
                            }
                        } else {
                            LazyColumn(
                                state = transcriptListState,
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(callState.transcripts, key = { it.id }) { item ->
                                    when (item.role) {
                                        "sys" -> Text(item.text, color = EvaColors.TextMuted, fontSize = 12.sp)
                                        "user" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                            Surface(shape = RoundedCornerShape(16.dp), color = EvaColors.EvaPrimary.copy(alpha = 0.25f)) {
                                                Text(item.text, color = Color.White, fontSize = 13.5.sp, modifier = Modifier.widthIn(max = 240.dp).padding(horizontal = 12.dp, vertical = 7.dp))
                                            }
                                        }
                                        else -> Column(Modifier.fillMaxWidth()) {
                                            Text(cleanEvaText(item.text), color = EvaColors.TextPrimary, fontSize = 13.5.sp, lineHeight = 19.sp)
                                            if (!item.imageUrl.isNullOrBlank()) {
                                                Spacer(Modifier.height(6.dp))
                                                AsyncImage(
                                                    model = item.imageUrl,
                                                    contentDescription = "Eva image",
                                                    contentScale = ContentScale.FillWidth,
                                                    modifier = Modifier.fillMaxWidth(0.7f).clip(RoundedCornerShape(12.dp))
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                } else {
                    if (!cameraEnabled) {
                        val headline = when {
                            callState.error != null -> callState.error
                            callState.isSleeping -> "Eva on Hold"
                            callState.aiSpeaking -> "Eva boltey..."
                            callState.userSpeaking -> "Aikatey..."
                            callState.status == CallStatus.CONNECTED -> "Go ahead, I'm listening"
                            else -> callState.statusText.ifBlank { "Connecting..." }
                        }
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (callState.error != null) EvaColors.Danger else EvaColors.TextPrimary
                        )
                    }
                    if (callState.liveCaption.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Black.copy(alpha = 0.45f)
                        ) {
                            Text(
                                text = cleanEvaText(callState.liveCaption),
                                color = EvaColors.TextSecondary,
                                fontSize = 14.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                    if (callState.aiSpeaking) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onInterrupt() },
                            shape = RoundedCornerShape(50),
                            color = EvaColors.EvaCard.copy(alpha = 0.9f),
                            modifier = Modifier.border(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.6f), RoundedCornerShape(50))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Stop, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(16.dp))
                                Text("Interrupt", color = EvaColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                if (callState.status == CallStatus.ERROR) {
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onRetryCall,
                        colors = ButtonDefaults.buttonColors(containerColor = EvaColors.EvaPrimary)
                    ) { Text("Retry Live", color = Color.Black, fontWeight = FontWeight.SemiBold) }
                }
            }

            // Bottom section: settings chips + in-call text input + dock
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (pendingApprovals.isNotEmpty()) {
                    ApprovalBannerCard(
                        approvals = pendingApprovals,
                        decidingId = decidingApprovalId,
                        onApprove = onApproveAction,
                        onReject = onRejectAction
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniToggleChip(
                        label = if (callState.micMode == "strict") "Strict Mic" else "Natural Mic",
                        active = callState.micMode == "strict",
                        onClick = onToggleMicMode
                    )
                    Spacer(Modifier.width(8.dp))
                    MiniToggleChip(
                        label = if (callState.echoGuard) "Echo Guard" else "Echo Off",
                        active = callState.echoGuard,
                        icon = Icons.Rounded.Shield,
                        onClick = onToggleEchoGuard
                    )
                    if (cameraEnabled) {
                        Spacer(Modifier.width(8.dp))
                        MiniToggleChip(
                            label = "Snap",
                            active = true,
                            icon = Icons.Rounded.CameraAlt,
                            onClick = {
                                snapFlag.set(true)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        )
                    }
                }

                // In-call text bar (PWA parity)
                AnimatedVisibility(visible = showChatPanel || callState.status == CallStatus.CONNECTED) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = EvaColors.EvaSurface.copy(alpha = 0.92f),
                        modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(26.dp))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { showChatPanel = !showChatPanel },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ChatBubbleOutline,
                                    "Toggle transcripts",
                                    tint = if (showChatPanel) EvaColors.EvaPrimary else EvaColors.TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Box(modifier = Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 8.dp)) {
                                if (draft.isEmpty()) {
                                    Text("Type a message during the call...", color = EvaColors.TextMuted, fontSize = 14.sp)
                                }
                                BasicTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = EvaColors.TextPrimary, fontSize = 14.5.sp),
                                    cursorBrush = SolidColor(EvaColors.EvaPrimary),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            IconButton(
                                onClick = {
                                    val t = draft.trim()
                                    if (t.isNotBlank()) {
                                        draft = ""
                                        showChatPanel = true
                                        onSendText(t)
                                    }
                                },
                                enabled = draft.isNotBlank() && callState.status == CallStatus.CONNECTED,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (draft.isNotBlank()) EvaColors.EvaPrimary else Color.Transparent)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Send,
                                    "Send in call",
                                    tint = if (draft.isNotBlank()) Color.Black else EvaColors.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // 5-button Live dock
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
                            if (!cameraEnabled && isScreenSharing) ScreenShareService.stop(context)
                            cameraEnabled = !cameraEnabled
                        }
                    )
                    LiveDockButton(
                        icon = if (isScreenSharing) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                        label = "Screen",
                        active = isScreenSharing,
                        onClick = {
                            if (isScreenSharing) ScreenShareService.stop(context)
                            else {
                                val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                screenShareLauncher.launch(mgr.createScreenCaptureIntent())
                            }
                        }
                    )
                    LiveDockButton(
                        icon = if (callState.isSleeping) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        label = if (callState.isSleeping) "Resume" else "Hold",
                        active = callState.isSleeping,
                        onClick = onToggleSleep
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
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onEndCall()
                            },
                            modifier = Modifier.size(54.dp).clip(CircleShape).background(EvaColors.Danger)
                        ) { Icon(Icons.Rounded.Close, "End", tint = Color.White, modifier = Modifier.size(26.dp)) }
                        Spacer(Modifier.height(4.dp))
                        Text("End", style = MaterialTheme.typography.labelSmall, color = EvaColors.TextMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.65f), RoundedCornerShape(50))
    ) {
        Text(text, color = color, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun MiniToggleChip(label: String, active: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (active) EvaColors.EvaPrimary.copy(alpha = 0.16f) else EvaColors.EvaSurface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, if (active) EvaColors.EvaPrimary.copy(alpha = 0.5f) else EvaColors.BorderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) Icon(icon, null, tint = if (active) EvaColors.EvaPrimary else EvaColors.TextMuted, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = if (active) EvaColors.EvaPrimary else EvaColors.TextMuted)
        }
    }
}

@Composable
private fun LiveDockButton(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(50.dp).clip(CircleShape).background(if (active) Color.White else EvaColors.EvaCard.copy(alpha = 0.9f))
        ) { Icon(icon, label, tint = if (active) Color.Black else EvaColors.TextPrimary) }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = EvaColors.TextMuted)
    }
}

@Composable
private fun EvaAuroraBackdrop(aiSpeaking: Boolean, userSpeaking: Boolean, sleeping: Boolean, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "aurora")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(if (aiSpeaking) 2600 else 5600, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val energy by inf.animateFloat(
        initialValue = 0.85f,
        targetValue = if (aiSpeaking || userSpeaking) 1.3f else 1.0f,
        animationSpec = infiniteRepeatable(tween(if (aiSpeaking) 650 else 1500), RepeatMode.Reverse),
        label = "energy"
    )
    Canvas(modifier = modifier) {
        val w = size.width; val h = size.height; val baseY = h * 0.84f
        val shift = sin(phase) * w * 0.14f
        val r = w * 0.72f * energy
        val alphaBoost = if (sleeping) 0.12f else if (aiSpeaking) 0.55f else 0.28f
        drawCircle(
            brush = Brush.radialGradient(listOf(EvaColors.EvaPrimary.copy(alpha = alphaBoost), Color.Transparent), Offset(w * 0.35f + shift, baseY), r),
            radius = r, center = Offset(w * 0.35f + shift, baseY)
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(EvaColors.EvaSecondary.copy(alpha = alphaBoost * 0.85f), Color.Transparent), Offset(w * 0.68f - shift, baseY - h * 0.04f), r * 0.9f),
            radius = r * 0.9f, center = Offset(w * 0.68f - shift, baseY - h * 0.04f)
        )
        if (userSpeaking && !sleeping) {
            drawCircle(
                brush = Brush.radialGradient(listOf(EvaColors.Success.copy(alpha = 0.35f), Color.Transparent), Offset(w * 0.5f, baseY), r * 0.65f),
                radius = r * 0.65f, center = Offset(w * 0.5f, baseY)
            )
        }
    }
}
