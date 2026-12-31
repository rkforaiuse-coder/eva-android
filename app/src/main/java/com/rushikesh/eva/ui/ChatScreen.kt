package com.rushikesh.eva.ui
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.flow.first

import android.app.Activity
import com.rushikesh.eva.config.Persona
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.speech.RecognizerIntent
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
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rushikesh.eva.data.ChatMessage
import com.rushikesh.eva.data.ChatSession
import com.rushikesh.eva.voice.CallStatus
import com.rushikesh.eva.voice.VoiceCallState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Share via")) }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    uiState: MainUiState,
    callState: VoiceCallState,
    playingTtsId: String?,
    onNewSession: () -> Unit,
    onSelectSession: (String) -> Unit,
    onSearchSessions: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onTogglePinSession: (String, Boolean) -> Unit,
    onDeleteSession: (String) -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onRetry: (ChatMessage) -> Unit,
    onEditAndResend: (ChatMessage, String) -> Unit,
    onRegenerate: (ChatMessage) -> Unit,
    onToggleTts: (ChatMessage) -> Unit,
    onAttachBitmap: (Bitmap) -> Unit,
    onAttachAnyUri: (Uri) -> Unit,
    onClearAttachment: () -> Unit,
    onToggleImageGen: () -> Unit,
    onSaveImage: (String) -> Unit,
    onSyncHoncho: () -> Unit,
    onRefreshGallery: () -> Unit,
    onRefreshMemory: () -> Unit,
    onCheckHealth: () -> Unit,
    onStartVoiceCall: () -> Unit,
    onOpenCallScreen: () -> Unit,
    onEndCall: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefreshMcp: (Boolean) -> Unit,
    onToggleMcp: (String, Boolean) -> Unit,
    onRefreshOneMcp: (String) -> Unit,
    onSaveMcp: (String, String, String, String, String, String, Boolean) -> Unit,
    onDeleteMcp: (String) -> Unit,
    onApproveAction: (String) -> Unit,
    onRejectAction: (String) -> Unit,
    onRefreshActionLogs: () -> Unit,
    onSwitchPersona: (Persona) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var input by remember { mutableStateOf(uiState.draftText) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showGallery by remember { mutableStateOf(false) }
    var showMemory by remember { mutableStateOf(false) }
    var showConnectors by remember { mutableStateOf(false) }
    var showActionLogs by remember { mutableStateOf(false) }
    var showPhoneControl by remember { mutableStateOf(false) }
    var showBackgroundTasks by remember { mutableStateOf(false) }
    var showFinance by remember { mutableStateOf(false) }
    var showCalls by remember { mutableStateOf(false) }
    var evaMoodName by remember { mutableStateOf("") }
    var evaMoodIntensity by remember { mutableIntStateOf(5) }
    var evaMoodReason by remember { mutableStateOf("") }
    var evaMoodSecret by remember { mutableStateOf(false) }
    val evaMoodClient = remember { com.rushikesh.eva.network.EgAuth.newClientBuilder().build() }
    val evaMoodGson = remember { com.google.gson.Gson() }

    LaunchedEffect(uiState.persona, uiState.messages.size) {
        if (uiState.persona != Persona.EVA) return@LaunchedEffect
        suspend fun fetchMood() {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val bUrl = com.rushikesh.eva.data.SettingsStore(context).settingsFlow.first().cleanWorkerUrl().trimEnd('/')
                    val req = okhttp3.Request.Builder().url("$bUrl/api/eva/mood").get().build()
                    evaMoodClient.newCall(req).execute().use { r ->
                        if (r.isSuccessful) {
                            val js = evaMoodGson.fromJson(r.body?.string().orEmpty(), com.google.gson.JsonObject::class.java)
                            evaMoodName = js?.get("mood")?.asString.orEmpty()
                            evaMoodIntensity = js?.get("intensity")?.asInt ?: 5
                            evaMoodReason = js?.get("reason")?.asString.orEmpty()
                            evaMoodSecret = js?.get("secret_active")?.asBoolean ?: false
                        }
                    }
                }
            }
        }
        fetchMood()
        kotlinx.coroutines.delay(2500)
        fetchMood()
    }
    var showVault by remember { mutableStateOf(false) }
    var showDailyOs by remember { mutableStateOf(false) }
    var showPersonaMenu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    var renameTarget by remember { mutableStateOf<ChatSession?>(null) }
    var deleteTarget by remember { mutableStateOf<ChatSession?>(null) }
    var editTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var zoomUrl by remember { mutableStateOf<String?>(null) }
    var zoomBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uiState.activeSessionId) {
        input = uiState.draftText
    }

    val showScrollDown by remember {
        derivedStateOf { listState.canScrollForward }
    }

    LaunchedEffect(uiState.messages.size, uiState.isSending) {
        val total = uiState.messages.size + if (uiState.isSending) 1 else 0
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    var callElapsedSec by remember { mutableLongStateOf(0L) }
    LaunchedEffect(callState.status, callState.connectedAtMs) {
        if (callState.status == CallStatus.CONNECTED && callState.connectedAtMs > 0L) {
            while (true) {
                callElapsedSec = ((System.currentTimeMillis() - callState.connectedAtMs) / 1000L).coerceAtLeast(0L)
                delay(1000)
            }
        } else callElapsedSec = 0L
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) onAttachBitmap(bmp)
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onAttachAnyUri(uri)
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onAttachAnyUri(uri)
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                val next = if (input.isBlank()) spoken else "$input $spoken"
                input = next
                onDraftChange(next)
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            EvaDrawerContent(
                sessions = uiState.sessions,
                activeSessionId = uiState.activeSessionId,
                searchQuery = uiState.sessionSearch,
                galleryCount = uiState.galleryItems.size,
                onSearchChange = onSearchSessions,
                onNewChat = {
                    scope.launch { drawerState.close() }
                    onNewSession()
                },
                onSelectSession = { sid ->
                    scope.launch { drawerState.close() }
                    onSelectSession(sid)
                },
                onTogglePin = onTogglePinSession,
                onRenameSession = { renameTarget = it },
                onDeleteSession = { deleteTarget = it },
                onOpenGallery = {
                    scope.launch { drawerState.close() }
                    onRefreshGallery()
                    showGallery = true
                },
                onOpenMemory = {
                    scope.launch { drawerState.close() }
                    onRefreshMemory()
                    showMemory = true
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                },
                connectorCount = uiState.mcpServers.count { it.enabled },
                onOpenConnectors = {
                    scope.launch { drawerState.close() }
                    onRefreshMcp(false)
                    showConnectors = true
                },
                onOpenActionLogs = {
                    scope.launch { drawerState.close() }
                    onRefreshActionLogs()
                    showActionLogs = true
                },
                onOpenPhoneControl = {
                    scope.launch { drawerState.close() }
                    showPhoneControl = true
                },
                onOpenDailyOs = {
                    scope.launch { drawerState.close() }
                    showDailyOs = true
                },
                onOpenFinance = {
                    scope.launch { drawerState.close() }
                    showFinance = true
                },
                onOpenCalls = {
                    scope.launch { drawerState.close() }
                    showCalls = true
                },
                onOpenVault = {
                    scope.launch { drawerState.close() }
                    authenticatePersonalVault(context) { showVault = true }
                },
                onOpenTasks = {
                    scope.launch { drawerState.close() }
                    showBackgroundTasks = true
                }
            )
        }
    ) {
        Scaffold(
            containerColor = EvaColors.EvaBg,
            topBar = {
                Column(
                    modifier = Modifier.fillMaxWidth().background(EvaColors.EvaBg).statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Rounded.Menu, "Chats", tint = EvaColors.TextPrimary)
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .combinedClickable(
                                            onClick = {},
                                            onLongClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                showPersonaMenu = true
                                            }
                                        )
                                        .padding(horizontal = 4.dp, vertical = 3.dp)
                                ) {
                                    val evaMoodMeta = remember(evaMoodName, evaMoodSecret) {
                                        val m = evaMoodName.trim().lowercase()
                                        when {
                                            evaMoodSecret -> Triple("🔥", "Intense", Color(0xFFF43F5E))
                                            m.contains("play") || m.contains("teas") || m.contains("flirt") -> Triple("😊", "Playful", Color(0xFFF59E0B))
                                            m.contains("soft") || m.contains("tender") || m.contains("affection") || m.contains("lov") -> Triple("🥺", "Soft", Color(0xFFEC4899))
                                            m.contains("calm") || m.contains("peace") || m.contains("chill") -> Triple("🌙", "Calm", Color(0xFFA78BFA))
                                            m.contains("sad") || m.contains("hurt") || m.contains("upset") || m.contains("miss") -> Triple("💭", "Low", Color(0xFF60A5FA))
                                            m.contains("annoy") || m.contains("angry") || m.contains("jealous") -> Triple("⚡", "Fiery", Color(0xFFEF4444))
                                            m.isNotEmpty() -> Triple("✨", m.replaceFirstChar { it.uppercase() }, Color(0xFFF472B6))
                                            else -> Triple("✨", "", Color(0xFF8AB4F8))
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .then(
                                                if (uiState.persona == Persona.EVA && evaMoodMeta.second.isNotEmpty())
                                                    Modifier.border(1.8.dp, evaMoodMeta.third, CircleShape)
                                                else Modifier
                                            )
                                            .clip(CircleShape)
                                            .background(EvaColors.GeminiBrush),
                                        contentAlignment = Alignment.Center
                                    ) { Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f, fill = false)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(uiState.persona.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = EvaColors.TextPrimary)
                                            val dotColor = when (uiState.serverOnline) {
                                                true -> EvaColors.Success
                                                false -> EvaColors.Danger
                                                null -> EvaColors.TextMuted
                                            }
                                            Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                                            if (uiState.persona == Persona.EVA && evaMoodMeta.second.isNotEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(50))
                                                        .background(evaMoodMeta.third.copy(alpha = 0.16f))
                                                        .border(0.8.dp, evaMoodMeta.third.copy(alpha = 0.55f), RoundedCornerShape(50))
                                                        .clickable {
                                                            val info = if (evaMoodReason.isNotBlank())
                                                                "${evaMoodMeta.first} ${evaMoodMeta.second} ($evaMoodIntensity/10) — $evaMoodReason"
                                                            else
                                                                "${evaMoodMeta.first} ${evaMoodMeta.second} ($evaMoodIntensity/10)"
                                                            android.widget.Toast.makeText(context, info, android.widget.Toast.LENGTH_SHORT).show()
                                                        }
                                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        "${evaMoodMeta.first} ${evaMoodMeta.second}",
                                                        color = evaMoodMeta.third,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                            }
                                        }
                                        if (uiState.messages.isNotEmpty()) {
                                            Text(
                                                text = uiState.activeSessionTitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = EvaColors.TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                DropdownMenu(
                                    expanded = showPersonaMenu,
                                    onDismissRequest = { showPersonaMenu = false },
                                    containerColor = EvaColors.EvaCard
                                ) {
                                    listOf(Persona.GURU, Persona.EVA).forEach { p ->
                                        val isCurrent = uiState.persona == p
                                        val accent = if (p == Persona.GURU) Color(0xFF22D3EE) else Color(0xFF8AB4F8)
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Box(Modifier.size(10.dp).clip(CircleShape).background(accent))
                                            },
                                            text = {
                                                Column {
                                                    Text(
                                                        p.displayName,
                                                        color = if (isCurrent) accent else EvaColors.TextPrimary,
                                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                                        fontSize = 14.5.sp
                                                    )
                                                    Text(p.subtitle, color = EvaColors.TextMuted, fontSize = 11.5.sp)
                                                }
                                            },
                                            trailingIcon = {
                                                if (isCurrent) {
                                                    Icon(Icons.Rounded.Check, "Active", tint = accent, modifier = Modifier.size(18.dp))
                                                }
                                            },
                                            onClick = {
                                                showPersonaMenu = false
                                                onSwitchPersona(p)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onNewSession) {
                                Icon(Icons.Rounded.AddComment, "New Chat", tint = EvaColors.TextSecondary)
                            }
                            IconButton(onClick = onSyncHoncho, enabled = !uiState.isSyncingHoncho) {
                                if (uiState.isSyncingHoncho) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = EvaColors.EvaPrimary)
                                } else {
                                    Icon(Icons.Rounded.Sync, "Sync Honcho", tint = EvaColors.TextSecondary)
                                }
                            }
                        }
                    }

                    if (uiState.serverOnline == false) {
                        Surface(
                            color = EvaColors.Danger.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp)
                                .border(1.dp, EvaColors.Danger.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.WifiOff, null, tint = EvaColors.Danger, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Server Offline — Retrying...", color = Color(0xFFFFB4AB), fontSize = 12.5.sp)
                                }
                                Text(
                                    text = "Retry",
                                    color = EvaColors.EvaPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.clickable(onClick = onCheckHealth).padding(horizontal = 6.dp)
                                )
                            }
                        }
                    }

                    if (callState.status != CallStatus.IDLE) {
                        val timer = String.format(Locale.US, "%02d:%02d", callElapsedSec / 60, callElapsedSec % 60)
                        Surface(
                            onClick = onOpenCallScreen,
                            color = EvaColors.EvaPrimary.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
                                .border(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.55f), RoundedCornerShape(50))
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.GraphicEq, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (callState.status == CallStatus.CONNECTED) "${com.rushikesh.eva.config.AppBrandName} Live • $timer • Tap to return" else "${com.rushikesh.eva.config.AppBrandName} Live connecting...",
                                        color = EvaColors.EvaPrimary,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = onEndCall, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Rounded.CallEnd, "End Call", tint = EvaColors.Danger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    if (uiState.pendingApprovals.isNotEmpty()) {
                        ApprovalBannerCard(
                            approvals = uiState.pendingApprovals,
                            decidingId = uiState.decidingApprovalId,
                            onApprove = onApproveAction,
                            onReject = onRejectAction,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
            },
            bottomBar = {
                Column(
                    modifier = Modifier.fillMaxWidth().background(EvaColors.EvaBg)
                        .navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (uiState.attachment != null || uiState.imageGenMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.attachment?.let { att ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = EvaColors.EvaSurface,
                                    modifier = Modifier.border(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (att.preview != null) {
                                            Image(
                                                bitmap = att.preview.asImageBitmap(),
                                                contentDescription = "Preview",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                                            )
                                        } else {
                                            Icon(Icons.Rounded.InsertDriveFile, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(22.dp))
                                        }
                                        Text(att.fileName ?: "Photo", color = EvaColors.TextPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp))
                                        Icon(Icons.Rounded.Close, "Remove", tint = EvaColors.TextMuted, modifier = Modifier.size(16.dp).clickable(onClick = onClearAttachment))
                                    }
                                }
                            }
                            if (uiState.imageGenMode) {
                                ActivePillTag("Create Image", onToggleImageGen)
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = EvaColors.EvaSurface,
                        modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(28.dp))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                IconButton(onClick = { showAttachMenu = true }, modifier = Modifier.size(40.dp)) {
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
                                        onClick = { showAttachMenu = false; cameraLauncher.launch(null) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Gallery", color = EvaColors.TextPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null, tint = EvaColors.EvaPrimary) },
                                        onClick = { showAttachMenu = false; galleryLauncher.launch("image/*") }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("PDF / File", color = EvaColors.TextPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.InsertDriveFile, null, tint = EvaColors.EvaPrimary) },
                                        onClick = { showAttachMenu = false; fileLauncher.launch(arrayOf("application/pdf", "text/*", "application/json")) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (uiState.imageGenMode) "Disable Image Gen" else "Create Image", color = EvaColors.TextPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, null, tint = EvaColors.EvaSecondary) },
                                        onClick = { showAttachMenu = false; onToggleImageGen() }
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (input.isEmpty()) {
                                    Text(if (uiState.imageGenMode) "Describe the image..." else "Ask ${com.rushikesh.eva.config.AppBrandName}", color = EvaColors.TextMuted, fontSize = 15.5.sp)
                                }
                                BasicTextField(
                                    value = input,
                                    onValueChange = { input = it; onDraftChange(it) },
                                    textStyle = TextStyle(color = EvaColors.TextPrimary, fontSize = 15.5.sp, lineHeight = 22.sp),
                                    cursorBrush = SolidColor(EvaColors.EvaPrimary),
                                    maxLines = 5,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            IconButton(
                                onClick = {
                                    val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to ${com.rushikesh.eva.config.AppBrandName}...")
                                    }
                                    runCatching { speechLauncher.launch(i) }
                                },
                                modifier = Modifier.size(38.dp)
                            ) { Icon(Icons.Rounded.Mic, "Dictate", tint = EvaColors.TextSecondary, modifier = Modifier.size(21.dp)) }

                            Spacer(Modifier.width(2.dp))

                            val canSend = input.isNotBlank() || uiState.attachment != null
                            when {
                                uiState.isSending -> IconButton(
                                    onClick = onStopGenerating,
                                    modifier = Modifier.size(40.dp).clip(CircleShape).background(EvaColors.EvaCard)
                                ) { Icon(Icons.Rounded.Stop, "Stop", tint = Color.White, modifier = Modifier.size(20.dp)) }

                                canSend -> IconButton(
                                    onClick = {
                                        val text = input.trim()
                                        input = ""
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSend(text)
                                    },
                                    modifier = Modifier.size(40.dp).clip(CircleShape).background(EvaColors.EvaPrimary)
                                ) { Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = Color.Black, modifier = Modifier.size(19.dp)) }

                                else -> IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onStartVoiceCall()
                                    },
                                    modifier = Modifier.size(40.dp).clip(CircleShape).background(EvaColors.GeminiBrush)
                                ) { Icon(Icons.Rounded.GraphicEq, "${com.rushikesh.eva.config.AppBrandName} Live", tint = Color.White, modifier = Modifier.size(21.dp)) }
                            }
                        }
                    }
                }
            }
        ) { pad ->
            Box(modifier = Modifier.fillMaxSize().padding(pad)) {
                if (uiState.messages.isEmpty() && !uiState.isSending) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Hello, Rushikesh",
                            style = TextStyle(brush = EvaColors.GeminiBrush, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("How can I help you today?", fontSize = 21.sp, color = EvaColors.TextMuted)
                        Spacer(Modifier.height(26.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SuggestionPill("Start ${com.rushikesh.eva.config.AppBrandName} Live") { onStartVoiceCall() }
                            SuggestionPill("Generate image") { onToggleImageGen() }
                            SuggestionPill("Analyze photo") { cameraLauncher.launch(null) }
                            SuggestionPill("Read PDF / file") { fileLauncher.launch(arrayOf("application/pdf", "text/*")) }
                            SuggestionPill("Today's plan") { onSend("Show my plan and reminders for today") }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(uiState.messages, key = { it.id }) { msg ->
                            if (msg.role == "user") {
                                UserMessageBubble(
                                    msg = msg,
                                    onCopy = { clipboard.setText(AnnotatedString(msg.text)) },
                                    onEdit = { editTarget = msg },
                                    onZoomBitmap = { zoomBitmap = it }
                                )
                            } else {
                                AssistantMessageRow(
                                    msg = msg,
                                    isPlayingTts = playingTtsId == msg.id,
                                    isLoadingTts = uiState.ttsLoadingId == msg.id,
                                    onCopy = { clipboard.setText(AnnotatedString(cleanEvaText(msg.text))) },
                                    onShare = { shareText(context, cleanEvaText(msg.text) + (msg.imageUrl?.let { "\n$it" }.orEmpty())) },
                                    onToggleTts = { onToggleTts(msg) },
                                    onRegenerate = { onRegenerate(msg) },
                                    onRetry = { onRetry(msg) },
                                    onSaveImage = onSaveImage,
                                    onZoomImage = { zoomUrl = it }
                                )
                            }
                        }
                        if (uiState.isSending) item(key = "thinking") {
                            Column {
                                EvaThinkingRow()
                                val prog = uiState.activeJobProgress
                                if (!prog.isNullOrBlank()) {
                                    Text(
                                        text = prog,
                                        color = EvaColors.TextMuted,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(start = 52.dp, top = 2.dp, end = 16.dp, bottom = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (showScrollDown) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val last = (uiState.messages.size - 1).coerceAtLeast(0)
                                    listState.animateScrollToItem(last)
                                }
                            },
                            modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp)
                                .size(38.dp).clip(CircleShape).background(EvaColors.EvaCard)
                                .border(1.dp, EvaColors.BorderSubtle, CircleShape)
                        ) { Icon(Icons.Rounded.KeyboardArrowDown, "Bottom", tint = EvaColors.TextPrimary) }
                    }
                }
            }
        }
    }

    if (showGallery) {
        GalleryDialog(
            items = uiState.galleryItems,
            onDismiss = { showGallery = false },
            onOpenImage = { zoomUrl = it },
            onSave = onSaveImage
        )
    }
    if (showMemory) {
        MemoryDialog(
            summary = uiState.memorySummary,
            isLoading = uiState.isLoadingMemory,
            onRefresh = onRefreshMemory,
            onDismiss = { showMemory = false }
        )
    }
    if (showConnectors) {
        ConnectorsDialog(
            servers = uiState.mcpServers,
            isLoading = uiState.isLoadingMcp,
            onRefreshAll = { onRefreshMcp(true) },
            onToggle = onToggleMcp,
            onRefreshOne = onRefreshOneMcp,
            onSaveServer = onSaveMcp,
            onDeleteServer = onDeleteMcp,
            onDismiss = { showConnectors = false }
        )
    }
    if (showDailyOs) { DailyOsDialog(onDismiss = { showDailyOs = false }) }
    if (showFinance) { FinanceDialog(onDismiss = { showFinance = false }) }
    if (showCalls) { CallsDialog(onDismiss = { showCalls = false }) }
    if (showVault) { VaultDialog(onDismiss = { showVault = false }) }
    if (showBackgroundTasks) { BackgroundTasksDialog(onDismiss = { showBackgroundTasks = false }) }
    if (showPhoneControl) {
        PhoneControlDialog(onDismiss = { showPhoneControl = false })
    }
    if (showActionLogs) {
        ActionLogsDialog(
            logs = uiState.actionLogs,
            onRefresh = onRefreshActionLogs,
            onDismiss = { showActionLogs = false }
        )
    }
    renameTarget?.let { target ->
        TextInputDialog(
            title = "Rename Session",
            initialValue = target.title,
            confirmLabel = "Save",
            onDismiss = { renameTarget = null },
            onConfirm = { newTitle -> onRenameSession(target.id, newTitle); renameTarget = null }
        )
    }
    deleteTarget?.let { target ->
        ConfirmDeleteDialog(
            title = "Delete Session?",
            message = "\"${target.title}\" ani yatle sagale messages delete hotil.",
            onDismiss = { deleteTarget = null },
            onConfirm = { onDeleteSession(target.id); deleteTarget = null }
        )
    }
    editTarget?.let { target ->
        TextInputDialog(
            title = "Edit & Resend",
            initialValue = target.text,
            confirmLabel = "Resend",
            onDismiss = { editTarget = null },
            onConfirm = { newText -> onEditAndResend(target, newText); editTarget = null }
        )
    }
    if (!zoomUrl.isNullOrBlank() || zoomBitmap != null) {
        ImageZoomDialog(
            imageUrl = zoomUrl,
            localBitmap = zoomBitmap,
            onDismiss = { zoomUrl = null; zoomBitmap = null },
            onSave = { onSaveImage(it) },
            onShare = { shareText(context, it) }
        )
    }
}

