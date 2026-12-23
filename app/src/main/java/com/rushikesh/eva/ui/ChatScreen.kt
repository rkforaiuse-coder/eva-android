package com.rushikesh.eva.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.data.ChatMessage
import com.rushikesh.eva.data.ImageUtils
import com.rushikesh.eva.voice.CallStatus
import com.rushikesh.eva.voice.VoiceCallState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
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
    var inputText by remember { mutableStateOf("") }
    var showAttachSheet by remember { mutableStateOf(false) }
    var zoomImageUrl by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) onAttachBitmap(bmp)
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onAttachUri(uri)
    }

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.size - 1)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Persona.entries.forEach { p ->
                            FilterChip(
                                selected = uiState.persona == p,
                                onClick = { onSelectPersona(p) },
                                label = { Text(p.displayName, fontWeight = FontWeight.Bold) },
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        val dotColor = when (uiState.serverOnline) {
                            true -> EvaColors.Success
                            false -> EvaColors.Danger
                            null -> EvaColors.TextMuted
                        }
                        Box(Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                    }
                },
                actions = {
                    IconButton(onClick = onSyncHoncho, enabled = !uiState.isSyncingHoncho) {
                        if (uiState.isSyncingHoncho) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Sync, "Sync Honcho")
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, "Settings")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            if (callState.status != CallStatus.IDLE) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().clickable { onOpenCallScreen() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Call, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${callState.persona.displayName} • ${callState.statusText.ifBlank { "Live Call" }} (Tap to open)",
                            color = Color.Black,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (uiState.messages.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 64.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = uiState.persona.displayName,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = uiState.persona.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Message pathav, photo dakhav, kinva Live Call suru kar.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                items(uiState.messages, key = { it.id }) { msg ->
                    MessageBubble(
                        msg = msg,
                        isPlayingTts = playingTtsId == msg.id,
                        isLoadingTts = uiState.ttsLoadingId == msg.id,
                        onCopy = { clipboard.setText(AnnotatedString(msg.text)) },
                        onToggleTts = { onToggleTts(msg) },
                        onRetry = { onRetry(msg) },
                        onClickImage = { zoomImageUrl = it }
                    )
                }

                if (uiState.isSending) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${uiState.persona.displayName} thinking...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (uiState.attachment != null || uiState.imageGenMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    uiState.attachment?.let { att ->
                        Image(
                            bitmap = att.preview.asImageBitmap(),
                            contentDescription = "Attachment",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Photo attached", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = onClearAttachment) {
                            Icon(Icons.Rounded.Close, "Remove")
                        }
                    } ?: run {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Create Image mode ON", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                        IconButton(onClick = onToggleImageGen) {
                            Icon(Icons.Rounded.Close, "Disable image mode")
                        }
                    }
                }
            }

            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { showAttachSheet = true }) {
                        Icon(Icons.Rounded.Add, "Attach")
                    }
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text(
                                if (uiState.imageGenMode) "Describe image to create..."
                                else "Message ${uiState.persona.displayName}..."
                            )
                        },
                        maxLines = 4,
                        shape = RoundedCornerShape(24.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    if (inputText.isNotBlank() || uiState.attachment != null) {
                        IconButton(
                            onClick = {
                                val toSend = inputText
                                inputText = ""
                                onSend(toSend)
                            },
                            enabled = !uiState.isSending,
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = Color.Black)
                        }
                    } else {
                        IconButton(
                            onClick = {
                                if (callState.status == CallStatus.IDLE) onStartVoiceCall() else onOpenCallScreen()
                            },
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Rounded.Call, "Voice Call", tint = Color.Black)
                        }
                    }
                }
            }
        }
    }

    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Column(Modifier.padding(bottom = 24.dp)) {
                ListItem(
                    headlineContent = { Text("Take Photo (Camera)") },
                    leadingContent = { Icon(Icons.Rounded.CameraAlt, null) },
                    modifier = Modifier.clickable {
                        showAttachSheet = false
                        cameraLauncher.launch(null)
                    }
                )
                ListItem(
                    headlineContent = { Text("Choose from Gallery") },
                    leadingContent = { Icon(Icons.Rounded.PhotoLibrary, null) },
                    modifier = Modifier.clickable {
                        showAttachSheet = false
                        galleryLauncher.launch("image/*")
                    }
                )
                ListItem(
                    headlineContent = { Text(if (uiState.imageGenMode) "Disable Create Image Mode" else "Create Image (AI)") },
                    leadingContent = { Icon(Icons.Rounded.AutoAwesome, null) },
                    modifier = Modifier.clickable {
                        showAttachSheet = false
                        onToggleImageGen()
                    }
                )
            }
        }
    }

    zoomImageUrl?.let { url ->
        Dialog(
            onDismissRequest = { zoomImageUrl = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AsyncImage(
                    model = url,
                    contentDescription = "Full image",
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    contentScale = ContentScale.Fit
                )
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = { onSaveImage(url) },
                        modifier = Modifier.clip(CircleShape).background(Color(0x99000000))
                    ) {
                        Icon(Icons.Rounded.Download, "Save to Gallery", tint = Color.White)
                    }
                    IconButton(
                        onClick = { zoomImageUrl = null },
                        modifier = Modifier.clip(CircleShape).background(Color(0x99000000))
                    ) {
                        Icon(Icons.Rounded.Close, "Close", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    msg: ChatMessage,
    isPlayingTts: Boolean,
    isLoadingTts: Boolean,
    onCopy: () -> Unit,
    onToggleTts: () -> Unit,
    onRetry: () -> Unit,
    onClickImage: (String) -> Unit
) {
    val isUser = msg.role == "user"
    val timeStr = remember(msg.timestampMs) {
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(msg.timestampMs))
    }
    val localBmp = remember(msg.localImageB64) {
        msg.localImageB64?.let { ImageUtils.base64ToBitmap(it) }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            color = when {
                msg.isError -> Color(0xFF451A1A)
                isUser -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                else -> MaterialTheme.colorScheme.surfaceVariant
            },
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(Modifier.padding(12.dp)) {
                if (localBmp != null) {
                    Image(
                        bitmap = localBmp.asImageBitmap(),
                        contentDescription = "Sent photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.height(6.dp))
                }
                if (!msg.imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = msg.imageUrl,
                        contentDescription = "AI image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onClickImage(msg.imageUrl) }
                    )
                    Spacer(Modifier.height(6.dp))
                }
                if (msg.text.isNotBlank()) {
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (msg.isError) Color(0xFFFCA5A5) else MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (msg.source == "honcho") "$timeStr • synced" else timeStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (msg.isError) {
                            AssistChip(
                                onClick = onRetry,
                                label = { Text("Retry") },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp)) }
                            )
                        } else if (!isUser) {
                            IconButton(onClick = onCopy, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.ContentCopy, "Copy", Modifier.size(15.dp))
                            }
                            IconButton(onClick = onToggleTts, modifier = Modifier.size(28.dp)) {
                                when {
                                    isLoadingTts -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                    isPlayingTts -> Icon(Icons.Rounded.Stop, "Stop TTS", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    else -> Icon(Icons.Rounded.VolumeUp, "Play TTS", Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
