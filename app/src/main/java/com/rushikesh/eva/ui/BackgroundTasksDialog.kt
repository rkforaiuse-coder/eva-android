package com.rushikesh.eva.ui

import android.content.ClipData
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.BuildConfig
import com.rushikesh.eva.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private data class BgTaskUpdateItem(
    val id: Int,
    val summary: String,
    val kind: String,
    val createdAtSec: Double
)

private data class BgTaskItem(
    val id: String,
    val title: String,
    val goal: String,
    val mode: String,
    val intervalSec: Int,
    val stepCount: Int,
    val maxSteps: Int,
    val status: String,
    val notes: String,
    val lastUpdate: String,
    val updates: List<BgTaskUpdateItem>
)

private val bgHttpClient by lazy {
    com.rushikesh.eva.network.EgAuth.newClientBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()
}
private val bgGson by lazy { Gson() }
private val bgJsonMedia = "application/json; charset=utf-8".toMediaType()

private fun formatTaskInterval(sec: Int): String {
    val m = (sec / 60).coerceAtLeast(1)
    return if (m % 60 == 0) "${m / 60}h" else "${m}m"
}

private fun formatEpochSec(sec: Double): String {
    if (sec <= 0.0) return ""
    return runCatching {
        SimpleDateFormat("hh:mm a, dd MMM", Locale.getDefault()).format(Date((sec * 1000.0).toLong()))
    }.getOrDefault("")
}

