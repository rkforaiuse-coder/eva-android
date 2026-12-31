package com.rushikesh.eva.ui

import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rushikesh.eva.data.ChatSession
import java.util.Calendar

private fun groupSessions(list: List<ChatSession>): List<Pair<String, List<ChatSession>>> {
    if (list.isEmpty()) return emptyList()
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val todayStart = cal.timeInMillis
    val yesterdayStart = todayStart - 86_400_000L
    val weekStart = todayStart - (7L * 86_400_000L)

    val pinned = mutableListOf<ChatSession>()
    val today = mutableListOf<ChatSession>()
    val yesterday = mutableListOf<ChatSession>()
    val week = mutableListOf<ChatSession>()
    val older = mutableListOf<ChatSession>()

    list.forEach { s ->
        when {
            s.isPinned -> pinned.add(s)
            s.updatedAtMs >= todayStart -> today.add(s)
            s.updatedAtMs >= yesterdayStart -> yesterday.add(s)
            s.updatedAtMs >= weekStart -> week.add(s)
            else -> older.add(s)
        }
    }
    return buildList {
        if (pinned.isNotEmpty()) add("Pinned" to pinned)
        if (today.isNotEmpty()) add("Today" to today)
        if (yesterday.isNotEmpty()) add("Yesterday" to yesterday)
        if (week.isNotEmpty()) add("Last 7 days" to week)
        if (older.isNotEmpty()) add("Older" to older)
    }
}

