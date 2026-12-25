package com.rushikesh.eva.voice

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.audio.TtsAudioPlayer
import com.rushikesh.eva.config.DefaultPersona
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.data.ChatMessage
import com.rushikesh.eva.data.SettingsStore
import com.rushikesh.eva.network.EvaApiClient
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.participant.LocalParticipant
import io.livekit.android.room.participant.RemoteParticipant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class CallStatus { IDLE, CONNECTING, CONNECTED, RECONNECTING, ERROR }
enum class AudioOutputRoute(val label: String) {
    AUTO_BT("Bluetooth / Auto"),
    SPEAKER("Speaker"),
    EARPIECE("Earpiece")
}

data class CallTranscriptItem(
    val id: String = UUID.randomUUID().toString(),
    val role: String, // "user", "assistant", "sys"
    val text: String,
    val imageUrl: String? = null,
    val tsMs: Long = System.currentTimeMillis()
)

data class VoiceCallState(
    val status: CallStatus = CallStatus.IDLE,
    val persona: Persona = DefaultPersona,
    val sessionId: String = "",
    val isMuted: Boolean = false,
    val isSleeping: Boolean = false,
    val echoGuard: Boolean = true,
    val micMode: String = "strict",
    val currentVoice: String = DefaultPersona.defaultVoice,
    val audioRoute: AudioOutputRoute = AudioOutputRoute.AUTO_BT,
    val userSpeaking: Boolean = false,
    val aiSpeaking: Boolean = false,
    val liveState: String = "idle",
    val micDead: Boolean = false,
    val connectedAtMs: Long = 0L,
    val visionStatus: String? = null,
    val liveCaption: String = "",
    val transcripts: List<CallTranscriptItem> = emptyList(),
    val statusText: String = "",
    val error: String? = null
)

object LiveKitVoiceManager {
    val AVAILABLE_VOICES = listOf("Aoede", "Kore", "Leda", "Zephyr", "Puck", "Charon", "Fenrir", "Orus")

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var room: Room? = null
    private var connectJob: Job? = null
    private var eventJob: Job? = null
    private var visionClearJob: Job? = null
    private var currentWorkerUrl: String = ""
    private var wasMutedBeforeSleep: Boolean = false
    private var transcriptListener: ((sessionId: String, role: String, text: String, imageUrl: String?) -> Unit)? = null
    private var approvalListener: (() -> Unit)? = null

    private val _state = MutableStateFlow(VoiceCallState())
    val state: StateFlow<VoiceCallState> = _state.asStateFlow()
    private val _latestEvaText = MutableStateFlow("")
    val latestEvaText: StateFlow<String> = _latestEvaText.asStateFlow()

    fun setTranscriptListener(listener: ((sessionId: String, role: String, text: String, imageUrl: String?) -> Unit)?) {
        transcriptListener = listener
    }

    fun setApprovalListener(listener: (() -> Unit)?) {
        approvalListener = listener
    }

