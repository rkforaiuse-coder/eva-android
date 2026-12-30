package com.rushikesh.eva.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.data.SettingsStore
import com.rushikesh.eva.phone.CallsSyncHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class CallEntryUi(
    val id: String,
    val callerName: String,
    val dateIst: String,
    val summary: String,
    val actionItems: List<String>
)

data class ContactEntryUi(
    val id: String,
    val name: String,
    val phone: String,
    val relation: String
)

@Composable
fun CallsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember { com.rushikesh.eva.network.EgAuth.newClientBuilder().build() }
    val gson = remember { Gson() }

    var tab by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }

    var calls by remember { mutableStateOf<List<CallEntryUi>>(emptyList()) }
    var contacts by remember { mutableStateOf<List<ContactEntryUi>>(emptyList()) }
    var contactsCount by remember { mutableIntStateOf(0) }
    var callsCount by remember { mutableIntStateOf(0) }
    var proactiveEnabled by remember { mutableStateOf(true) }

    suspend fun baseUrl(): String =
        SettingsStore(context).settingsFlow.first().cleanWorkerUrl().trimEnd('/')

    fun loadDashboard() {
        scope.launch {
            loading = true
            try {
                val url = "${baseUrl()}/api/calls/dashboard"
                val bodyStr = withContext(Dispatchers.IO) {
                    client.newCall(Request.Builder().url(url).get().build()).execute().use { r -> if (!r.isSuccessful) error("HTTP ${r.code}"); r.body?.string().orEmpty() }
                }
                val root = gson.fromJson(bodyStr, JsonObject::class.java)
                val stats = root?.getAsJsonObject("stats")
                contactsCount = stats?.get("contacts_count")?.asInt ?: 0
                callsCount = stats?.get("calls_count")?.asInt ?: 0
                proactiveEnabled = root?.getAsJsonObject("proactive")?.get("enabled")?.asString != "0"

                val cList = mutableListOf<CallEntryUi>()
                root?.getAsJsonArray("recent_calls")?.forEach { el ->
                    val o = el.asJsonObject
                    val acts = mutableListOf<String>()
                    o.getAsJsonArray("action_items")?.forEach { a -> acts.add(a.asString) }
                    cList.add(
                        CallEntryUi(
                            id = o.get("id")?.asString.orEmpty(),
                            callerName = o.get("caller_name")?.asString ?: "Unknown",
                            dateIst = o.get("date_ist")?.asString.orEmpty(),
                            summary = o.get("summary")?.asString.orEmpty(),
                            actionItems = acts
                        )
                    )
                }
                calls = cList

                val ctList = mutableListOf<ContactEntryUi>()
                root?.getAsJsonArray("contacts")?.forEach { el ->
                    val o = el.asJsonObject
                    ctList.add(
                        ContactEntryUi(
                            id = o.get("id")?.asString.orEmpty(),
                            name = o.get("name")?.asString.orEmpty(),
                            phone = o.get("phone_raw")?.asString.orEmpty(),
                            relation = o.get("relation")?.asString.orEmpty()
                        )
                    )
                }
                contacts = ctList
            } catch (e: Exception) {
                statusMsg = "Load error: ${e.message}"
            } finally {
                loading = false
            }
        }
    }

    fun doContactsSync() {
        scope.launch {
            loading = true
            statusMsg = "Syncing phonebook..."
            val res = CallsSyncHelper.syncPhonebook(context, baseUrl())
            res.onSuccess { n ->
                statusMsg = "Synced $n contacts"
                Toast.makeText(context, "Synced $n contacts", Toast.LENGTH_SHORT).show()
                loadDashboard()
            }.onFailure { e ->
                statusMsg = "Sync failed: ${e.message}"
                loading = false
            }
        }
    }

    fun doScanRecordings() {
        scope.launch {
            loading = true
            statusMsg = "Scanning Call Recordings..."
            val res = CallsSyncHelper.scanAndUploadRecordings(context, baseUrl())
            res.onSuccess { n ->
                statusMsg = if (n > 0) "Uploaded & summarized $n new call(s)" else "No new call recordings found"
                Toast.makeText(context, statusMsg, Toast.LENGTH_SHORT).show()
                loadDashboard()
            }.onFailure { e ->
                statusMsg = "Scan failed: ${e.message}"
                loading = false
            }
        }
    }

    val contactsPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) doContactsSync() else Toast.makeText(context, "Contacts permission denied", Toast.LENGTH_SHORT).show()
    }
    val audioPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) doScanRecordings() else Toast.makeText(context, "Audio storage permission denied", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(Unit) { loadDashboard() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxSize().systemBarsPadding(),
            color = Color(0xFF0E1016)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Call, contentDescription = null, tint = Color(0xFF60A5FA))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Calls & Contacts", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("$callsCount calls • $contactsCount contacts", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        }
                    }
                    Row {
                        IconButton(onClick = { loadDashboard() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = Color.White)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                                doContactsSync()
                            } else {
                                contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sync Contacts", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
                            if (ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED) {
                                doScanRecordings()
                            } else {
                                audioPermLauncher.launch(perm)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scan Calls", fontSize = 12.sp, color = Color.White)
                    }
                }

                if (statusMsg.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(statusMsg, color = Color(0xFF93C5FD), fontSize = 12.sp)
                }

                Spacer(Modifier.height(10.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Calls", "Contacts", "Check-ins").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = tab == idx,
                            onClick = { tab = idx },
                            label = { Text(label) }
                        )
                    }
                }

                if (tab != 2) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Search name, topic, number...", fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                Spacer(Modifier.height(10.dp))

                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                when (tab) {
                    0 -> {
                        val q = search.trim().lowercase()
                        val filtered = if (q.isEmpty()) calls else calls.filter {
                            it.callerName.lowercase().contains(q) || it.summary.lowercase().contains(q)
                        }
                        if (filtered.isEmpty() && !loading) {
                            Text("No call summaries yet. Enable Auto Call Recording in your dialer and tap 'Scan Calls'.", color = Color(0xFF94A3B8), fontSize = 13.sp)
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(filtered, key = { it.id }) { c ->
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF171B24)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(Modifier.padding(12.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(c.callerName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                                Text(c.dateIst, color = Color(0xFF94A3B8), fontSize = 11.sp)
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(c.summary, color = Color(0xFFE2E8F0), fontSize = 13.sp)
                                            if (c.actionItems.isNotEmpty()) {
                                                Spacer(Modifier.height(6.dp))
                                                c.actionItems.forEach { act ->
                                                    Text("• $act", color = Color(0xFFFBBF24), fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        val q = search.trim().lowercase()
                        val filtered = if (q.isEmpty()) contacts else contacts.filter {
                            it.name.lowercase().contains(q) || it.phone.contains(q)
                        }
                        if (filtered.isEmpty() && !loading) {
                            Text("No contacts synced yet. Tap 'Sync Contacts' above.", color = Color(0xFF94A3B8), fontSize = 13.sp)
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(filtered, key = { it.id }) { ct ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .background(Color(0xFF171B24), RoundedCornerShape(10.dp))
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(ct.name, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                            Text(ct.phone, color = Color(0xFF94A3B8), fontSize = 12.sp)
                                        }
                                        if (ct.relation.isNotEmpty()) {
                                            Text(ct.relation, color = Color(0xFF60A5FA), fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF171B24)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Proactive Eva Check-ins", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                    Text("Follow-ups on call action items & daily routine nudges (Quiet hours: 11 PM – 7 AM)", color = Color(0xFF94A3B8), fontSize = 12.sp)
                                }
                                Switch(
                                    checked = proactiveEnabled,
                                    onCheckedChange = { checked ->
                                        proactiveEnabled = checked
                                        scope.launch(Dispatchers.IO) {
                                            runCatching {
                                                val payload = """{"enabled":"${if (checked) "1" else "0"}"}"""
                                                val req = Request.Builder()
                                                    .url("${baseUrl()}/api/calls/proactive")
                                                    .post(payload.toRequestBody("application/json".toMediaType()))
                                                    .build()
                                                client.newCall(req).execute().close()
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
