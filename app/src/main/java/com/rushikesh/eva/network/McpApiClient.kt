package com.rushikesh.eva.network

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class McpToolInfo(
    val name: String,
    val risk: String,
    val description: String
)

data class McpServerInfo(
    val id: String,
    val name: String,
    val description: String,
    val transport: String,
    val url: String,
    val hasUrl: Boolean,
    val enabled: Boolean,
    val policy: String,
    val connected: Boolean,
    val error: String,
    val toolCount: Int,
    val tools: List<McpToolInfo> = emptyList()
)

data class PendingApproval(
    val id: String,
    val createdAt: Long,
    val source: String,
    val connectorId: String,
    val connectorName: String,
    val toolName: String,
    val argsJson: String,
    val reason: String,
    val status: String
)

data class ActionLogEntry(
    val id: String,
    val ts: Long,
    val source: String,
    val connectorId: String,
    val toolName: String,
    val risk: String,
    val argsJson: String,
    val status: String,
    val resultPreview: String
)

object McpApiClient {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()

    private fun JsonObject.str(key: String, def: String = ""): String =
        get(key)?.takeIf { !it.isJsonNull }?.asString ?: def

    private fun JsonObject.bool(key: String, def: Boolean = false): Boolean =
        get(key)?.takeIf { !it.isJsonNull }?.asBoolean ?: def

    private fun JsonObject.longVal(key: String, def: Long = 0L): Long =
        get(key)?.takeIf { !it.isJsonNull }?.asLong ?: def

    private fun JsonObject.intVal(key: String, def: Int = 0): Int =
        get(key)?.takeIf { !it.isJsonNull }?.asInt ?: def

    suspend fun fetchServers(baseUrl: String, refresh: Boolean = false): Result<List<McpServerInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val q = if (refresh) "?refresh=1" else ""
                val req = Request.Builder().url("${baseUrl.trimEnd('/')}/api/mcp/servers$q").get().build()
                EvaApiClient.httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val root = gson.fromJson(resp.body?.string().orEmpty(), JsonObject::class.java)
                    val arr = root.getAsJsonArray("servers") ?: return@use emptyList()
                    val out = mutableListOf<McpServerInfo>()
                    for (el in arr) {
                        val o = el.asJsonObject
                        val tools = mutableListOf<McpToolInfo>()
                        o.getAsJsonArray("tools")?.forEach { tEl ->
                            val to = tEl.asJsonObject
                            tools.add(McpToolInfo(to.str("name"), to.str("risk", "write"), to.str("description")))
                        }
                        out.add(
                            McpServerInfo(
                                id = o.str("id"),
                                name = o.str("name"),
                                description = o.str("description"),
                                transport = o.str("transport", "http"),
                                url = o.str("url"),
                                hasUrl = o.bool("has_url"),
                                enabled = o.bool("enabled"),
                                policy = o.str("policy", "auto"),
                                connected = o.bool("connected"),
                                error = o.str("error"),
                                toolCount = o.intVal("tool_count"),
                                tools = tools
                            )
                        )
                    }
                    out
                }
            }
        }

    suspend fun toggleServer(baseUrl: String, id: String, enabled: Boolean): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JsonObject().apply { addProperty("enabled", enabled) }
                val req = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/mcp/servers/$id/toggle")
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
                EvaApiClient.httpClient.newCall(req).execute().use { it.isSuccessful }
            }
        }

    suspend fun refreshServer(baseUrl: String, id: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/mcp/servers/$id/refresh")
                    .post("{}".toRequestBody(jsonMedia))
                    .build()
                EvaApiClient.httpClient.newCall(req).execute().use { it.isSuccessful }
            }
        }

    suspend fun upsertServer(
        baseUrl: String,
        id: String,
        name: String,
        url: String,
        authHeaderName: String = "",
        authHeaderValue: String = "",
        policy: String = "auto",
        enabled: Boolean = true
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JsonObject().apply {
                addProperty("id", id)
                addProperty("name", name)
                addProperty("url", url)
                addProperty("policy", policy)
                addProperty("enabled", enabled)
                if (authHeaderName.isNotBlank() && authHeaderValue.isNotBlank()) {
                    add("headers", JsonObject().apply {
                        addProperty(authHeaderName.trim(), authHeaderValue.trim())
                    })
                }
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/mcp/servers")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            EvaApiClient.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                true
            }
        }
    }

    suspend fun deleteServer(baseUrl: String, id: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/mcp/servers/$id")
                    .delete()
                    .build()
                EvaApiClient.httpClient.newCall(req).execute().use { it.isSuccessful }
            }
        }

    suspend fun fetchApprovals(baseUrl: String): Result<List<PendingApproval>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url("${baseUrl.trimEnd('/')}/api/approvals").get().build()
                EvaApiClient.httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val root = gson.fromJson(resp.body?.string().orEmpty(), JsonObject::class.java)
                    val arr = root.getAsJsonArray("approvals") ?: return@use emptyList()
                    val out = mutableListOf<PendingApproval>()
                    for (el in arr) {
                        val o = el.asJsonObject
                        val argsStr = o.get("args")?.takeIf { !it.isJsonNull }?.toString() ?: "{}"
                        out.add(
                            PendingApproval(
                                id = o.str("id"),
                                createdAt = o.longVal("created_at"),
                                source = o.str("source", "chat"),
                                connectorId = o.str("connector_id"),
                                connectorName = o.str("connector_name"),
                                toolName = o.str("tool_name"),
                                argsJson = argsStr,
                                reason = o.str("reason"),
                                status = o.str("status", "pending")
                            )
                        )
                    }
                    out
                }
            }
        }

    suspend fun decideApproval(baseUrl: String, id: String, decision: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JsonObject().apply { addProperty("decision", decision) }
                val req = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/approvals/$id/decide")
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
                EvaApiClient.httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    val obj = runCatching { gson.fromJson(raw, JsonObject::class.java) }.getOrNull()
                    if (!resp.isSuccessful || obj?.get("ok")?.asBoolean != true) {
                        error(obj?.str("error").orEmpty().ifBlank { "HTTP ${resp.code}" })
                    }
                    obj.str("result").ifBlank { obj.str("status", decision) }
                }
            }
        }

    suspend fun fetchActionLogs(baseUrl: String, limit: Int = 60): Result<List<ActionLogEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url("${baseUrl.trimEnd('/')}/api/action-logs?limit=$limit").get().build()
                EvaApiClient.httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val root = gson.fromJson(resp.body?.string().orEmpty(), JsonObject::class.java)
                    val arr = root.getAsJsonArray("logs") ?: return@use emptyList()
                    val out = mutableListOf<ActionLogEntry>()
                    for (el in arr) {
                        val o = el.asJsonObject
                        val argsStr = o.get("args")?.takeIf { !it.isJsonNull }?.toString() ?: "{}"
                        out.add(
                            ActionLogEntry(
                                id = o.str("id"),
                                ts = o.longVal("ts"),
                                source = o.str("source"),
                                connectorId = o.str("connector_id"),
                                toolName = o.str("tool_name"),
                                risk = o.str("risk", "read"),
                                argsJson = argsStr,
                                status = o.str("status"),
                                resultPreview = o.str("result_preview")
                            )
                        )
                    }
                    out
                }
            }
        }
}
