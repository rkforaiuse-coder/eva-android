package com.rushikesh.eva.voice

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.rushikesh.eva.audio.TtsAudioPlayer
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

enum class CallStatus { IDLE, CONNECTING, CONNECTED, RECONNECTING, ERROR }
enum class AudioOutputRoute(val label: String) {
    AUTO_BT("Bluetooth / Auto"),
    SPEAKER("Speaker"),
    EARPIECE("Earpiece")
}

data class VoiceCallState(
    val status: CallStatus = CallStatus.IDLE,
    val persona: Persona = Persona.EVA,
    val isMuted: Boolean = false,
    val micMode: String = "strict",
    val audioRoute: AudioOutputRoute = AudioOutputRoute.AUTO_BT,
    val userSpeaking: Boolean = false,
    val aiSpeaking: Boolean = false,
    val connectedAtMs: Long = 0L,
    val visionStatus: String? = null,
    val statusText: String = "",
    val error: String? = null
)

object LiveKitVoiceManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var room: Room? = null
    private var connectJob: Job? = null
    private var eventJob: Job? = null
    private var currentWorkerUrl: String = ""

    private val _state = MutableStateFlow(VoiceCallState())
    val state: StateFlow<VoiceCallState> = _state.asStateFlow()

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

        _state.value = VoiceCallState(
            status = CallStatus.CONNECTING,
            persona = persona,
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
                                        statusText = when {
                                            aiSpk -> "${persona.displayName} is speaking..."
                                            userSpk -> "Listening..."
                                            else -> "Connected • Live"
                                        }
                                    )
                                }
                            }
                            is RoomEvent.Reconnecting -> {
                                _state.update { it.copy(status = CallStatus.RECONNECTING, statusText = "Reconnecting...") }
                            }
                            is RoomEvent.Reconnected -> {
                                _state.update { it.copy(status = CallStatus.CONNECTED, statusText = "Connected • Live") }
                            }
                            is RoomEvent.Disconnected -> {
                                if (_state.value.status != CallStatus.IDLE) {
                                    endCall(appCtx)
                                }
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

    fun toggleMute() {
        val r = room ?: return
        val nextMute = !_state.value.isMuted
        scope.launch {
            runCatching { r.localParticipant.setMicrophoneEnabled(!nextMute) }
            _state.update { it.copy(isMuted = nextMute) }
        }
    }

    fun toggleMicMode() {
        val nextMode = if (_state.value.micMode == "strict") "normal" else "strict"
        val persona = _state.value.persona
        val baseUrl = currentWorkerUrl
        if (baseUrl.isBlank()) return
        scope.launch {
            val ok = EvaApiClient.setMicMode(baseUrl, persona, nextMode)
            if (ok) {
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
                    AudioOutputRoute.SPEAKER -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    AudioOutputRoute.EARPIECE -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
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

    fun sendVision(imageB64: String, mode: String = "camera") {
        val baseUrl = currentWorkerUrl
        val persona = _state.value.persona
        if (baseUrl.isBlank() || _state.value.status != CallStatus.CONNECTED) return
        scope.launch {
            _state.update { it.copy(visionStatus = "Sending ${mode} view...") }
            val ok = EvaApiClient.sendVisionFrame(baseUrl, persona, imageB64, "image/jpeg", mode)
            _state.update {
                it.copy(visionStatus = if (ok) "${persona.displayName} sees your $mode" else "Vision send failed")
            }
            delay(3000)
            _state.update { it.copy(visionStatus = null) }
        }
    }

    fun endCall(context: Context) {
        val appCtx = context.applicationContext
        cleanupRoomOnly()
        stopService(appCtx)
        _state.value = VoiceCallState(status = CallStatus.IDLE, persona = _state.value.persona)
    }

    private fun cleanupRoomOnly() {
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
