package com.rushikesh.eva.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.data.ChatMessage
import com.rushikesh.eva.voice.CallStatus
import com.rushikesh.eva.voice.VoiceCallState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    uiState: MainUiState,
    callState: VoiceCallState,
    playingTtsId: String?,
    onSelectPersona: (Persona) -> Unit,
    onSend: (String) -> Unit,
    onRetry: (ChatMessage) -> Unit,
    onToggleTts: (ChatMessage) -> Unit,
    onAttachBitmap: (Bitmap) -> Unit,
    onAttachUri: (Uri) -> Unit,
    onClearAttachment: () -> Unit,
    onToggleImageGen: () -> Unit,
    onSaveImage: (String) -> Unit,
    onSyncHoncho: () -> Unit,
    onStartVoiceCall: () -> Unit,
    onOpenCallScreen: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var showAttachMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bmp ->
        if (bmp != null) onAttachBitmap(bmp)
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) onAttachUri(uri)
    }

    LaunchedEffect(uiState.messages.size, uiState.isSending) {
        val total = uiState.messages.size + if (uiState.isSending) 1 else 0
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    Scaffold(
        containerColor = EvaColors.EvaBg,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EvaColors.EvaBg)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(EvaColors.GeminiBrush),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Text(
                            text = "Eva",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = EvaColors.TextPrimary
                        )
                        val dotColor = when (uiState.serverOnline) {
                            true -> EvaColors.Success
                            false -> EvaColors.Danger
                            null -> EvaColors.TextMuted
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onSyncHoncho, enabled = !uiState.isSyncingHoncho) {
                            if (uiState.isSyncingHoncho) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = EvaColors.EvaPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.Sync, "Sync Memory", tint = EvaColors.TextSecondary)
                            }
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Rounded.Settings, "Settings", tint = EvaColors.TextSecondary)
                        }
                    }
                }

                if (callState.status != CallStatus.IDLE) {
                    Surface(
                        onClick = onOpenCallScreen,
                        color = EvaColors.EvaPrimary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .border(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.6f), RoundedCornerShape(50))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = EvaColors.EvaPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Eva Live chalu aahe • Tap to return",
                                style = MaterialTheme.typography.labelLarge,
                                color = EvaColors.EvaPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EvaColors.EvaBg)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                if (uiState.attachment != null || uiState.imageGenMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (uiState.attachment != null) {
                            ActivePillTag("Photo attached", onClearAttachment)
                        }
                        if (uiState.imageGenMode) {
                            ActivePillTag("Create Image", onToggleImageGen)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = EvaColors.EvaSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(28.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            IconButton(onClick = { showAttachMenu = true }) {
                                Icon(Icons.Rounded.Add, "Attach", tint = EvaColors.TextSecondary)
                            }
                            DropdownMenu(
                                expanded = showAttachMenu,
                                onDismissRequest = { showAttachMenu = false },
                                containerColor = EvaColors.EvaCard
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Camera", color = EvaColors.TextPrimary) },
                                    leadingIcon = { Icon(Icons.Rounded.CameraAlt, null, tint = EvaColors.EvaPrimary) },
                                    onClick = {
                                        showAttachMenu = false
                                        cameraLauncher.launch(null)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Gallery", color = EvaColors.TextPrimary) },
                                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null, tint = EvaColors.EvaPrimary) },
                                    onClick = {
                                        showAttachMenu = false
                                        galleryLauncher.launch("image/*")
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (uiState.imageGenMode) "Disable Image Gen" else "Create Image",
                                            color = EvaColors.TextPrimary
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, null, tint = EvaColors.EvaSecondary) },
                                    onClick = {
                                        showAttachMenu = false
                                        onToggleImageGen()
                                    }
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (input.isEmpty()) {
                                Text(
                                    text = if (uiState.imageGenMode) "Describe image to create..." else "Ask Eva",
                                    color = EvaColors.TextMuted,
                                    fontSize = 16.sp
                                )
                            }
                            BasicTextField(
                                value = input,
                                onValueChange = { input = it },
                                textStyle = TextStyle(
                                    color = EvaColors.TextPrimary,
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp
                                ),
                                cursorBrush = SolidColor(EvaColors.EvaPrimary),
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        val canSend = input.isNotBlank() || uiState.attachment != null
                        if (canSend) {
                            IconButton(
                                onClick = {
                                    val text = input.trim()
                                    input = ""
                                    onSend(text)
                                },
                                enabled = !uiState.isSending,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(EvaColors.EvaPrimary)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Send",
                                    tint = Color.Black,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onStartVoiceCall,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(EvaColors.GeminiBrush)
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = "Eva Live",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { pad ->
        if (uiState.messages.isEmpty() && !uiState.isSending) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "Hello, Rushikesh",
                    style = TextStyle(
                        brush = EvaColors.GeminiBrush,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Aaj kay madat karu?",
                    fontSize = 22.sp,
                    color = EvaColors.TextMuted
                )
                Spacer(Modifier.height(28.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SuggestionPill("Eva Live suru kar") { onStartVoiceCall() }
                    SuggestionPill("Image banav") { onToggleImageGen() }
                    SuggestionPill("Photo samjav") { cameraLauncher.launch(null) }
                    SuggestionPill("Aajcha plan sang") { onSend("Aajcha plan aani reminders sang") }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                items(uiState.messages, key = { it.id }) { msg ->
                    if (msg.role == "user") {
                        UserMessageBubble(msg)
                    } else {
                        AssistantMessageRow(
                            msg = msg,
                            isPlayingTts = playingTtsId == msg.id,
                            isLoadingTts = uiState.ttsLoadingId == msg.id,
                            onCopy = { clipboard.setText(AnnotatedString(cleanEvaText(msg.text))) },
                            onToggleTts = { onToggleTts(msg) },
                            onRetry = { onRetry(msg) },
                            onSaveImage = onSaveImage
                        )
                    }
                }
                if (uiState.isSending) {
                    item(key = "thinking") { EvaThinkingRow() }
                }
            }
        }
    }
}

@Composable
private fun SuggestionPill(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = EvaColors.EvaSurface,
        modifier = Modifier.border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(50))
    ) {
        Text(
            text = label,
            color = EvaColors.TextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun ActivePillTag(label: String, onClear: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = EvaColors.EvaPrimary.copy(alpha = 0.16f),
        modifier = Modifier.border(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.5f), RoundedCornerShape(50))
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(label, color = EvaColors.EvaPrimary, style = MaterialTheme.typography.labelMedium)
            Icon(
                Icons.Rounded.Close,
                contentDescription = "Clear",
                tint = EvaColors.EvaPrimary,
                modifier = Modifier
                    .size(16.dp)
                    .clickable(onClick = onClear)
            )
        }
    }
}

@Composable
private fun UserMessageBubble(msg: ChatMessage) {
    val bmp = remember(msg.localImageB64) {
        msg.localImageB64?.let { b64 ->
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp),
            color = EvaColors.UserBubble,
            modifier = Modifier.widthIn(max = 290.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Attached photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    if (msg.text.isNotBlank()) Spacer(Modifier.height(8.dp))
                }
                if (msg.text.isNotBlank()) {
                    Text(
                        text = msg.text,
                        color = EvaColors.TextPrimary,
                        fontSize = 15.5.sp,
                        lineHeight = 22.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantMessageRow(
    msg: ChatMessage,
    isPlayingTts: Boolean,
    isLoadingTts: Boolean,
    onCopy: () -> Unit,
    onToggleTts: () -> Unit,
    onRetry: () -> Unit,
    onSaveImage: (String) -> Unit
) {
    val timeText = remember(msg.timestampMs) {
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(msg.timestampMs))
    }

    if (msg.isError) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = EvaColors.Danger.copy(alpha = 0.14f),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, EvaColors.Danger.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = msg.text,
                    color = Color(0xFFFFB4AB),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(50)) {
                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Retry")
                }
            }
        }
        return
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(26.dp)
                .clip(CircleShape)
                .background(EvaColors.GeminiBrush),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp)
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            if (msg.text.isNotBlank()) {
                Text(
                    text = parseEvaMarkdown(msg.text, EvaColors.EvaPrimary),
                    color = EvaColors.TextPrimary,
                    fontSize = 15.5.sp,
                    lineHeight = 24.sp
                )
            }

            val imgUrl = msg.imageUrl
            if (!imgUrl.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(EvaColors.EvaSurface)
                ) {
                    AsyncImage(
                        model = imgUrl,
                        contentDescription = "Generated image",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth()
                    )
                    IconButton(
                        onClick = { onSaveImage(imgUrl) },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Rounded.Download, "Save", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.ContentCopy, "Copy", tint = EvaColors.TextMuted, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onToggleTts, modifier = Modifier.size(32.dp)) {
                    when {
                        isLoadingTts -> CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = EvaColors.EvaPrimary
                        )
                        isPlayingTts -> Icon(Icons.Rounded.Stop, "Stop", tint = EvaColors.EvaPrimary, modifier = Modifier.size(17.dp))
                        else -> Icon(Icons.Rounded.VolumeUp, "Speak", tint = EvaColors.TextMuted, modifier = Modifier.size(17.dp))
                    }
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (msg.source == "honcho") "$timeText • synced" else timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = EvaColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun EvaThinkingRow() {
    val inf = rememberInfiniteTransition(label = "think")
    val pulse by inf.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "pulse"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(pulse),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(EvaColors.GeminiBrush),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .width(140.dp)
                .height(10.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            EvaColors.EvaPrimary.copy(alpha = 0.6f),
                            EvaColors.EvaSecondary.copy(alpha = 0.45f),
                            EvaColors.EvaCard
                        )
                    )
                )
        )
    }
}
