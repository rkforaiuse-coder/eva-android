package com.rushikesh.eva.phone

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.rushikesh.eva.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object FinanceOfflineQueue {
    private const val PREFS = "eg_finance_offline_queue"
    private const val KEY_ITEMS = "pending_json"
    private const val MAX_ITEMS = 100

    private val lock = Any()
    private val flushing = AtomicBoolean(false)
    private val gson = Gson()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val client = com.rushikesh.eva.network.EgAuth.newClientBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private fun readArrayLocked(context: Context): JsonArray {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, "[]")
            .orEmpty()
        return runCatching { gson.fromJson(raw, JsonArray::class.java) }.getOrNull() ?: JsonArray()
    }

    private fun writeArrayLocked(context: Context, arr: JsonArray) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ITEMS, arr.toString())
            .apply()
    }

    fun pendingCount(context: Context): Int = synchronized(lock) {
        readArrayLocked(context).size()
    }

    fun enqueue(context: Context, payload: JsonObject) {
        synchronized(lock) {
            val arr = readArrayLocked(context)
            val pkg = payload.get("pkg")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val title = payload.get("title")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val body = payload.get("body")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val tsMs = payload.get("ts_ms")?.asLong ?: System.currentTimeMillis()

            // Deduplicate identical alert within 4 minutes
            for (el in arr) {
                val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val oPkg = o.get("pkg")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val oTitle = o.get("title")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val oBody = o.get("body")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val oTs = o.get("ts_ms")?.asLong ?: 0L
                if (oPkg == pkg && oTitle == title && oBody == body && kotlin.math.abs(oTs - tsMs) < 240_000L) {
                    return
                }
            }
            arr.add(payload)
            while (arr.size() > MAX_ITEMS) {
                arr.remove(0)
            }
            writeArrayLocked(context, arr)
        }
    }

    suspend fun flushNow(context: Context): Int = withContext(Dispatchers.IO) {
        if (!flushing.compareAndSet(false, true)) return@withContext 0
        try {
            val snapshot = synchronized(lock) {
                val arr = readArrayLocked(context)
                val list = mutableListOf<JsonObject>()
                for (el in arr) {
                    if (el.isJsonObject) list.add(el.asJsonObject)
                }
                list
            }
            if (snapshot.isEmpty()) return@withContext 0

            val appCtx = context.applicationContext
            com.rushikesh.eva.config.PersonaManager.init(appCtx)
            val base = SettingsStore(appCtx).settingsFlow.first().cleanWorkerUrl().trimEnd('/')
            var synced = 0
            val remaining = JsonArray()
            var networkDown = false

            for (payload in snapshot) {
                if (networkDown) {
                    remaining.add(payload)
                    continue
                }
                val delivered = runCatching {
                    val req = Request.Builder()
                        .url("$base/api/finance/ingest")
                        .post(payload.toString().toRequestBody(jsonMedia))
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use false
                        val raw = resp.body?.string().orEmpty()
                        val obj = runCatching { gson.fromJson(raw, JsonObject::class.java) }.getOrNull()
                        if (obj != null && (obj.get("created")?.asBoolean == true)) {
                            EvaNotificationListener.handleIngestCreated(appCtx, obj)
                        }
                        true
                    }
                }.getOrDefault(false)

                if (delivered) {
                    synced += 1
                } else {
                    networkDown = true
                    remaining.add(payload)
                }
            }

            if (synced > 0) {
                synchronized(lock) {
                    // Merge any brand-new items enqueued while we were flushing
                    val current = readArrayLocked(context)
                    val merged = JsonArray()
                    for (el in remaining) merged.add(el)
                    for (i in snapshot.size until current.size()) {
                        merged.add(current.get(i))
                    }
                    writeArrayLocked(context, merged)
                }
            }
            synced
        } finally {
            flushing.set(false)
        }
    }
}
