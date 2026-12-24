package com.rushikesh.eva.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rushikesh.eva.network.ActionLogEntry
import com.rushikesh.eva.network.McpServerInfo
import com.rushikesh.eva.network.PendingApproval
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ApprovalBannerCard(
    approvals: List<PendingApproval>,
    decidingId: String?,
    onApprove: (String) -> Unit,
    onReject: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val item = approvals.firstOrNull() ?: return
    val busy = decidingId == item.id
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = EvaColors.EvaSurface,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Security, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(17.dp))
                    Text(
                        text = "Approval Required" + if (approvals.size > 1) " (+${approvals.size - 1})" else "",
                        color = EvaColors.EvaPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(item.connectorId, color = EvaColors.TextMuted, style = MaterialTheme.typography.labelSmall)
            }
            Text(
                text = "${item.connectorName} → ${item.toolName}",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            if (item.reason.isNotBlank()) {
                Text(item.reason, color = EvaColors.TextSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (item.argsJson.isNotBlank() && item.argsJson != "{}") {
                Text(
                    text = item.argsJson.take(180),
                    color = EvaColors.TextMuted,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onReject(item.id) },
                    enabled = !busy,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Close, null, tint = EvaColors.Danger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reject", color = EvaColors.Danger)
                }
                Button(
                    onClick = { onApprove(item.id) },
                    enabled = !busy,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = EvaColors.EvaPrimary),
                    modifier = Modifier.weight(1f)
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.Black)
                    } else {
                        Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Approve", color = Color.Black, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun ConnectorsDialog(
    servers: List<McpServerInfo>,
    isLoading: Boolean,
    onRefreshAll: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onRefreshOne: (String) -> Unit,
    onSaveServer: (id: String, name: String, url: String, hdrName: String, hdrVal: String, policy: String, enabled: Boolean) -> Unit,
    onDeleteServer: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var editing by remember { mutableStateOf<McpServerInfo?>(null) }
    var addingNew by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(EvaColors.EvaBg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Extension, null, tint = EvaColors.EvaPrimary)
                    Text("MCP Connectors", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { addingNew = true }) {
                        Icon(Icons.Rounded.Add, "Add", tint = EvaColors.EvaPrimary)
                    }
                    IconButton(onClick = onRefreshAll, enabled = !isLoading) {
                        if (isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = EvaColors.EvaPrimary)
                        else Icon(Icons.Rounded.Refresh, "Refresh", tint = EvaColors.TextSecondary)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close", tint = EvaColors.TextPrimary) }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(start = 14.dp, top = 8.dp, end = 14.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                items(servers, key = { it.id }) { srv ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EvaColors.EvaSurface,
                        modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    val dot = when {
                                        !srv.enabled -> EvaColors.TextMuted
                                        srv.connected -> EvaColors.Success
                                        else -> EvaColors.Danger
                                    }
                                    Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(srv.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                        Text("${srv.id} • ${srv.toolCount} tools • ${srv.policy}", color = EvaColors.TextMuted, fontSize = 12.sp)
                                    }
                                }
                                Switch(checked = srv.enabled, onCheckedChange = { onToggle(srv.id, it) })
                            }
                            if (srv.description.isNotBlank()) {
                                Text(srv.description, color = EvaColors.TextSecondary, fontSize = 12.5.sp)
                            }
                            if (srv.error.isNotBlank() && srv.enabled) {
                                Text(srv.error, color = Color(0xFFFFB4AB), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (srv.tools.isNotEmpty()) {
                                Text(
                                    text = srv.tools.take(6).joinToString(" • ") { it.name },
                                    color = EvaColors.EvaPrimary.copy(alpha = 0.85f),
                                    fontSize = 11.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                IconButton(onClick = { onRefreshOne(srv.id) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Refresh, "Refresh", tint = EvaColors.TextSecondary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { editing = srv }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Edit, "Edit", tint = EvaColors.EvaPrimary, modifier = Modifier.size(18.dp))
                                }
                                if (srv.id != "honcho") {
                                    IconButton(onClick = { onDeleteServer(srv.id) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.Delete, "Delete", tint = EvaColors.Danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (addingNew || editing != null) {
        ConnectorEditorDialog(
            initial = editing,
            onDismiss = { addingNew = false; editing = null },
            onSave = { id, name, url, hn, hv, policy, enabled ->
                onSaveServer(id, name, url, hn, hv, policy, enabled)
                addingNew = false
                editing = null
            }
        )
    }
}

@Composable
private fun ConnectorEditorDialog(
    initial: McpServerInfo?,
    onDismiss: () -> Unit,
    onSave: (id: String, name: String, url: String, hdrName: String, hdrVal: String, policy: String, enabled: Boolean) -> Unit
) {
    var id by remember(initial) { mutableStateOf(initial?.id ?: "") }
    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var url by remember(initial) { mutableStateOf(initial?.url ?: "") }
    var hdrName by remember(initial) { mutableStateOf("Authorization") }
    var hdrVal by remember(initial) { mutableStateOf("") }
    var policy by remember(initial) { mutableStateOf(initial?.policy ?: "auto") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EvaColors.EvaSurface,
        title = { Text(if (initial == null) "Add MCP Connector" else "Edit ${initial.name}", color = Color.White, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (initial == null) {
                    OutlinedTextField(value = id, onValueChange = { id = it }, label = { Text("ID (e.g. composio, github)") }, singleLine = true)
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true)
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("MCP Server URL (https://...)") }, singleLine = true)
                OutlinedTextField(value = hdrName, onValueChange = { hdrName = it }, label = { Text("Auth Header Name (optional)") }, singleLine = true)
                OutlinedTextField(value = hdrVal, onValueChange = { hdrVal = it }, label = { Text("Auth Header Value (leave blank to keep)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("auto", "read_only", "approve_all").forEach { p ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (policy == p) EvaColors.EvaPrimary.copy(alpha = 0.22f) else EvaColors.EvaCard,
                            modifier = Modifier
                                .border(1.dp, if (policy == p) EvaColors.EvaPrimary else EvaColors.BorderSubtle, RoundedCornerShape(50))
                                .clickable { policy = p }
                        ) {
                            Text(p, color = if (policy == p) EvaColors.EvaPrimary else EvaColors.TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(id.ifBlank { name }, name.ifBlank { id }, url, hdrName, hdrVal, policy, true) },
                enabled = (id.isNotBlank() || name.isNotBlank()) && url.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = EvaColors.EvaPrimary)
            ) { Text("Save & Test", color = Color.Black, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = EvaColors.TextMuted) } }
    )
}

@Composable
fun ActionLogsDialog(
    logs: List<ActionLogEntry>,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(EvaColors.EvaBg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.History, null, tint = EvaColors.EvaSecondary)
                    Text("Action Audit Logs (${logs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Row {
                    IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, "Refresh", tint = EvaColors.EvaPrimary) }
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close", tint = EvaColors.TextPrimary) }
                }
            }
            if (logs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Ajun ekhi MCP action run zaleli nahiye.", color = EvaColors.TextMuted)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, top = 8.dp, end = 14.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    items(logs, key = { it.id }) { log ->
                        val stColor = when (log.status) {
                            "executed" -> EvaColors.Success
                            "pending_approval" -> EvaColors.EvaPrimary
                            else -> EvaColors.Danger
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = EvaColors.EvaSurface,
                            modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${log.connectorId}.${log.toolName}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                    Text(log.status, color = stColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Text("${fmt.format(Date(log.ts))} • ${log.source} • ${log.risk}", color = EvaColors.TextMuted, fontSize = 11.5.sp)
                                if (log.resultPreview.isNotBlank()) {
                                    Text(log.resultPreview, color = EvaColors.TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