@Composable
fun EvaDrawerContent(
    sessions: List<ChatSession>,
    activeSessionId: String,
    searchQuery: String,
    galleryCount: Int,
    onSearchChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onSelectSession: (String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onRenameSession: (ChatSession) -> Unit,
    onDeleteSession: (ChatSession) -> Unit,
    onOpenGallery: () -> Unit,
    onOpenMemory: () -> Unit,
    connectorCount: Int = 0,
    onOpenConnectors: () -> Unit = {},
    onOpenActionLogs: () -> Unit = {},
    onOpenPhoneControl: () -> Unit = {},
    onOpenDailyOs: () -> Unit = {},
    onOpenFinance: () -> Unit = {},
    onOpenCalls: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    onOpenTasks: () -> Unit = {},
    onOpenSettings: () -> Unit
) {
    val grouped = remember(sessions) { groupSessions(sessions) }

    ModalDrawerSheet(
        drawerContainerColor = EvaColors.EvaSurface,
        drawerContentColor = EvaColors.TextPrimary,
        modifier = Modifier.width(308.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier.size(32.dp).clip(CircleShape).background(EvaColors.GeminiBrush),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                Column {
                    Text(com.rushikesh.eva.config.AppBrandName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                    Text("v4.5.4 • Turbo + Auto-Return", style = MaterialTheme.typography.labelSmall, color = EvaColors.TextMuted)
                }
            }

            Spacer(Modifier.height(12.dp))

            // New Chat button
            Surface(
                onClick = onNewChat,
                shape = RoundedCornerShape(50),
                color = EvaColors.EvaPrimary.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.45f), RoundedCornerShape(50))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.AddComment, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(20.dp))
                    Text("New Chat Session", color = EvaColors.EvaPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                }
            }

            Spacer(Modifier.height(10.dp))

            // Search bar
            Surface(
                shape = RoundedCornerShape(50),
                color = EvaColors.EvaCard,
                modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(50))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, null, tint = EvaColors.TextMuted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text("Search chats...", color = EvaColors.TextMuted, fontSize = 13.5.sp)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = TextStyle(color = EvaColors.TextPrimary, fontSize = 13.5.sp),
                            cursorBrush = SolidColor(EvaColors.EvaPrimary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = EvaColors.TextMuted,
                            modifier = Modifier.size(16.dp).clickable { onSearchChange("") }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Session list
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (grouped.isEmpty()) {
                    item {
                        Text(
                            text = if (searchQuery.isBlank()) "Ajun sessions nahit." else "Match sapadla nahi.",
                            color = EvaColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                grouped.forEach { (label, bucket) ->
                    item(key = "hdr_$label") {
                        Text(
                            text = label,
                            color = EvaColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 4.dp)
                        )
                    }
                    items(bucket, key = { it.id }) { session ->
                        SessionRowItem(
                            session = session,
                            selected = session.id == activeSessionId,
                            onClick = { onSelectSession(session.id) },
                            onTogglePin = { onTogglePin(session.id, !session.isPinned) },
                            onRename = { onRenameSession(session) },
                            onDelete = { onDeleteSession(session) }
                        )
                    }
                }
            }

            HorizontalDivider(color = EvaColors.BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))

            var toolsExpanded by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { toolsExpanded = !toolsExpanded }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Extension, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Tools & Modules",
                        color = EvaColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    if (toolsExpanded) "▲" else "▼",
                    color = EvaColors.TextMuted,
                    fontSize = 12.sp
                )
            }

            if (toolsExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 6.dp)
                ) {
                    DrawerFooterItem(Icons.Rounded.PhotoLibrary, if (galleryCount > 0) "Gallery ($galleryCount)" else "Gallery", onOpenGallery)
                    DrawerFooterItem(Icons.Rounded.Psychology, "${com.rushikesh.eva.config.AppBrandName} Memory (Honcho)", onOpenMemory)
                    DrawerFooterItem(Icons.Rounded.Extension, if (connectorCount > 0) "MCP Connectors ($connectorCount)" else "MCP Connectors", onOpenConnectors)
                    DrawerFooterItem(Icons.Rounded.WbSunny, "Daily OS & Briefings", onOpenDailyOs)
                    DrawerFooterItem(Icons.Rounded.AccountBalanceWallet, "Finance & Accounts", onOpenFinance)
                    DrawerFooterItem(Icons.Rounded.Call, "Calls & Contacts", onOpenCalls)
                    DrawerFooterItem(Icons.Rounded.Lock, "Personal Vault", onOpenVault)
                    DrawerFooterItem(Icons.Rounded.Schedule, "Background Tasks", onOpenTasks)
                    DrawerFooterItem(Icons.Rounded.PhoneAndroid, "Phone Control & Safety", onOpenPhoneControl)
                    DrawerFooterItem(Icons.Rounded.History, "Action Audit Logs", onOpenActionLogs)
                }
            }

            DrawerFooterItem(Icons.Rounded.Settings, "Settings", onOpenSettings)
        }
    }
}

@Composable
private fun SessionRowItem(
    session: ChatSession,
    selected: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) EvaColors.EvaElevated else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (session.isPinned) {
            Icon(Icons.Rounded.PushPin, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = session.title.ifBlank { "New Chat" },
                color = if (selected) Color.White else EvaColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (session.lastPreview.isNotBlank()) {
                Text(
                    text = cleanEvaText(session.lastPreview),
                    color = EvaColors.TextMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.MoreVert, "Options", tint = EvaColors.TextMuted, modifier = Modifier.size(17.dp))
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = EvaColors.EvaCard
            ) {
                DropdownMenuItem(
                    text = { Text(if (session.isPinned) "Unpin" else "Pin", color = EvaColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.PushPin, null, tint = EvaColors.EvaPrimary) },
                    onClick = { menuOpen = false; onTogglePin() }
                )
                DropdownMenuItem(
                    text = { Text("Rename", color = EvaColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = EvaColors.TextSecondary) },
                    onClick = { menuOpen = false; onRename() }
                )
                DropdownMenuItem(
                    text = { Text("Delete", color = EvaColors.Danger) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = EvaColors.Danger) },
                    onClick = { menuOpen = false; onDelete() }
                )
            }
        }
    }
}

@Composable
private fun DrawerFooterItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, tint = EvaColors.TextSecondary, modifier = Modifier.size(20.dp))
        Text(label, color = EvaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