    fun startCall(
        context: Context,
        persona: Persona,
        chatId: String,
        history: List<ChatMessage>,
        pendingVisionB64: String? = null
    ) {
        val appCtx = context.applicationContext
        TtsAudioPlayer.stop()
        cleanupRoomOnly()
        wasMutedBeforeSleep = false

        _state.value = VoiceCallState(
            status = CallStatus.CONNECTING,
            persona = persona,
            sessionId = chatId,
            statusText = "Connecting to ${persona.displayName}..."
        )

        val svcIntent = Intent(appCtx, VoiceCallForegroundService::class.java).apply {
            action = VoiceCallForegroundService.ACTION_START
            putExtra(VoiceCallForegroundService.EXTRA_PERSONA, persona.id)
        }
        runCatching { ContextCompat.startForegroundService(appCtx, svcIntent) }

        connectJob = scope.launch {
            try {
                val settings = SettingsStore(appCtx).current()
                val baseUrl = settings.cleanWorkerUrl()
                currentWorkerUrl = baseUrl
                val voice = settings.voiceFor(persona)
                _state.update { it.copy(currentVoice = voice) }

                val tokenRes = EvaApiClient.fetchLiveKitToken(
                    baseUrl = baseUrl,
                    persona = persona,
                    voice = voice,
                    chatId = chatId,
                    history = history,
                    fallbackUrl = settings.liveKitFallbackUrl
                )
                val tok = tokenRes.getOrElse { throw it }

                val newRoom = LiveKit.create(appContext = appCtx)
                room = newRoom

                eventJob = scope.launch {
                    newRoom.events.collect { event ->
                        when (event) {
                            is RoomEvent.ActiveSpeakersChanged -> {
                                val userSpk = event.speakers.any { it is LocalParticipant }
                                val aiSpk = event.speakers.any { it is RemoteParticipant }
                                _state.update {
                                    it.copy(
                                        userSpeaking = userSpk,
                                        aiSpeaking = aiSpk,
                                        micDead = if (userSpk) false else it.micDead,
                                        statusText = when {
                                            it.isSleeping -> "Paused (Hold) • Tap Resume"
                                            aiSpk -> "${persona.displayName} boltey..."
                                            userSpk -> "Aikatey..."
                                            else -> "Connected • Live"
                                        }
                                    )
                                }
                            }
                            is RoomEvent.DataReceived -> handleDataPacket(event.data)
                            is RoomEvent.Reconnecting -> {
                                _state.update { it.copy(status = CallStatus.RECONNECTING, statusText = "Reconnecting...") }
                            }
                            is RoomEvent.Reconnected -> {
                                _state.update { it.copy(status = CallStatus.CONNECTED, statusText = "Connected • Live") }
                            }
                            is RoomEvent.Disconnected -> {
                                if (_state.value.status != CallStatus.IDLE) endCall(appCtx)
                            }
                            else -> Unit
                        }
                    }
                }

                newRoom.connect(tok.url, tok.token)
                newRoom.localParticipant.setMicrophoneEnabled(true)

                _state.update {
                    it.copy(
                        status = CallStatus.CONNECTED,
                        connectedAtMs = System.currentTimeMillis(),
                        isMuted = false,
                        isSleeping = false,
                        micDead = false,
                        statusText = "Connected • Live",
                        error = null
                    )
                }

                applyAudioRoute(appCtx, AudioOutputRoute.AUTO_BT)

                if (!pendingVisionB64.isNullOrBlank()) {
                    delay(800)
                    sendVision(pendingVisionB64, mode = "screen")
                }
            } catch (e: Exception) {
                cleanupRoomOnly()
                stopService(appCtx)
                _state.update {
                    it.copy(
                        status = CallStatus.ERROR,
                        statusText = "Call failed",
                        error = e.message ?: "Unable to connect LiveKit call"
                    )
                }
            }
        }
    }