@Composable
private fun SuggestionPill(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = EvaColors.EvaSurface,
        border = BorderStroke(1.dp, EvaColors.BorderSubtle)
    ) {
        Text(
            text = label,
            color = EvaColors.TextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun ActivePillTag(label: String, onClear: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = EvaColors.EvaPrimary.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(label, color = EvaColors.EvaPrimary, style = MaterialTheme.typography.labelMedium)
            Icon(Icons.Rounded.Close, "Clear", tint = EvaColors.EvaPrimary, modifier = Modifier.size(16.dp).clickable(onClick = onClear))
        }
    }
}

@Composable
private fun UserMessageBubble(
    msg: ChatMessage,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onZoomBitmap: (Bitmap) -> Unit
) {
    val bmp = remember(msg.localImageB64) {
        msg.localImageB64?.let { b64 ->
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
    }
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Surface(
            shape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp),
            color = EvaColors.UserBubble,
            modifier = Modifier.widthIn(max = 295.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp)) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp)).clickable { onZoomBitmap(bmp) }
                    )
                    if (msg.text.isNotBlank()) Spacer(Modifier.height(8.dp))
                }
                if (msg.text.isNotBlank()) {
                    Text(msg.text, color = EvaColors.TextPrimary, fontSize = 15.5.sp, lineHeight = 22.sp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconButton(onClick = onEdit, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.Edit, "Edit", tint = EvaColors.TextMuted, modifier = Modifier.size(14.dp))
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.ContentCopy, "Copy", tint = EvaColors.TextMuted, modifier = Modifier.size(14.dp))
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
    onShare: () -> Unit,
    onToggleTts: () -> Unit,
    onRegenerate: () -> Unit,
    onRetry: () -> Unit,
    onSaveImage: (String) -> Unit,
    onZoomImage: (String) -> Unit
) {
    val timeText = remember(msg.timestampMs) {
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(msg.timestampMs))
    }
    if (msg.isError) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = EvaColors.Danger.copy(alpha = 0.14f),
            modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.Danger.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
        ) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(msg.text, color = Color(0xFFFFB4AB), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(50)) {
                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Retry")
                }
            }
        }
        return
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier.padding(top = 2.dp).size(26.dp).clip(CircleShape).background(EvaColors.GeminiBrush),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (msg.text.isNotBlank()) {
                EvaMarkdownContent(raw = msg.text, accent = EvaColors.EvaPrimary)
            }
            val imgUrl = msg.imageUrl
            if (!imgUrl.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(EvaColors.EvaSurface).clickable { onZoomImage(imgUrl) }
                ) {
                    AsyncImage(model = imgUrl, contentDescription = "Generated image", contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
                    IconButton(
                        onClick = { onSaveImage(imgUrl) },
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
                    ) { Icon(Icons.Rounded.Download, "Save", tint = Color.White, modifier = Modifier.size(17.dp)) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onToggleTts, modifier = Modifier.size(30.dp)) {
                    when {
                        isLoadingTts -> CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = EvaColors.EvaPrimary)
                        isPlayingTts -> Icon(Icons.Rounded.Stop, "Stop", tint = EvaColors.EvaPrimary, modifier = Modifier.size(16.dp))
                        else -> Icon(Icons.Rounded.VolumeUp, "Speak", tint = EvaColors.TextMuted, modifier = Modifier.size(16.dp))
                    }
                }
                IconButton(onClick = onCopy, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.ContentCopy, "Copy", tint = EvaColors.TextMuted, modifier = Modifier.size(15.dp))
                }
                IconButton(onClick = onRegenerate, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Refresh, "Regenerate", tint = EvaColors.TextMuted, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onShare, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Share, "Share", tint = EvaColors.TextMuted, modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.width(4.dp))
                val tag = when (msg.source) { "honcho" -> " • synced"; "live" -> " • live"; "mcp" -> " • mcp"; else -> "" }
                Text("$timeText$tag", style = MaterialTheme.typography.labelSmall, color = EvaColors.TextMuted)
            }
        }
    }
}

@Composable
private fun EvaThinkingRow() {
    val inf = rememberInfiniteTransition(label = "think")
    val pulse by inf.animateFloat(0.35f, 1f, infiniteRepeatable(tween(750), RepeatMode.Reverse), label = "pulse")
    Row(modifier = Modifier.fillMaxWidth().alpha(pulse), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(26.dp).clip(CircleShape).background(EvaColors.GeminiBrush),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier.width(148.dp).height(10.dp).clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(EvaColors.EvaPrimary.copy(alpha = 0.6f), EvaColors.EvaSecondary.copy(alpha = 0.45f), EvaColors.EvaCard)))
        )
    }
}
