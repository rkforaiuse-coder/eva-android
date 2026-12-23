package com.rushikesh.eva.network

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.config.ServerConfig
import com.rushikesh.eva.data.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.time.Instant

object HonchoClient {
    private val gson = Gson()

    suspend fun fetchRecentMessages(honchoBaseUrl: String, persona: Persona): Result<List<ChatMessage>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "${honchoBaseUrl.trimEnd('/')}/v3/workspaces/${ServerConfig.HONCHO_WORKSPACE}" +
                    "/sessions/${persona.honchoSessionId}/context?summary=true&tokens=3000"
                val req = Request.Builder().url(url).get().build()
                EvaApiClient.httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Honcho HTTP ${resp.code}")
                    val raw = resp.body?.string().orEmpty()
                    val root = gson.fromJson(raw, JsonObject::class.java)
                    val arr = root.getAsJsonArray("messages") ?: return@use emptyList()
                    val out = mutableListOf<ChatMessage>()
                    arr.forEachIndexed { idx, el ->
                        val m = el.asJsonObject
                        val content = m.get("content")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        if (content.isBlank()) return@forEachIndexed
                        val peer = m.get("peer_id")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                        val role = if (peer == persona.userPeer || peer.startsWith("rushikesh")) "user" else "assistant"
                        val tsStr = m.get("created_at")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                        val tsMs = runCatching { Instant.parse(tsStr).toEpochMilli() }
                            .getOrElse { System.currentTimeMillis() - ((arr.size() - idx) * 1000L) }
                        val remoteId = m.get("id")?.takeIf { !it.isJsonNull }?.asString ?: "honcho_${persona.id}_${tsMs}_$idx"
                        out.add(
                            ChatMessage(
                                id = remoteId,
                                persona = persona.id,
                                role = role,
                                text = content,
                                timestampMs = tsMs,
                                source = "honcho"
                            )
                        )
                    }
                    out
                }
            }
        }
}
