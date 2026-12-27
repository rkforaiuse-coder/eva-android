package com.rushikesh.eva.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.data.SettingsStore
import com.rushikesh.eva.phone.LocationMapsHelper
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

private data class DailyBriefItem(val id: Int, val kind: String, val title: String, val body: String, val createdAt: Double)
private data class DailyNotifItem(val id: Int, val appName: String, val title: String, val body: String, val category: String, val priority: String, val createdAt: Double)
private data class DailyPlaceItem(val id: String, val name: String, val lat: Double, val lng: Double, val radiusM: Int)
private data class DailyGeoRemItem(val id: String, val placeName: String, val triggerType: String, val message: String, val recurring: Boolean, val active: Boolean)

private val dailyHttp by lazy {
    com.rushikesh.eva.network.EgAuth.newClientBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()
}
private val dailyGson by lazy { Gson() }
private val dailyJsonMedia = "application/json; charset=utf-8".toMediaType()

private fun fmtDailyTime(sec: Double): String {
    if (sec <= 0.0) return ""
    return runCatching {
        SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date((sec * 1000.0).toLong()))
    }.getOrDefault("")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailyOsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf("briefings") } // briefings, digest, geofence
    var loading by remember { mutableStateOf(true) }
    var busyAction by remember { mutableStateOf(false) }

    var morningEnabled by remember { mutableStateOf(true) }
    var morningTime by remember { mutableStateOf("08:30") }
    var eveningEnabled by remember { mutableStateOf(true) }
    var eveningTime by remember { mutableStateOf("21:00") }
    var city by remember { mutableStateOf("Pune") }

    var briefings by remember { mutableStateOf<List<DailyBriefItem>>(emptyList()) }
    var notifs by remember { mutableStateOf<List<DailyNotifItem>>(emptyList()) }
    var places by remember { mutableStateOf<List<DailyPlaceItem>>(emptyList()) }
    var reminders by remember { mutableStateOf<List<DailyGeoRemItem>>(emptyList()) }

    var digestText by remember { mutableStateOf<String?>(null) }
    var urgentOnly by remember { mutableStateOf(false) }

    var placeNameInput by remember { mutableStateOf("") }
    var remPlaceInput by remember { mutableStateOf("") }
    var remTriggerInput by remember { mutableStateOf("arrive") }
    var remMsgInput by remember { mutableStateOf("") }
    var remRecurring by remember { mutableStateOf(false) }

    suspend fun baseUrl(): String =
        SettingsStore(context).settingsFlow.first().cleanWorkerUrl().trimEnd('/')

    suspend fun loadAll() {
        loading = true
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url("${baseUrl()}/api/daily/dashboard").get().build()
                dailyHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    dailyGson.fromJson(resp.body?.string().orEmpty(), JsonObject::class.java)
                }
            }
        }
        res.onSuccess { root ->
            root.getAsJsonObject("config")?.let { c ->
                morningEnabled = c.get("morning_enabled")?.asBoolean ?: true
                morningTime = c.get("morning_time")?.asString ?: "08:30"
                eveningEnabled = c.get("evening_enabled")?.asBoolean ?: true
                eveningTime = c.get("evening_time")?.asString ?: "21:00"
                city = c.get("city")?.asString ?: "Pune"
            }
            briefings = root.getAsJsonArray("briefings")?.mapNotNull { el ->
                val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                DailyBriefItem(
                    id = o.get("id")?.asInt ?: 0,
                    kind = o.get("kind")?.asString.orEmpty(),
                    title = o.get("title")?.asString.orEmpty(),
                    body = o.get("body")?.asString.orEmpty(),
                    createdAt = o.get("created_at")?.asDouble ?: 0.0
                )
            } ?: emptyList()
            notifs = root.getAsJsonArray("notifications")?.mapNotNull { el ->
                val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                DailyNotifItem(
                    id = o.get("id")?.asInt ?: 0,
                    appName = o.get("app_name")?.asString.orEmpty(),
                    title = o.get("title")?.asString.orEmpty(),
                    body = o.get("body")?.asString.orEmpty(),
                    category = o.get("category")?.asString.orEmpty(),
                    priority = o.get("priority")?.asString.orEmpty(),
                    createdAt = o.get("created_at")?.asDouble ?: 0.0
                )
            } ?: emptyList()
            places = root.getAsJsonArray("places")?.mapNotNull { el ->
                val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                DailyPlaceItem(
                    id = o.get("id")?.asString.orEmpty(),
                    name = o.get("name")?.asString.orEmpty(),
                    lat = o.get("lat")?.asDouble ?: 0.0,
                    lng = o.get("lng")?.asDouble ?: 0.0,
                    radiusM = o.get("radius_m")?.asInt ?: 200
                )
            } ?: emptyList()
            reminders = root.getAsJsonArray("reminders")?.mapNotNull { el ->
                val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                DailyGeoRemItem(
                    id = o.get("id")?.asString.orEmpty(),
                    placeName = o.get("place_name")?.asString.orEmpty(),
                    triggerType = o.get("trigger_type")?.asString.orEmpty(),
                    message = o.get("message")?.asString.orEmpty(),
                    recurring = (o.get("recurring")?.asInt ?: 0) != 0,
                    active = (o.get("active")?.asInt ?: 1) != 0
                )
            } ?: emptyList()
            if (remPlaceInput.isBlank() && places.isNotEmpty()) remPlaceInput = places.first().name
        }
        loading = false
    }

    fun postDaily(path: String, body: JsonObject, toastMsg: String, onResp: (JsonObject?) -> Unit = {}) {
        scope.launch {
            busyAction = true
            val out = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url("${baseUrl()}$path")
                        .post(body.toString().toRequestBody(dailyJsonMedia))
                        .build()
                    dailyHttp.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) null
                        else runCatching { dailyGson.fromJson(raw, JsonObject::class.java) }.getOrNull()
                    }
                }.getOrNull()
            }
            busyAction = false
            if (out != null) {
                if (toastMsg.isNotBlank()) Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
                onResp(out)
                loadAll()
            } else {
                Toast.makeText(context, "Request failed — check server", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun deleteDaily(path: String, toastMsg: String) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url("${baseUrl()}$path").delete().build()
                    dailyHttp.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
            }
            if (ok) {
                Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
                loadAll()
            }
        }
    }

    LaunchedEffect(Unit) { loadAll() }

    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = EvaColors.EvaPrimary,
        unfocusedBorderColor = EvaColors.BorderSubtle,
        focusedTextColor = EvaColors.TextPrimary,
        unfocusedTextColor = EvaColors.TextPrimary
    )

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
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.WbSunny, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily OS & Briefings", color = EvaColors.TextPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("Digest, schedule & location triggers", color = EvaColors.TextMuted, fontSize = 11.5.sp, maxLines = 1)
                    }
                    IconButton(onClick = { scope.launch { loadAll() } }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Refresh, "Refresh", tint = EvaColors.TextSecondary, modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Close", tint = EvaColors.TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }

                HorizontalDivider(color = EvaColors.BorderSubtle)

                // Full-width 3-segment tab bar
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EvaColors.EvaSurface,
                    border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("briefings" to "Briefings", "digest" to "Digest", "geofence" to "Locations").forEach { (k, lbl) ->
                            val sel = tab == k
                            Surface(
                                onClick = { tab = k },
                                shape = RoundedCornerShape(10.dp),
                                color = if (sel) EvaColors.EvaPrimary.copy(alpha = 0.2f) else Color.Transparent,
                                border = if (sel) BorderStroke(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.45f)) else null,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    lbl,
                                    color = if (sel) EvaColors.EvaPrimary else EvaColors.TextSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (loading && briefings.isEmpty() && notifs.isEmpty() && places.isEmpty()) {
                        CircularProgressIndicator(color = EvaColors.EvaPrimary, modifier = Modifier.align(Alignment.Center))
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 26.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (tab == "briefings") {
                                item(key = "brief_schedule") {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = EvaColors.EvaSurface,
                                        border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text("Daily Schedule (IST)", color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)

                                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                                Icon(Icons.Rounded.WbSunny, null, tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Morning Brief", color = EvaColors.TextPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                                DailyChip(morningTime, false) {
                                                    morningTime = when (morningTime) {
                                                        "07:30" -> "08:00"
                                                        "08:00" -> "08:30"
                                                        "08:30" -> "09:00"
                                                        "09:00" -> "09:30"
                                                        else -> "07:30"
                                                    }
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Switch(
                                                    checked = morningEnabled,
                                                    onCheckedChange = { morningEnabled = it },
                                                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF0A0F1A), checkedTrackColor = EvaColors.EvaPrimary)
                                                )
                                            }

                                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                                Icon(Icons.Rounded.Bedtime, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Evening Wrap-Up", color = EvaColors.TextPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                                DailyChip(eveningTime, false) {
                                                    eveningTime = when (eveningTime) {
                                                        "20:00" -> "20:30"
                                                        "20:30" -> "21:00"
                                                        "21:00" -> "21:30"
                                                        "21:30" -> "22:00"
                                                        else -> "20:00"
                                                    }
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Switch(
                                                    checked = eveningEnabled,
                                                    onCheckedChange = { eveningEnabled = it },
                                                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF0A0F1A), checkedTrackColor = EvaColors.EvaPrimary)
                                                )
                                            }

                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                OutlinedTextField(
                                                    value = city,
                                                    onValueChange = { city = it },
                                                    label = { Text("Weather City", color = EvaColors.TextMuted, maxLines = 1) },
                                                    singleLine = true,
                                                    colors = tfColors,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Surface(
                                                    onClick = {
                                                        val b = JsonObject().apply {
                                                            addProperty("morning_enabled", morningEnabled)
                                                            addProperty("morning_time", morningTime)
                                                            addProperty("evening_enabled", eveningEnabled)
                                                            addProperty("evening_time", eveningTime)
                                                            addProperty("city", city.trim().ifBlank { "Pune" })
                                                        }
                                                        postDaily("/api/daily/config", b, "Briefing schedule saved")
                                                    },
                                                    shape = RoundedCornerShape(50),
                                                    color = EvaColors.EvaPrimary
                                                ) {
                                                    Text("Save", color = Color(0xFF0A0F1A), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                                                }
                                            }

                                            HorizontalDivider(color = EvaColors.BorderSubtle)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                                Surface(
                                                    onClick = {
                                                        if (!busyAction) {
                                                            val b = JsonObject().apply { addProperty("kind", "morning") }
                                                            postDaily("/api/daily/briefing/run", b, "Morning briefing generated")
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = EvaColors.EvaCard,
                                                    border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text(
                                                        if (busyAction) "Working..." else "Run Morning Brief",
                                                        color = EvaColors.TextPrimary,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        textAlign = TextAlign.Center,
                                                        modifier = Modifier.padding(vertical = 10.dp)
                                                    )
                                                }
                                                Surface(
                                                    onClick = {
                                                        if (!busyAction) {
                                                            val b = JsonObject().apply { addProperty("kind", "evening") }
                                                            postDaily("/api/daily/briefing/run", b, "Evening wrap-up generated")
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = EvaColors.EvaCard,
                                                    border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text(
                                                        if (busyAction) "Working..." else "Run Evening Wrap",
                                                        color = EvaColors.TextPrimary,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        textAlign = TextAlign.Center,
                                                        modifier = Modifier.padding(vertical = 10.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (briefings.isEmpty()) {
                                    item(key = "no_briefs") {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = EvaColors.EvaSurface,
                                            border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                "No briefings generated yet. Tap Run Morning Brief above to test right now.",
                                                color = EvaColors.TextMuted,
                                                fontSize = 13.sp,
                                                modifier = Modifier.padding(16.dp)
                                            )
                                        }
                                    }
                                } else {
                                    items(briefings, key = { it.id }) { b ->
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = EvaColors.EvaSurface,
                                            border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text(b.title, color = EvaColors.EvaPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                                                    Text(fmtDailyTime(b.createdAt), color = EvaColors.TextMuted, fontSize = 11.sp)
                                                }
                                                Text(b.body, color = EvaColors.TextPrimary, fontSize = 13.sp, lineHeight = 19.sp)
                                            }
                                        }
                                    }
                                }
                            }

                            if (tab == "digest") {
                                item(key = "digest_controls") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            DailyChip("All (${notifs.size})", !urgentOnly) { urgentOnly = false }
                                            DailyChip("Urgent", urgentOnly) { urgentOnly = true }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Surface(
                                                onClick = {
                                                    if (!busyAction) {
                                                        val b = JsonObject().apply { addProperty("hours", 12) }
                                                        postDaily("/api/daily/digest", b, "") { resp ->
                                                            digestText = resp?.get("summary")?.takeIf { !it.isJsonNull }?.asString
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(50),
                                                color = EvaColors.EvaPrimary.copy(alpha = 0.18f),
                                                border = BorderStroke(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.5f))
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(Icons.Rounded.AutoAwesome, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(14.dp))
                                                    Text(if (busyAction) "..." else "AI Digest", color = EvaColors.EvaPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                            if (notifs.isNotEmpty()) {
                                                DailyChip("Clear", false) {
                                                    postDaily("/api/daily/notifs/clear", JsonObject(), "Inbox cleared") { digestText = null }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (!digestText.isNullOrBlank()) {
                                    item(key = "ai_digest_card") {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = EvaColors.EvaPrimary.copy(alpha = 0.1f),
                                            border = BorderStroke(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.45f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text("Smart AI Digest", color = EvaColors.EvaPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                                Text(digestText.orEmpty(), color = EvaColors.TextPrimary, fontSize = 13.sp, lineHeight = 19.sp)
                                            }
                                        }
                                    }
                                }

                                val shown = notifs.filter { !urgentOnly || it.priority == "urgent" }
                                if (shown.isEmpty()) {
                                    item(key = "no_notifs") {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = EvaColors.EvaSurface,
                                            border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                "No notifications captured yet. Ensure Notification Access is enabled under Phone Control & Safety.",
                                                color = EvaColors.TextMuted,
                                                fontSize = 13.sp,
                                                modifier = Modifier.padding(16.dp)
                                            )
                                        }
                                    }
                                } else {
                                    items(shown, key = { it.id }) { n ->
                                        val isUrg = n.priority == "urgent"
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = EvaColors.EvaSurface,
                                            border = BorderStroke(1.dp, if (isUrg) Color(0xFFF59E0B).copy(alpha = 0.55f) else EvaColors.BorderSubtle),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Icon(Icons.Rounded.Notifications, null, tint = if (isUrg) Color(0xFFF59E0B) else EvaColors.EvaPrimary, modifier = Modifier.size(14.dp))
                                                        Text("${n.appName} • ${n.category}", color = if (isUrg) Color(0xFFF59E0B) else EvaColors.EvaPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                                    }
                                                    Text(fmtDailyTime(n.createdAt), color = EvaColors.TextMuted, fontSize = 10.5.sp)
                                                }
                                                if (n.title.isNotBlank()) {
                                                    Text(n.title, color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                if (n.body.isNotBlank()) {
                                                    Text(n.body, color = EvaColors.TextSecondary, fontSize = 12.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (tab == "geofence") {
                                // Save Current Location card
                                item(key = "save_place_card") {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = EvaColors.EvaSurface,
                                        border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Saved Places (200m radius)", color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                listOf("Home", "Office", "Gym").forEach { preset ->
                                                    DailyChip(preset, placeNameInput.equals(preset, true)) { placeNameInput = preset }
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                OutlinedTextField(
                                                    value = placeNameInput,
                                                    onValueChange = { placeNameInput = it },
                                                    label = { Text("Place Name", color = EvaColors.TextMuted, maxLines = 1) },
                                                    singleLine = true,
                                                    colors = tfColors,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Surface(
                                                    onClick = {
                                                        val nm = placeNameInput.trim()
                                                        if (nm.isBlank()) {
                                                            Toast.makeText(context, "Enter place name (e.g. Home)", Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            scope.launch {
                                                                val coords = withContext(Dispatchers.IO) { LocationMapsHelper.getFreshCoords(context) }
                                                                if (coords == null) {
                                                                    Toast.makeText(context, "GPS unavailable — enable Location permission", Toast.LENGTH_SHORT).show()
                                                                } else {
                                                                    val b = JsonObject().apply {
                                                                        addProperty("name", nm)
                                                                        addProperty("lat", coords.first)
                                                                        addProperty("lng", coords.second)
                                                                        addProperty("radius_m", 200)
                                                                    }
                                                                    postDaily("/api/daily/places", b, "Saved '$nm' at current GPS") {
                                                                        placeNameInput = ""
                                                                        remPlaceInput = nm
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = EvaColors.EvaPrimary
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.MyLocation, null, tint = Color(0xFF0A0F1A), modifier = Modifier.size(16.dp))
                                                        Text("Save GPS", color = Color(0xFF0A0F1A), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                                    }
                                                }
                                            }

                                            if (places.isNotEmpty()) {
                                                HorizontalDivider(color = EvaColors.BorderSubtle)
                                                places.forEach { p ->
                                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                                        Icon(Icons.Rounded.LocationOn, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(17.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(p.name, color = EvaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                                            Text("${String.format(Locale.US, "%.4f, %.4f", p.lat, p.lng)} • ${p.radiusM}m", color = EvaColors.TextMuted, fontSize = 11.sp)
                                                        }
                                                        IconButton(onClick = { deleteDaily("/api/daily/places/${p.id}", "Place removed") }, modifier = Modifier.size(30.dp)) {
                                                            Icon(Icons.Rounded.Delete, "Delete", tint = EvaColors.TextMuted, modifier = Modifier.size(17.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Add Geofence Reminder Card
                                item(key = "add_geo_rem_card") {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = EvaColors.EvaSurface,
                                        border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Add Location Reminder", color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                                            if (places.isNotEmpty()) {
                                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    places.forEach { p ->
                                                        DailyChip(p.name, remPlaceInput.equals(p.name, true)) { remPlaceInput = p.name }
                                                    }
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                DailyChip("On Arrive", remTriggerInput == "arrive") { remTriggerInput = "arrive" }
                                                DailyChip("On Leave", remTriggerInput == "leave") { remTriggerInput = "leave" }
                                                DailyChip(if (remRecurring) "Recurring" else "One-Time", remRecurring) { remRecurring = !remRecurring }
                                            }
                                            OutlinedTextField(
                                                value = remMsgInput,
                                                onValueChange = { remMsgInput = it },
                                                label = { Text("Reminder message", color = EvaColors.TextMuted, maxLines = 1) },
                                                singleLine = true,
                                                colors = tfColors,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                                Surface(
                                                    onClick = {
                                                        val pn = remPlaceInput.trim().ifBlank { places.firstOrNull()?.name.orEmpty() }
                                                        val msg = remMsgInput.trim()
                                                        if (pn.isBlank() || msg.isBlank()) {
                                                            Toast.makeText(context, "Save/select a place and enter reminder text", Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            val b = JsonObject().apply {
                                                                addProperty("place_name", pn)
                                                                addProperty("trigger_type", remTriggerInput)
                                                                addProperty("message", msg)
                                                                addProperty("recurring", remRecurring)
                                                            }
                                                            postDaily("/api/daily/reminders", b, "Location reminder added") { remMsgInput = "" }
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(50),
                                                    color = EvaColors.EvaPrimary
                                                ) {
                                                    Text("Add Reminder", color = Color(0xFF0A0F1A), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                                }
                                            }
                                        }
                                    }
                                }

                                if (reminders.isNotEmpty()) {
                                    items(reminders, key = { it.id }) { r ->
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = EvaColors.EvaSurface,
                                            border = BorderStroke(1.dp, if (r.active) EvaColors.EvaPrimary.copy(alpha = 0.4f) else EvaColors.BorderSubtle),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        "${if (r.triggerType == "leave") "Leave" else "Arrive"} ${r.placeName}" +
                                                            (if (r.recurring) " • Recurring" else "") +
                                                            (if (!r.active) " • Done" else ""),
                                                        color = if (r.active) EvaColors.EvaPrimary else EvaColors.TextMuted,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(r.message, color = EvaColors.TextPrimary, fontSize = 13.5.sp)
                                                }
                                                IconButton(onClick = { deleteDaily("/api/daily/reminders/${r.id}", "Reminder deleted") }, modifier = Modifier.size(30.dp)) {
                                                    Icon(Icons.Rounded.Delete, "Delete", tint = EvaColors.TextMuted, modifier = Modifier.size(17.dp))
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
private fun DailyChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
        )
    }
}
