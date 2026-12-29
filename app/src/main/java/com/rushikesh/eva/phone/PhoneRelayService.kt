package com.rushikesh.eva.phone

import android.app.Notification
import android.os.PowerManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.data.ChatDbHelper
import com.rushikesh.eva.data.SettingsStore
import com.rushikesh.eva.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit

data class PhoneRelayState(
    val running: Boolean = false,
    val connected: Boolean = false,
    val activeTaskLabel: String? = null,
    val lastResult: String = ""
)

class PhoneRelayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null
    private var pillAutoHideJob: Job? = null
    private var netCallback: android.net.ConnectivityManager.NetworkCallback? = null
    private val gson = Gson()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val pollClient = com.rushikesh.eva.network.EgAuth.newClientBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                EvaKillSwitchOverlay.hide(this)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_EMERGENCY_STOP -> {
                handleEmergencyStop()
                return START_STICKY
            }
            ACTION_STOP_BG_TASK -> {
                val tid = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
                if (tid.isNotBlank()) {
                    scope.launch {
                        runCatching {
                            val base = SettingsStore(applicationContext).settingsFlow.first().cleanWorkerUrl().trimEnd('/')
                            val req = Request.Builder()
                                .url("$base/api/tasks/$tid/stop")
                                .post("{}".toRequestBody(jsonMedia))
                                .build()
                            pollClient.newCall(req).execute().close()
                        }
                        launch(Dispatchers.Main) {
                            Toast.makeText(applicationContext, "Background task $tid stopped", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                return START_STICKY
            }
        }
        startForegroundSafe("Phone Bridge active")
        _state.update { it.copy(running = true) }
        if (netCallback == null) {
            runCatching {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                val cb = object : android.net.ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: android.net.Network) {
                        pollClient.connectionPool.evictAll()
                        com.rushikesh.eva.network.EvaApiClient.evictConnections()
                        if (_state.value.running && !_state.value.connected) {
                            runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            netCallback?.let { cm.unregisterNetworkCallback(it) }
        }
        netCallback = null
        pillAutoHideJob?.cancel()
        pollJob?.cancel()
                            pollJob = scope.launch { runPollLoop() }
                        }
                    }
                }
                cm.registerDefaultNetworkCallback(cb)
                netCallback = cb
            }
        }
        if (pollJob == null || pollJob?.isActive != true) {
            pollJob = scope.launch { runPollLoop() }
        }
        return START_STICKY
    }

    private fun startForegroundSafe(subtitle: String) {
        ensureChannel()
        val notif = buildNotification(subtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasLoc = LocationMapsHelper.hasLocationPermission(this)
            val fgsType = if (hasLoc && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            try {
                startForeground(NOTIF_ID, notif, fgsType)
            } catch (_: SecurityException) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            }
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "${com.rushikesh.eva.config.AppBrandName} Phone Control", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(subtitle: String): Notification {
        val openPi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopTaskPi = PendingIntent.getService(
            this, 1, Intent(this, PhoneRelayService::class.java).setAction(ACTION_EMERGENCY_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
                .setColor(0xFF38BDF8.toInt())
                .setLargeIcon(com.rushikesh.eva.phone.NotificationBranding.logoBitmap(applicationContext))
            .setContentTitle("${com.rushikesh.eva.config.AppBrandName} Phone Control")
            .setContentText(subtitle)
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_media_pause, "STOP E.G.", stopTaskPi)
            .build()
    }

    private fun updateNotification(subtitle: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(subtitle))
    }

    private fun handleEmergencyStop() {
        stoppedLocally = true
        pillAutoHideJob?.cancel()
        EvaKillSwitchOverlay.hide(this)
        _state.update { it.copy(activeTaskLabel = null, lastResult = "Stopped by user") }
        updateNotification("Stopped — Ready")
        scope.launch {
            runCatching {
                val base = SettingsStore(applicationContext).settingsFlow.first().cleanWorkerUrl()
                val req = Request.Builder()
                    .url("${base.trimEnd('/')}/api/phone/stop")
                    .post("{}".toRequestBody(jsonMedia))
                    .build()
                pollClient.newCall(req).execute().close()
            }
            launch(Dispatchers.Main) {
                Toast.makeText(applicationContext, "${com.rushikesh.eva.config.AppBrandName} Phone Control Stopped", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private suspend fun runPollLoop() {
        val settingsStore = SettingsStore(applicationContext)
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val persona = "all"
        val keyLast = "last_task_update_id_$persona"
        val keyDaily = "last_daily_alert_id_$persona"
        var lastGeoSentMs = 0L
        while (scope.isActive) {
            try {
                val base = settingsStore.settingsFlow.first().cleanWorkerUrl().trimEnd('/')
                val acc = if (EvaAccessibilityService.isRunning.value) "1" else "0"
                val notif = if (EvaNotificationListener.isEnabled(applicationContext)) "1" else "0"
                val ovl = if (EvaKillSwitchOverlay.canDraw(applicationContext)) "1" else "0"
                val screenOn = pm?.isInteractive ?: true
                val pollTimeout = if (screenOn) 20 else 45
                val lastTaskId = prefs.getInt(keyLast, -1)
                val lastDailyId = prefs.getInt(keyDaily, -1)
                var geoQs = ""
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastGeoSentMs >= 45_000L) {
                    val coords = LocationMapsHelper.getPassiveCoords(applicationContext)
                    if (coords != null) {
                        geoQs = "&lat=${coords.first}&lng=${coords.second}"
                        lastGeoSentMs = nowMs
                    }
                }
                val keyJob = "last_chat_job_id_$persona"
                val lastJobId = prefs.getInt(keyJob, -1)
                val url = "$base/api/phone/poll?timeout=$pollTimeout&acc=$acc&notif=$notif&ovl=$ovl&v=4.5.4&persona=$persona&after_task_id=$lastTaskId&after_daily_id=$lastDailyId&after_job_id=$lastJobId$geoQs"
                val req = Request.Builder().url(url).get().build()
                pollClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        _state.update { it.copy(connected = false) }
                        delay(4000)
                        return@use
                    }
                    _state.update { it.copy(connected = true) }
                    if (FinanceOfflineQueue.pendingCount(applicationContext) > 0) {
                        scope.launch { FinanceOfflineQueue.flushNow(applicationContext) }
                    }
                    val raw = resp.body?.string().orEmpty()
                    val root = runCatching { gson.fromJson(raw, JsonObject::class.java) }.getOrNull()
                    val tuObj = root?.get("task_updates")?.takeIf { it.isJsonObject }?.asJsonObject
                    if (tuObj != null) {
                        val latestId = tuObj.get("latest_id")?.asInt ?: lastTaskId
                        if (lastTaskId < 0) {
                            prefs.edit().putInt(keyLast, latestId.coerceAtLeast(0)).apply()
                        } else {
                            val arr = tuObj.getAsJsonArray("updates")
                            var maxSeen = lastTaskId
                            if (arr != null) {
                                for (el in arr) {
                                    val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                                    val uid = obj.get("id")?.asInt ?: continue
                                    val tid = obj.get("task_id")?.asString.orEmpty()
                                    val title = obj.get("title")?.asString.orEmpty().ifBlank { "Task" }
                                    val updPersona = obj.get("persona")?.takeIf { !it.isJsonNull }?.asString?.ifBlank { "eva" } ?: "eva"
                                    val summary = obj.get("summary")?.asString.orEmpty()
                                    val kind = obj.get("kind")?.asString.orEmpty().ifBlank { "progress" }
                                    if (uid > maxSeen) maxSeen = uid
                                    if (summary.isNotBlank()) {
                                        val tag = if (updPersona == "guru") "Guru" else "Eva"
                                        showTaskUpdateNotification(uid, tid, "$tag: $title", summary, kind)
                                        saveTaskUpdateToChatDb(updPersona, title, summary, kind)
                                    }
                                }
                            }
                            if (maxSeen > lastTaskId) {
                                prefs.edit().putInt(keyLast, maxSeen).apply()
                            }
                        }
                    }
                    val daObj = root?.get("daily_alerts")?.takeIf { it.isJsonObject }?.asJsonObject
                    if (daObj != null) {
                        val latestDaily = daObj.get("latest_id")?.asInt ?: lastDailyId
                        if (lastDailyId < 0) {
                            prefs.edit().putInt(keyDaily, latestDaily.coerceAtLeast(0)).apply()
                        } else {
                            val arr = daObj.getAsJsonArray("alerts")
                            var maxDaily = lastDailyId
                            if (arr != null) {
                                for (el in arr) {
                                    val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                                    val aid = obj.get("id")?.asInt ?: continue
                                    val kind = obj.get("kind")?.asString.orEmpty()
                                    val title = obj.get("title")?.asString.orEmpty().ifBlank { "Daily OS" }
                                    val body = obj.get("body")?.asString.orEmpty()
                                    if (aid > maxDaily) maxDaily = aid
                                    if (body.isNotBlank()) {
                                        showDailyAlertNotification(aid, kind, title, body)
                                        if (kind.startsWith("briefing_")) {
                                            saveDailyBriefingToChatDb(com.rushikesh.eva.config.DefaultPersona.id, title, body)
                                        }
                                    }
                                }
                            }
                            if (maxDaily > lastDailyId) {
                                prefs.edit().putInt(keyDaily, maxDaily).apply()
                            }
                        }
                    }
                    val jObj = root?.get("chat_job_updates")?.takeIf { it.isJsonObject }?.asJsonObject
                    if (jObj != null) {
                        val latestJob = jObj.get("latest_id")?.asInt ?: lastJobId
                        if (lastJobId < 0) {
                            prefs.edit().putInt(keyJob, latestJob.coerceAtLeast(0)).apply()
                        } else {
                            val arr = jObj.getAsJsonArray("alerts")
                            var maxJob = lastJobId
                            if (arr != null) {
                                for (el in arr) {
                                    val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                                    val aid = obj.get("id")?.asInt ?: continue
                                    val jobId = obj.get("job_id")?.asString.orEmpty()
                                    val jPersona = obj.get("persona")?.asString.orEmpty().ifBlank { persona }
                                    val jSid = obj.get("session_id")?.asString.orEmpty()
                                    val jStatus = obj.get("status")?.asString.orEmpty()
                                    val jTitle = obj.get("title")?.asString.orEmpty().ifBlank { "Task Update" }
                                    val jBody = obj.get("body")?.asString.orEmpty()
                                    val jReply = obj.get("reply")?.asString.orEmpty()
                                    val jImg = obj.get("image_url")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }
                                    val jErr = obj.get("error")?.asString.orEmpty()
                                    if (aid > maxJob) maxJob = aid

                                    if (jobId.isNotBlank()) {
                                        runCatching {
                                            val chatDb = com.rushikesh.eva.data.ChatDbHelper(applicationContext)
                                            val targetSid = jSid.ifBlank {
                                                chatDb.getOrCreateLatestSession(com.rushikesh.eva.config.Persona.fromId(jPersona)).id
                                            }
                                            val msgText = when (jStatus) {
                                                "error" -> jErr.ifBlank { jBody.ifBlank { "Task failed" } }
                                                else -> jReply.ifBlank { jBody.ifBlank { "Completed" } }
                                            }
                                            val resolvedImg = jImg?.let {
                                                when {
                                                    it.startsWith("http") -> it
                                                    it.startsWith("/") -> "${base.trimEnd('/')}$it"
                                                    else -> "${base.trimEnd('/')}/$it"
                                                }
                                            }
                                            chatDb.insertMessage(
                                                com.rushikesh.eva.data.ChatMessage(
                                                    id = "job_$jobId",
                                                    persona = jPersona,
                                                    role = "assistant",
                                                    text = msgText,
                                                    imageUrl = resolvedImg,
                                                    isError = (jStatus == "error"),
                                                    sessionId = targetSid
                                                )
                                            )
                                            com.rushikesh.eva.network.ChatJobEventBus.emitJobUpdate(jobId, targetSid)
                                        }
                                    }
                                    if (jBody.isNotBlank()) {
                                        showDailyAlertNotification(19000 + aid, "chat_job", jTitle, jBody)
                                    }
                                }
                            }
                            if (maxJob > lastJobId) {
                                prefs.edit().putInt(keyJob, maxJob).apply()
                            }
                        }
                    }
                    val cmd = root?.get("command")?.takeIf { it.isJsonObject }?.asJsonObject
                    if (cmd != null) {
                        stoppedLocally = false
                        val cmdId = cmd.get("id")?.asString.orEmpty()
                        val action = cmd.get("action")?.asString.orEmpty()
                        val args = cmd.get("args")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()

                        val pillLabel = "${com.rushikesh.eva.config.AppBrandName}: $action"
                        _state.update { it.copy(activeTaskLabel = pillLabel) }
                        updateNotification("Running: $action (Tap STOP to halt)")
                        if (action != "return_to_eg") {
                            EvaKillSwitchOverlay.show(applicationContext, pillLabel) {
                                handleEmergencyStop()
                            }
                        }

                        pillAutoHideJob?.cancel()
                        val exec = if (stoppedLocally) {
                            PhoneExecResult(false, "Stopped by user")
                        } else {
                            PhoneToolExecutor.execute(applicationContext, action, args)
                        }


                        val agentMode = args.get("agent_mode")?.takeIf { !it.isJsonNull }?.let { el ->
                            if (el.isJsonPrimitive && el.asJsonPrimitive.isBoolean) el.asBoolean
                            else el.asString.equals("true", ignoreCase = true) || el.asString == "1"
                        } ?: false
                        val wantShot = action == "screen_vision" || action == "screenshot" || action == "look_screen" || (!agentMode && action == "screen_read")
                        var capturedB64: String? = null
                        var capturedPkg: String? = null
                        val finalExec = if (!stoppedLocally && exec.ok && wantShot) {
                            val shotRes = EvaAccessibilityService.instance?.captureSafeScreenshotBase64(maxDim = 540, quality = 52)
                            if (shotRes != null && shotRes.isSuccess) {
                                val (fgPkg, b64) = shotRes.getOrThrow()
                                capturedB64 = b64
                                capturedPkg = fgPkg
                                if (!agentMode) {
                                    val cs = com.rushikesh.eva.voice.LiveKitVoiceManager.state.value
                                    if (cs.status == com.rushikesh.eva.voice.CallStatus.CONNECTED) {
                                        scope.launch {
                                            runCatching {
                                                com.rushikesh.eva.network.EvaApiClient.sendVisionFrame(
                                                    baseUrl = base,
                                                    persona = cs.persona,
                                                    imageB64 = b64,
                                                    mime = "image/jpeg",
                                                    mode = "screen",
                                                    trigger = false,
                                                    pkg = fgPkg
                                                )
                                            }
                                        }
                                    }
                                }
                                PhoneExecResult(true, exec.message + "\n[Vision: Screenshot attached ($fgPkg)]")
                            } else {
                                val why = shotRes?.exceptionOrNull()?.message ?: "Screenshot unavailable"
                                PhoneExecResult(true, exec.message + "\n[Vision: text tree only — $why]")
                            }
                        } else {
                            exec
                        }

                        val resBody = JsonObject().apply {
                            addProperty("ok", finalExec.ok)
                            if (finalExec.ok) addProperty("result", finalExec.message)
                            else addProperty("error", finalExec.message)
                            if (stoppedLocally) addProperty("stopped", true)
                            if (!capturedB64.isNullOrBlank()) {
                                addProperty("image_b64", capturedB64)
                                addProperty("image_pkg", capturedPkg.orEmpty())
                            }
                        }
                        val postReq = Request.Builder()
                            .url("$base/api/phone/result/$cmdId")
                            .post(resBody.toString().toRequestBody(jsonMedia))
                            .build()
                        runCatching { pollClient.newCall(postReq).execute().close() }

                        _state.update { it.copy(lastResult = "$action: ${finalExec.message.take(80)}") }
                        if (!action.startsWith("screen_") || stoppedLocally) {
                            pillAutoHideJob?.cancel()
                            _state.update { it.copy(activeTaskLabel = null) }
                            EvaKillSwitchOverlay.hide(applicationContext)
                            updateNotification("Phone Bridge active")
                        } else {
                            pillAutoHideJob = scope.launch {
                                delay(2200)
                                _state.update { it.copy(activeTaskLabel = null) }
                                EvaKillSwitchOverlay.hide(applicationContext)
                                updateNotification("Phone Bridge active")
                            }
                        }
                    } else if (_state.value.activeTaskLabel != null) {
                        _state.update { it.copy(activeTaskLabel = null) }
                        EvaKillSwitchOverlay.hide(applicationContext)
                        updateNotification("Phone Bridge active")
                    }
                }
            } catch (_: Exception) {
                _state.update { it.copy(connected = false) }
                runCatching { pollClient.connectionPool.evictAll() }
                delay(3000)
            }
        }
    }

    private fun ensureTaskChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(TASK_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    TASK_CHANNEL_ID,
                    "${com.rushikesh.eva.config.AppBrandName} Background Tasks",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
    }

    private fun showTaskUpdateNotification(updateId: Int, taskId: String, title: String, summary: String, kind: String) {
        ensureTaskChannel()
        val brand = com.rushikesh.eva.config.AppBrandName
        val openPi = PendingIntent.getActivity(
            this,
            6000 + (updateId % 400),
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val prefix = if (kind == "completed") "$brand Done:" else "$brand Update:"
        val builder = NotificationCompat.Builder(this, TASK_CHANNEL_ID)
            .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
                .setColor(0xFF38BDF8.toInt())
                .setLargeIcon(com.rushikesh.eva.phone.NotificationBranding.logoBitmap(applicationContext))
            .setContentTitle("$prefix $title")
            .setContentText(summary.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)

        if (kind != "completed" && taskId.isNotBlank()) {
            val stopIntent = Intent(this, PhoneRelayService::class.java).apply {
                action = ACTION_STOP_BG_TASK
                putExtra(EXTRA_TASK_ID, taskId)
            }
            val stopPi = PendingIntent.getService(
                this,
                7000 + (updateId % 400),
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_media_pause, "Stop Task", stopPi)
        }

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(4200 + (updateId % 500), builder.build())
    }

    private fun saveTaskUpdateToChatDb(persona: String, title: String, summary: String, kind: String) {
        runCatching {
            val helper = ChatDbHelper(applicationContext)
            val db = helper.writableDatabase
            val now = System.currentTimeMillis()
            val sid = "bg_tasks_$persona"
            val tag = if (kind == "completed") "[Completed]" else "[Update]"
            val body = "$tag $title\n\n$summary"

            val cur = db.rawQuery("SELECT id FROM sessions WHERE id = ?", arrayOf(sid))
            val exists = cur.use { it.moveToFirst() }
            if (!exists) {
                val scv = ContentValues().apply {
                    put("id", sid)
                    put("persona", persona)
                    put("title", "Background Tasks")
                    put("created_at_ms", now)
                    put("updated_at_ms", now)
                    put("is_pinned", 1)
                    put("draft_text", "")
                }
                db.insert("sessions", null, scv)
            } else {
                val scv = ContentValues().apply { put("updated_at_ms", now) }
                db.update("sessions", scv, "id = ?", arrayOf(sid))
            }

            val mcv = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("persona", persona)
                put("role", "assistant")
                put("text", body)
                put("image_url", null as String?)
                put("local_image_b64", null as String?)
                put("timestamp_ms", now)
                put("is_error", 0)
                put("source", "bg_task")
                put("session_id", sid)
            }
            db.insert("messages", null, mcv)
            helper.close()
        }
    }

    private fun showDailyAlertNotification(alertId: Int, kind: String, title: String, body: String) {
        ensureTaskChannel()
        val openPi = PendingIntent.getActivity(
            this,
            8000 + (alertId % 400),
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val icon = if (kind == "geo_reminder") android.R.drawable.ic_dialog_map else android.R.drawable.ic_dialog_info
        val notif = NotificationCompat.Builder(this, TASK_CHANNEL_ID)
            .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
                .setColor(0xFF38BDF8.toInt())
                .setLargeIcon(com.rushikesh.eva.phone.NotificationBranding.logoBitmap(applicationContext))
            .setContentTitle("${com.rushikesh.eva.config.AppBrandName} • $title")
            .setContentText(com.rushikesh.eva.phone.NotificationBranding.cleanText(body).take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(com.rushikesh.eva.phone.NotificationBranding.cleanText(body)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(6200 + (alertId % 400), notif)
    }

    private fun saveDailyBriefingToChatDb(persona: String, title: String, body: String) {
        runCatching {
            val helper = ChatDbHelper(applicationContext)
            val db = helper.writableDatabase
            val now = System.currentTimeMillis()
            val sid = "daily_briefings_$persona"
            val cur = db.rawQuery("SELECT id FROM sessions WHERE id = ?", arrayOf(sid))
            val exists = cur.use { it.moveToFirst() }
            if (!exists) {
                val scv = ContentValues().apply {
                    put("id", sid)
                    put("persona", persona)
                    put("title", "Daily Briefings")
                    put("created_at_ms", now)
                    put("updated_at_ms", now)
                    put("is_pinned", 1)
                    put("draft_text", "")
                }
                db.insert("sessions", null, scv)
            } else {
                val scv = ContentValues().apply { put("updated_at_ms", now) }
                db.update("sessions", scv, "id = ?", arrayOf(sid))
            }
            val mcv = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("persona", persona)
                put("role", "assistant")
                put("text", "[$title]\n\n$body")
                put("image_url", null as String?)
                put("local_image_b64", null as String?)
                put("timestamp_ms", now)
                put("is_error", 0)
                put("source", "daily_briefing")
                put("session_id", sid)
            }
            db.insert("messages", null, mcv)
            helper.close()
        }
    }

    override fun onDestroy() {
        pollJob?.cancel()
        scope.cancel()
        EvaKillSwitchOverlay.hide(this)
        _state.update { it.copy(running = false, connected = false, activeTaskLabel = null) }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "eva_phone_relay"
        private const val NOTIF_ID = 3101
        private const val PREFS = "eva_phone_prefs"
        private const val KEY_ENABLED = "bridge_enabled"
        const val ACTION_START = "com.rushikesh.eva.phone.START"
        const val ACTION_STOP_SERVICE = "com.rushikesh.eva.phone.STOP_SERVICE"
        const val ACTION_EMERGENCY_STOP = "com.rushikesh.eva.phone.EMERGENCY_STOP"
        private const val TASK_CHANNEL_ID = "eva_bg_tasks"
        const val ACTION_STOP_BG_TASK = "com.rushikesh.eva.phone.STOP_BG_TASK"
        const val EXTRA_TASK_ID = "task_id"

        @Volatile
        private var stoppedLocally = false

        private val _state = MutableStateFlow(PhoneRelayState())
        val state: StateFlow<PhoneRelayState> = _state.asStateFlow()

        fun isBridgeEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

        fun setBridgeEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
            if (enabled) start(context) else stop(context)
        }

        fun start(context: Context) {
            val i = Intent(context, PhoneRelayService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PhoneRelayService::class.java))
        }

        fun triggerEmergencyStop(context: Context) {
            if (_state.value.running) {
                val i = Intent(context, PhoneRelayService::class.java).setAction(ACTION_EMERGENCY_STOP)
                ContextCompat.startForegroundService(context, i)
            } else {
                EvaKillSwitchOverlay.hide(context)
            }
        }
    }
}
