package com.rushikesh.eva.network

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.data.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class ChatResponse(
    val ok: Boolean,
    val reply: String = "",
    val imageUrl: String? = null,
    val caption: String? = null,
    val error: String? = null
)

data class LiveKitTokenResponse(
    val token: String,
    val url: String,
    val room: String,
    val persona: String,
    val voice: String
)

object EvaApiClient {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()

    val httpClient: OkHttpClient = com.rushikesh.eva.network.EgAuth.newClientBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val fastClient: OkHttpClient = com.rushikesh.eva.network.EgAuth.newClientBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    suspend fun checkHealth(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${baseUrl.trimEnd('/')}/health").get().build()
            fastClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun sendChat(
        baseUrl: String,
        persona: Persona,
        message: String,
        history: List<ChatMessage>,
        imageB64: String? = null,
        mime: String = "image/jpeg",
        mode: String = "chat"
    ): ChatResponse = withContext(Dispatchers.IO) {
        try {
            val histArr = JsonArray()
            history.filter { !it.isError && it.text.isNotBlank() }.takeLast(14).forEach { h ->
                histArr.add(JsonObject().apply {
                    addProperty("role", if (h.role == "assistant") "assistant" else "user")
                    addProperty("text", h.text)
                })
            }
            val payload = JsonObject().apply {
                addProperty("persona", persona.id)
                addProperty("message", message)
                if (!imageB64.isNullOrBlank()) {
                    addProperty("image", imageB64)
                    addProperty("mime", mime)
                }
                addProperty("mode", mode)
                add("history", histArr)
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/chat")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val obj = runCatching { gson.fromJson(raw, JsonObject::class.java) }.getOrNull()
                if (resp.isSuccessful && obj != null && obj.get("ok")?.asBoolean == true) {
                    val imgRaw = obj.get("image_url")?.takeIf { !it.isJsonNull }?.asString
                    val resolvedImg = when {
                        imgRaw.isNullOrBlank() -> null
                        imgRaw.startsWith("http") -> imgRaw
                        imgRaw.startsWith("/") -> "${baseUrl.trimEnd('/')}$imgRaw"
                        else -> "${baseUrl.trimEnd('/')}/$imgRaw"
                    }
                    ChatResponse(
                        ok = true,
                        reply = obj.get("reply")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                        imageUrl = resolvedImg,
                        caption = obj.get("caption")?.takeIf { !it.isJsonNull }?.asString
                    )
                } else {
                    val err = obj?.get("error")?.takeIf { !it.isJsonNull }?.asString
                        ?: "HTTP ${resp.code}: ${raw.take(120)}"
                    ChatResponse(ok = false, error = err)
                }
            }
        } catch (e: Exception) {
            ChatResponse(ok = false, error = e.message ?: "Network error (check Tailscale)")
        }
    }

    suspend fun fetchTts(
        baseUrl: String,
        text: String,
        persona: Persona,
        voice: String
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JsonObject().apply {
                addProperty("text", text.take(2500))
                addProperty("persona", persona.id)
                addProperty("voice", voice)
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/tts")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (!resp.isSuccessful || contentType.contains("json") || bytes.size < 100) {
                    val errText = bytes.decodeToString().take(160)
                    error("TTS failed (${resp.code}): $errText")
                }
                bytes
            }
        }
    }

    suspend fun fetchLiveKitToken(
        baseUrl: String,
        persona: Persona,
        voice: String,
        chatId: String,
        history: List<ChatMessage>,
        fallbackUrl: String
    ): Result<LiveKitTokenResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val histArr = JsonArray()
            history.filter { !it.isError && it.text.isNotBlank() }.takeLast(12).forEach { h ->
                histArr.add(JsonObject().apply {
                    addProperty("role", if (h.role == "assistant") "assistant" else "user")
                    addProperty("text", h.text)
                })
            }
            val payload = JsonObject().apply {
                addProperty("persona", persona.id)
                addProperty("voice", voice)
                addProperty("chat_id", chatId)
                add("history", histArr)
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Token HTTP ${resp.code}: ${raw.take(120)}")
                val obj = gson.fromJson(raw, JsonObject::class.java)
                val token = obj.get("token")?.asString.orEmpty()
                if (token.isBlank()) error("Empty LiveKit token")
                LiveKitTokenResponse(
                    token = token,
                    url = obj.get("url")?.takeIf { !it.isJsonNull }?.asString?.ifBlank { fallbackUrl } ?: fallbackUrl,
                    room = obj.get("room")?.takeIf { !it.isJsonNull }?.asString ?: persona.roomName,
                    persona = obj.get("persona")?.takeIf { !it.isJsonNull }?.asString ?: persona.id,
                    voice = obj.get("voice")?.takeIf { !it.isJsonNull }?.asString ?: voice
                )
            }
        }
    }

    suspend fun sendVisionFrame(
        baseUrl: String,
        persona: Persona,
        imageB64: String,
        mime: String = "image/jpeg",
        mode: String = "camera",
        trigger: Boolean = false,
        reason: String = "",
        pkg: String = "",
        guideEnabled: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JsonObject().apply {
                addProperty("persona", persona.id)
                addProperty("image", imageB64)
                addProperty("mime", mime)
                addProperty("mode", mode)
                addProperty("trigger", trigger)
                if (reason.isNotBlank()) addProperty("reason", reason)
                if (pkg.isNotBlank()) addProperty("pkg", pkg)
                addProperty("guide_enabled", guideEnabled)
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/vision")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun setMicMode(
        baseUrl: String,
        persona: Persona,
        mode: String
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JsonObject().apply {
                addProperty("persona", persona.id)
                addProperty("mode", if (mode == "strict") "strict" else "normal")
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/mic-mode")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            fastClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun downloadBytes(url: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Download HTTP ${resp.code}")
                resp.body?.bytes() ?: error("Empty body")
            }
        }
    }

    suspend fun sendWatchChunk(
        baseUrl: String,
        persona: Persona,
        pkg: String,
        chunkSec: Float,
        audioB64: String,
        audioRms: Double,
        audioState: String,
        frames: List<Pair<String, String>>
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val framesArr = com.google.gson.JsonArray()
            for ((mime, b64) in frames) {
                framesArr.add(JsonObject().apply {
                    addProperty("mime", mime)
                    addProperty("data", b64)
                })
            }
            val payload = JsonObject().apply {
                addProperty("persona", persona.id)
                addProperty("pkg", pkg)
                addProperty("chunk_sec", chunkSec)
                addProperty("audio_b64", audioB64)
                addProperty("audio_rms", audioRms)
                addProperty("audio_state", audioState)
                add("frames", framesArr)
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/watch/chunk")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun resetWatchBuffer(
        baseUrl: String,
        persona: Persona
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JsonObject().apply {
                addProperty("persona", persona.id)
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/watch/reset")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }
}