    private fun handleDataPacket(data: ByteArray) {
        val raw = runCatching { String(data, Charsets.UTF_8) }.getOrNull() ?: return
        val obj = runCatching { gson.fromJson(raw, JsonObject::class.java) }.getOrNull() ?: return
        val type = obj.get("type")?.takeIf { !it.isJsonNull }?.asString ?: return

        when (type) {
            "state" -> {
                val st = obj.get("state")?.takeIf { !it.isJsonNull }?.asString ?: return
                _state.update { it.copy(liveState = st) }
            }
            "transcript" -> {
                val role = obj.get("role")?.takeIf { !it.isJsonNull }?.asString ?: "sys"
                val text = obj.get("text")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                if (text.isBlank()) return
                appendTranscript(role, text, null)
                if (role == "sys") {
                    _state.update { it.copy(statusText = text) }
                } else {
                    transcriptListener?.invoke(_state.value.sessionId, role, text, null)
                }
            }
            "sys" -> {
                val text = obj.get("text")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                if (text.isBlank()) return
                appendTranscript("sys", text, null)
                _state.update { it.copy(statusText = text) }
            }
            "image" -> {
                val url = obj.get("url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val caption = obj.get("caption")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                if (url.isBlank()) return
                val fullUrl = if (url.startsWith("http")) url else "$currentWorkerUrl${if (url.startsWith("/")) url else "/$url"}"
                val label = caption.ifBlank { "Image ready!" }
                appendTranscript("assistant", label, fullUrl)
                transcriptListener?.invoke(_state.value.sessionId, "assistant", label, fullUrl)
            }
            "approval_request" -> {
                val d = obj.getAsJsonObject("data")
                val tool = d?.get("tool_name")?.takeIf { !it.isJsonNull }?.asString ?: "action"
                val conn = d?.get("connector_name")?.takeIf { !it.isJsonNull }?.asString ?: "MCP"
                appendTranscript("sys", "Approval needed: $conn -> $tool", null)
                approvalListener?.invoke()
            }
            "approval_resolved" -> {
                approvalListener?.invoke()
            }
            "mic_dead" -> {
                _state.update {
                    it.copy(micDead = true, statusText = "Mic audio silent — toggle Mic to reset")
                }
            }
        }
    }

    private fun appendTranscript(role: String, text: String, imageUrl: String?) {
        if ((role == "assistant" || role == "eva" || role == "ai") && text.isNotBlank()) {
            _latestEvaText.value = text.take(260)
        }
        val now = System.currentTimeMillis()
        _state.update { st ->
            val last = st.transcripts.lastOrNull()
            if (last != null && last.role == role && last.text == text && last.imageUrl == imageUrl && (now - last.tsMs) < 4000L) {
                return@update st
            }
            val nextList = (st.transcripts + CallTranscriptItem(role = role, text = text, imageUrl = imageUrl, tsMs = now)).takeLast(60)
            st.copy(
                transcripts = nextList,
                liveCaption = if (role == "user" || role == "assistant") text else st.liveCaption
            )
        }
    }

    private fun sendControl(payload: JsonObject) {
        val r = room ?: return
        val bytes = gson.toJson(payload).toByteArray(Charsets.UTF_8)
        scope.launch {
            runCatching { r.localParticipant.publishData(bytes) }
        }
    }

    fun sendUserText(rawText: String) {
        val text = rawText.trim()
        if (text.isBlank() || _state.value.status != CallStatus.CONNECTED) return
        if (ScreenShareService.isVideoWatchMode.value) ScreenShareService.requestImmediateFlush()
        appendTranscript("user", text, null)
        transcriptListener?.invoke(_state.value.sessionId, "user", text, null)
        sendControl(JsonObject().apply {
            addProperty("type", "user_text")
            addProperty("text", text)
        })
    }

    fun toggleSleep() {
        val r = room ?: return
        val nextSleep = !_state.value.isSleeping
        sendControl(JsonObject().apply {
            addProperty("type", if (nextSleep) "sleep" else "wake")
        })
        scope.launch {
            if (nextSleep) {
                wasMutedBeforeSleep = _state.value.isMuted
                runCatching { r.localParticipant.setMicrophoneEnabled(false) }
                _state.update { it.copy(isSleeping = true, isMuted = true, statusText = "Paused (Hold) • Tap Resume") }
            } else {
                val keepMuted = wasMutedBeforeSleep
                runCatching { r.localParticipant.setMicrophoneEnabled(!keepMuted) }
                _state.update { it.copy(isSleeping = false, isMuted = keepMuted, statusText = "Connected • Live") }
            }
        }
    }

    fun interruptAi() {
        sendControl(JsonObject().apply { addProperty("type", "interrupt") })
    }

    fun toggleEchoGuard() {
        val next = !_state.value.echoGuard
        sendControl(JsonObject().apply {
            addProperty("type", "echo_guard")
            addProperty("enabled", next)
        })
        _state.update { it.copy(echoGuard = next) }
    }

    fun setVoice(voice: String) {
        val clean = voice.trim()
        if (clean.isBlank() || clean == _state.value.currentVoice) return
        sendControl(JsonObject().apply {
            addProperty("type", "set_voice")
            addProperty("voice", clean)
        })
        _state.update { it.copy(currentVoice = clean, statusText = "Switching voice to $clean...") }
    }

    fun toggleMute() {
        val r = room ?: return
        val nextMute = !_state.value.isMuted
        scope.launch {
            runCatching { r.localParticipant.setMicrophoneEnabled(!nextMute) }
            _state.update { it.copy(isMuted = nextMute, micDead = false) }
        }
    }

    fun toggleMicMode() {
        val nextMode = if (_state.value.micMode == "strict") "normal" else "strict"
        val persona = _state.value.persona
        val baseUrl = currentWorkerUrl
        if (baseUrl.isBlank()) return
        scope.launch {
            if (EvaApiClient.setMicMode(baseUrl, persona, nextMode)) {
                _state.update { it.copy(micMode = nextMode) }
            }
        }
    }

    fun cycleAudioRoute(context: Context) {
        val next = when (_state.value.audioRoute) {
            AudioOutputRoute.AUTO_BT -> AudioOutputRoute.SPEAKER
            AudioOutputRoute.SPEAKER -> AudioOutputRoute.EARPIECE
            AudioOutputRoute.EARPIECE -> AudioOutputRoute.AUTO_BT
        }
        applyAudioRoute(context.applicationContext, next)
        _state.update { it.copy(audioRoute = next) }
    }

    private fun applyAudioRoute(context: Context, route: AudioOutputRoute) {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val target = when (route) {
                    AudioOutputRoute.SPEAKER -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    AudioOutputRoute.EARPIECE -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    AudioOutputRoute.AUTO_BT -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    } ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                }
                if (target != null) am.setCommunicationDevice(target) else am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = (route == AudioOutputRoute.SPEAKER)
            }
        }
    }

    fun sendVision(
        imageB64: String,
        mode: String = "camera",
        quiet: Boolean = false,
        trigger: Boolean = false,
        reason: String = "",
        pkg: String = "",
        guideEnabled: Boolean = false
    ) {
        val baseUrl = currentWorkerUrl
        val persona = _state.value.persona
        if (baseUrl.isBlank() || _state.value.status != CallStatus.CONNECTED) return
        scope.launch {
            if (!quiet) _state.update { it.copy(visionStatus = "Sending $mode snapshot...") }
            val ok = EvaApiClient.sendVisionFrame(
                baseUrl, persona, imageB64, "image/jpeg", mode,
                trigger = trigger, reason = reason, pkg = pkg, guideEnabled = guideEnabled
            )
            if (!quiet || !ok) {
                _state.update {
                    it.copy(visionStatus = if (ok) "Eva sees your $mode" else "Vision send failed")
                }
                visionClearJob?.cancel()
                visionClearJob = scope.launch {
                    delay(2500)
                    _state.update { it.copy(visionStatus = null) }
                }
            }
        }
    }

    fun sendWatchChunk(
        pkg: String,
        chunkSec: Float,
        audioB64: String,
        audioRms: Double,
        audioState: String,
        frames: List<Pair<String, String>>
    ) {
        val baseUrl = currentWorkerUrl
        val persona = _state.value.persona
        if (baseUrl.isBlank() || _state.value.status != CallStatus.CONNECTED) return
        scope.launch {
            EvaApiClient.sendWatchChunk(
                baseUrl, persona, pkg, chunkSec, audioB64, audioRms, audioState, frames
            )
        }
    }

    fun resetWatchBuffer() {
        val baseUrl = currentWorkerUrl
        val persona = _state.value.persona
        if (baseUrl.isBlank()) return
        scope.launch {
            EvaApiClient.resetWatchBuffer(baseUrl, persona)
        }
    }

    fun endCall(context: Context) {
        val appCtx = context.applicationContext
        cleanupRoomOnly()
        stopService(appCtx)
        _state.value = VoiceCallState(status = CallStatus.IDLE, persona = _state.value.persona)
    }

    private fun cleanupRoomOnly() {
        visionClearJob?.cancel()
        visionClearJob = null
        connectJob?.cancel()
        connectJob = null
        eventJob?.cancel()
        eventJob = null
        runCatching {
            room?.disconnect()
            room?.release()
        }
        room = null
    }

    private fun stopService(context: Context) {
        runCatching { context.stopService(Intent(context, VoiceCallForegroundService::class.java)) }
    }
}