@Composable
fun BackgroundTasksDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val persona = com.rushikesh.eva.config.DefaultPersona.id

    var tasks by remember { mutableStateOf<List<BgTaskItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    var showCreateForm by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var newGoal by remember { mutableStateOf("") }
    var newMode by remember { mutableStateOf("research") }
    var newIntervalMin by remember { mutableIntStateOf(15) }
    var creating by remember { mutableStateOf(false) }

    suspend fun getBaseUrl(): String =
        SettingsStore(context).settingsFlow.first().cleanWorkerUrl().trimEnd('/')

    suspend fun fetchTasks() {
        loading = true
        errorMsg = null
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val base = getBaseUrl()
                val req = Request.Builder().url("$base/api/tasks?persona=$persona").get().build()
                bgHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Server HTTP ${resp.code}")
                    val raw = resp.body?.string().orEmpty()
                    val root = bgGson.fromJson(raw, JsonObject::class.java)
                    val arr = root.getAsJsonArray("tasks")
                    val list = mutableListOf<BgTaskItem>()
                    if (arr != null) {
                        for (el in arr) {
                            val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                            val ups = mutableListOf<BgTaskUpdateItem>()
                            val uArr = o.getAsJsonArray("updates")
                            if (uArr != null) {
                                for (uel in uArr) {
                                    val uo = uel.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                                    ups.add(
                                        BgTaskUpdateItem(
                                            id = uo.get("id")?.asInt ?: 0,
                                            summary = uo.get("summary")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                            kind = uo.get("kind")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                            createdAtSec = uo.get("created_at")?.asDouble ?: 0.0
                                        )
                                    )
                                }
                            }
                            list.add(
                                BgTaskItem(
                                    id = o.get("id")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                    title = o.get("title")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                    goal = o.get("goal")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                    mode = o.get("mode")?.takeIf { !it.isJsonNull }?.asString.orEmpty().ifBlank { "research" },
                                    intervalSec = o.get("interval_sec")?.asInt ?: 900,
                                    stepCount = o.get("step_count")?.asInt ?: 0,
                                    maxSteps = o.get("max_steps")?.asInt ?: 12,
                                    status = o.get("status")?.takeIf { !it.isJsonNull }?.asString.orEmpty().ifBlank { "running" },
                                    notes = o.get("notes")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                    lastUpdate = o.get("last_update")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                    updates = ups
                                )
                            )
                        }
                    }
                    list
                }
            }
        }
        res.onSuccess { tasks = it }
            .onFailure { errorMsg = it.message ?: "Failed to load tasks" }
        loading = false
    }

    fun performAction(taskId: String, action: String, intervalMin: Int? = null) {
        scope.launch {
            busyId = taskId
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val base = getBaseUrl()
                    val req = if (action == "delete") {
                        Request.Builder().url("$base/api/tasks/$taskId").delete().build()
                    } else {
                        val body = JsonObject().apply {
                            addProperty("action", action)
                            if (intervalMin != null) addProperty("interval_minutes", intervalMin)
                        }
                        Request.Builder()
                            .url("$base/api/tasks/$taskId/action")
                            .post(body.toString().toRequestBody(bgJsonMedia))
                            .build()
                    }
                    bgHttpClient.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
            }
            busyId = null
            if (ok) {
                val msg = when (action) {
                    "run_now" -> "Running next step now"
                    "pause" -> "Task paused"
                    "resume" -> "Task resumed"
                    "stop" -> "Task stopped"
                    "delete" -> "Task deleted"
                    "interval" -> "Interval updated to ${intervalMin}m"
                    else -> "Updated"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                fetchTasks()
            } else {
                Toast.makeText(context, "Action failed — check server connection", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun createNewTask() {
        val g = newGoal.trim()
        if (g.isBlank()) {
            Toast.makeText(context, "Enter task instructions first", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            creating = true
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val base = getBaseUrl()
                    val body = JsonObject().apply {
                        addProperty("persona", persona)
                        addProperty("title", newTitle.trim().ifBlank { g.take(50) })
                        addProperty("goal", g)
                        addProperty("mode", newMode)
                        addProperty("interval_minutes", newIntervalMin)
                    }
                    val req = Request.Builder()
                        .url("$base/api/tasks")
                        .post(body.toString().toRequestBody(bgJsonMedia))
                        .build()
                    bgHttpClient.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
            }
            creating = false
            if (ok) {
                newTitle = ""
                newGoal = ""
                showCreateForm = false
                Toast.makeText(context, "Background task started", Toast.LENGTH_SHORT).show()
                fetchTasks()
            } else {
                Toast.makeText(context, "Could not create task", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun buildReportText(t: BgTaskItem): String = buildString {
        appendLine(t.title)
        appendLine("Status: ${t.status.uppercase()} | Mode: ${t.mode} | Every ${formatTaskInterval(t.intervalSec)} | Steps: ${t.stepCount}/${t.maxSteps}")
        appendLine("Goal: ${t.goal}")
        appendLine()
        if (t.updates.isNotEmpty()) {
            appendLine("Updates:")
            t.updates.reversed().forEach { u ->
                val ts = formatEpochSec(u.createdAtSec)
                appendLine("- [$ts] ${u.summary}")
            }
        } else if (t.lastUpdate.isNotBlank()) {
            appendLine(t.lastUpdate)
        }
        if (t.notes.isNotBlank()) {
            appendLine()
            appendLine("Research Notes:")
            appendLine(t.notes)
        }
    }

    LaunchedEffect(persona) { fetchTasks() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            shape = RoundedCornerShape(22.dp),
            color = EvaColors.EvaBg,
            border = BorderStroke(1.dp, EvaColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = EvaColors.EvaPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Background Tasks",
                            color = EvaColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "${com.rushikesh.eva.config.AppBrandName} VPS autonomous worker",
                            color = EvaColors.TextMuted,
                            fontSize = 12.sp
                        )
                    }
                    Surface(
                        onClick = { showCreateForm = !showCreateForm },
                        shape = RoundedCornerShape(50),
                        color = EvaColors.EvaPrimary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Add, "New", tint = EvaColors.EvaPrimary, modifier = Modifier.size(16.dp))
                            Text("New", color = EvaColors.EvaPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = { scope.launch { fetchTasks() } }) {
                        Icon(Icons.Rounded.Refresh, "Refresh", tint = EvaColors.TextSecondary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Close", tint = EvaColors.TextSecondary)
                    }
                }

                HorizontalDivider(color = EvaColors.BorderSubtle)

                // Create Task Form
                if (showCreateForm) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = EvaColors.EvaSurface,
                        border = BorderStroke(1.dp, EvaColors.BorderSubtle)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("New Background Task", color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            val tfColors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EvaColors.EvaPrimary,
                                unfocusedBorderColor = EvaColors.BorderSubtle,
                                focusedTextColor = EvaColors.TextPrimary,
                                unfocusedTextColor = EvaColors.TextPrimary
                            )
                            OutlinedTextField(
                                value = newTitle,
                                onValueChange = { newTitle = it },
                                label = { Text("Title (optional)", color = EvaColors.TextMuted) },
                                singleLine = true,
                                colors = tfColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newGoal,
                                onValueChange = { newGoal = it },
                                label = { Text("Task instructions / topic", color = EvaColors.TextMuted) },
                                minLines = 2,
                                maxLines = 4,
                                colors = tfColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Mode:", color = EvaColors.TextMuted, fontSize = 12.sp)
                                listOf("research" to "Research", "monitor" to "Monitor").forEach { (k, lbl) ->
                                    TaskChip(lbl, selected = newMode == k) { newMode = k }
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Every:", color = EvaColors.TextMuted, fontSize = 12.sp)
                                listOf(5, 15, 30, 60).forEach { m ->
                                    TaskChip(if (m == 60) "1h" else "${m}m", selected = newIntervalMin == m) {
                                        newIntervalMin = m
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TaskChip("Cancel", selected = false) { showCreateForm = false }
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    onClick = { if (!creating) createNewTask() },
                                    shape = RoundedCornerShape(50),
                                    color = EvaColors.EvaPrimary
                                ) {
                                    Text(
                                        if (creating) "Starting..." else "Start Task",
                                        color = Color(0xFF0A0F1A),
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        loading && tasks.isEmpty() -> {
                            CircularProgressIndicator(
                                color = EvaColors.EvaPrimary,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        errorMsg != null && tasks.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(errorMsg ?: "Error", color = EvaColors.Danger, fontSize = 14.sp)
                                Spacer(Modifier.height(10.dp))
                                TaskChip("Retry", selected = true) { scope.launch { fetchTasks() } }
                            }
                        }
                        tasks.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Rounded.Schedule, null, tint = EvaColors.TextMuted, modifier = Modifier.size(40.dp))
                                Spacer(Modifier.height(10.dp))
                                Text("No background tasks yet", color = EvaColors.TextPrimary, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Tap New above or ask ${com.rushikesh.eva.config.AppBrandName} to research or monitor a topic with periodic updates.",
                                    color = EvaColors.TextMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                contentPadding = PaddingValues(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(tasks, key = { it.id }) { task ->
                                    val isExpanded = expandedId == task.id
                                    val isBusy = busyId == task.id
                                    val statusColor = when (task.status) {
                                        "running" -> EvaColors.Success
                                        "paused" -> Color(0xFFF59E0B)
                                        "completed" -> EvaColors.EvaPrimary
                                        else -> EvaColors.TextMuted
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = EvaColors.EvaSurface,
                                        border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .background(statusColor, CircleShape)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    task.title,
                                                    color = EvaColors.TextPrimary,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 15.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = statusColor.copy(alpha = 0.16f),
                                                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f))
                                                ) {
                                                    Text(
                                                        task.status.replaceFirstChar { it.uppercase() },
                                                        color = statusColor,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }

                                            Text(
                                                "${task.mode.replaceFirstChar { it.uppercase() }} • Every ${formatTaskInterval(task.intervalSec)} • Step ${task.stepCount}/${task.maxSteps} • ID: ${task.id}",
                                                color = EvaColors.TextMuted,
                                                fontSize = 12.sp
                                            )

                                            if (task.lastUpdate.isNotBlank()) {
                                                Text(
                                                    task.lastUpdate,
                                                    color = EvaColors.TextSecondary,
                                                    fontSize = 13.sp,
                                                    maxLines = if (isExpanded) 20 else 3,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            // Interval quick chips for active/paused tasks
                                            if (task.status == "running" || task.status == "paused") {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("Interval:", color = EvaColors.TextMuted, fontSize = 11.5.sp)
                                                    val curMin = (task.intervalSec / 60).coerceAtLeast(1)
                                                    listOf(5, 15, 30, 60).forEach { m ->
                                                        TaskChip(
                                                            label = if (m == 60) "1h" else "${m}m",
                                                            selected = curMin == m
                                                        ) {
                                                            if (!isBusy) performAction(task.id, "interval", m)
                                                        }
                                                    }
                                                }
                                            }

                                            // Action buttons row
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (task.status == "running") {
                                                    TaskIconAction(Icons.Rounded.PlayArrow, "Run Now", EvaColors.EvaPrimary) {
                                                        if (!isBusy) performAction(task.id, "run_now")
                                                    }
                                                    TaskIconAction(Icons.Rounded.Pause, "Pause", Color(0xFFF59E0B)) {
                                                        if (!isBusy) performAction(task.id, "pause")
                                                    }
                                                    TaskIconAction(Icons.Rounded.Stop, "Stop", EvaColors.Danger) {
                                                        if (!isBusy) performAction(task.id, "stop")
                                                    }
                                                } else if (task.status == "paused") {
                                                    TaskIconAction(Icons.Rounded.PlayArrow, "Resume", EvaColors.Success) {
                                                        if (!isBusy) performAction(task.id, "resume")
                                                    }
                                                    TaskIconAction(Icons.Rounded.Stop, "Stop", EvaColors.Danger) {
                                                        if (!isBusy) performAction(task.id, "stop")
                                                    }
                                                } else {
                                                    TaskIconAction(Icons.Rounded.PlayArrow, "Re-run", EvaColors.EvaPrimary) {
                                                        if (!isBusy) performAction(task.id, "run_now")
                                                    }
                                                }

                                                Spacer(Modifier.weight(1f))

                                                IconButton(
                                                    onClick = { if (!isBusy) performAction(task.id, "delete") },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(Icons.Rounded.Delete, "Delete", tint = EvaColors.TextMuted, modifier = Modifier.size(18.dp))
                                                }

                                                IconButton(
                                                    onClick = { expandedId = if (isExpanded) null else task.id },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                        "Details",
                                                        tint = EvaColors.TextSecondary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }

                                            // Expanded report & Copy/Share
                                            if (isExpanded) {
                                                HorizontalDivider(color = EvaColors.BorderSubtle)
                                                Text("Goal: ${task.goal}", color = EvaColors.TextMuted, fontSize = 12.sp)
                                                if (task.updates.isNotEmpty()) {
                                                    Text("Recent Updates", color = EvaColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                                    task.updates.forEach { u ->
                                                        Surface(
                                                            shape = RoundedCornerShape(10.dp),
                                                            color = EvaColors.EvaCard,
                                                            modifier = Modifier.fillMaxWidth()
                                                        ) {
                                                            Column(modifier = Modifier.padding(10.dp)) {
                                                                val ts = formatEpochSec(u.createdAtSec)
                                                                Text(
                                                                    "${u.kind.replaceFirstChar { it.uppercase() }} • $ts",
                                                                    color = EvaColors.EvaPrimary,
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.Medium
                                                                )
                                                                Spacer(Modifier.height(3.dp))
                                                                Text(u.summary, color = EvaColors.TextPrimary, fontSize = 12.5.sp)
                                                            }
                                                        }
                                                    }
                                                }
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    TaskIconAction(Icons.Rounded.ContentCopy, "Copy Report", EvaColors.TextPrimary) {
                                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                        cm.setPrimaryClip(ClipData.newPlainText(task.title, buildReportText(task)))
                                                        Toast.makeText(context, "Report copied", Toast.LENGTH_SHORT).show()
                                                    }
                                                    TaskIconAction(Icons.Rounded.Share, "Share", EvaColors.EvaPrimary) {
                                                        val send = Intent(Intent.ACTION_SEND).apply {
                                                            type = "text/plain"
                                                            putExtra(Intent.EXTRA_SUBJECT, task.title)
                                                            putExtra(Intent.EXTRA_TEXT, buildReportText(task))
                                                        }
                                                        context.startActivity(Intent.createChooser(send, "Share Task Report"))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) EvaColors.EvaPrimary.copy(alpha = 0.18f) else EvaColors.EvaCard,
        border = BorderStroke(1.dp, if (selected) EvaColors.EvaPrimary.copy(alpha = 0.5f) else EvaColors.BorderSubtle)
    ) {
        Text(
            label,
            color = if (selected) EvaColors.EvaPrimary else EvaColors.TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun TaskIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = tint.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(14.dp))
            Text(label, color = tint, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}
