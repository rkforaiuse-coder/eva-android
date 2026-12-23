package com.rushikesh.eva.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rushikesh.eva.audio.TtsAudioPlayer
import com.rushikesh.eva.config.AppSettings
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.data.ChatDbHelper
import com.rushikesh.eva.data.ChatMessage
import com.rushikesh.eva.data.ImageUtils
import com.rushikesh.eva.data.SettingsStore
import com.rushikesh.eva.network.EvaApiClient
import com.rushikesh.eva.network.HonchoClient
import com.rushikesh.eva.voice.LiveKitVoiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class PendingAttachment(
    val preview: Bitmap,
    val base64: String
)

data class MainUiState(
    val persona: Persona = Persona.EVA,
    val messages: List<ChatMessage> = emptyList(),
    val isSending: Boolean = false,
    val isSyncingHoncho: Boolean = false,
    val serverOnline: Boolean? = null,
    val imageGenMode: Boolean = false,
    val attachment: PendingAttachment? = null,
    val settings: AppSettings = AppSettings(),
    val statusToast: String? = null,
    val ttsLoadingId: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val appCtx = application.applicationContext
    private val db = ChatDbHelper(appCtx)
    private val settingsStore = SettingsStore(appCtx)
    private val chatIds = mutableMapOf(
        Persona.EVA to "android_eva_${UUID.randomUUID().toString().take(8)}",
        Persona.GURU to "android_guru_${UUID.randomUUID().toString().take(8)}"
    )

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val callState = LiveKitVoiceManager.state
    val playingTtsId = TtsAudioPlayer.playingId

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { s ->
                _uiState.update { it.copy(settings = s) }
            }
        }
        loadLocalAndSync(Persona.EVA)
        checkServerHealth()
    }

    fun selectPersona(persona: Persona) {
        if (_uiState.value.persona == persona) return
        TtsAudioPlayer.stop()
        _uiState.update { it.copy(persona = persona, attachment = null, imageGenMode = false) }
        loadLocalAndSync(persona)
    }

    fun clearToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    fun toggleImageGenMode() {
        _uiState.update { it.copy(imageGenMode = !it.imageGenMode) }
    }

    fun attachBitmap(bitmap: Bitmap) {
        viewModelScope.launch {
            val (scaled, b64) = withContext(Dispatchers.Default) {
                ImageUtils.bitmapToJpegBase64(bitmap)
            }
            _uiState.update { it.copy(attachment = PendingAttachment(scaled, b64), imageGenMode = false) }
        }
    }

    fun attachUri(uri: Uri) {
        viewModelScope.launch {
            val pair = withContext(Dispatchers.IO) { ImageUtils.uriToJpegBase64(appCtx, uri) }
            if (pair != null) {
                _uiState.update { it.copy(attachment = PendingAttachment(pair.first, pair.second), imageGenMode = false) }
            } else {
                _uiState.update { it.copy(statusToast = "Could not load selected image") }
            }
        }
    }

    fun clearAttachment() {
        _uiState.update { it.copy(attachment = null) }
    }

    fun checkServerHealth() {
        viewModelScope.launch {
            val s = settingsStore.current()
            val ok = EvaApiClient.checkHealth(s.cleanWorkerUrl())
            _uiState.update { it.copy(serverOnline = ok) }
        }
    }

    fun syncHonchoNow() {
        loadLocalAndSync(_uiState.value.persona)
    }

    private fun loadLocalAndSync(persona: Persona) {
        viewModelScope.launch {
            val local = withContext(Dispatchers.IO) { db.getMessages(persona) }
            _uiState.update { it.copy(messages = local, isSyncingHoncho = true) }

            val settings = settingsStore.current()
            val res = HonchoClient.fetchRecentMessages(settings.cleanHonchoUrl(), persona)
            res.onSuccess { remote ->
                val added = withContext(Dispatchers.IO) { db.mergeHonchoMessages(persona, remote) }
                if (added > 0 && _uiState.value.persona == persona) {
                    val merged = withContext(Dispatchers.IO) { db.getMessages(persona) }
                    _uiState.update { it.copy(messages = merged) }
                }
            }
            _uiState.update { it.copy(isSyncingHoncho = false) }
        }
    }

    fun sendMessage(rawText: String, retryFromErrorId: String? = null) {
        val text = rawText.trim()
        val stateNow = _uiState.value
        val attach = stateNow.attachment
        if (text.isEmpty() && attach == null) return
        if (stateNow.isSending) return

        val persona = stateNow.persona
        val mode = if (stateNow.imageGenMode && attach == null) "image" else "chat"

        viewModelScope.launch {
            if (retryFromErrorId != null) {
                withContext(Dispatchers.IO) { db.deleteMessage(retryFromErrorId) }
            }

            val historyBefore = withContext(Dispatchers.IO) { db.getMessages(persona) }
            if (retryFromErrorId == null) {
                val userMsg = ChatMessage(
                    persona = persona.id,
                    role = "user",
                    text = text.ifBlank { "Ya photo madhe kay aahe te sang." },
                    localImageB64 = attach?.base64
                )
                withContext(Dispatchers.IO) { db.insertMessage(userMsg) }
            }

            val updatedList = withContext(Dispatchers.IO) { db.getMessages(persona) }
            _uiState.update {
                it.copy(
                    messages = updatedList,
                    isSending = true,
                    attachment = null,
                    imageGenMode = false
                )
            }

            val settings = settingsStore.current()
            val resp = EvaApiClient.sendChat(
                baseUrl = settings.cleanWorkerUrl(),
                persona = persona,
                message = text,
                history = historyBefore,
                imageB64 = attach?.base64,
                mime = "image/jpeg",
                mode = mode
            )

            val aiMsg = if (resp.ok) {
                ChatMessage(
                    persona = persona.id,
                    role = "assistant",
                    text = resp.reply.ifBlank { resp.caption.orEmpty() },
                    imageUrl = resp.imageUrl
                )
            } else {
                ChatMessage(
                    persona = persona.id,
                    role = "assistant",
                    text = resp.error ?: "Server error",
                    isError = true
                )
            }
            withContext(Dispatchers.IO) { db.insertMessage(aiMsg) }
            val finalMsgs = withContext(Dispatchers.IO) { db.getMessages(persona) }
            _uiState.update {
                it.copy(
                    messages = if (it.persona == persona) finalMsgs else it.messages,
                    isSending = false,
                    serverOnline = if (resp.ok) true else it.serverOnline
                )
            }
        }
    }

    fun retryErrorMessage(errorMsg: ChatMessage) {
        val msgs = _uiState.value.messages
        val idx = msgs.indexOfFirst { it.id == errorMsg.id }
        val prevUser = msgs.take(idx.coerceAtLeast(0)).lastOrNull { it.role == "user" }
        if (prevUser != null) {
            sendMessage(prevUser.text, retryFromErrorId = errorMsg.id)
        }
    }

    fun toggleTts(msg: ChatMessage) {
        if (TtsAudioPlayer.playingId.value == msg.id) {
            TtsAudioPlayer.stop()
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(ttsLoadingId = msg.id) }
            val settings = settingsStore.current()
            val persona = Persona.fromId(msg.persona)
            val res = EvaApiClient.fetchTts(
                baseUrl = settings.cleanWorkerUrl(),
                text = msg.text,
                persona = persona,
                voice = settings.voiceFor(persona)
            )
            _uiState.update { it.copy(ttsLoadingId = null) }
            res.onSuccess { bytes ->
                TtsAudioPlayer.play(appCtx, msg.id, bytes) { err ->
                    _uiState.update { it.copy(statusToast = err) }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusToast = err.message ?: "TTS error") }
            }
        }
    }

    fun saveRemoteImage(url: String) {
        viewModelScope.launch {
            val dl = EvaApiClient.downloadBytes(url)
            dl.onSuccess { bytes ->
                val saved = withContext(Dispatchers.IO) {
                    ImageUtils.saveImageToGallery(appCtx, bytes, _uiState.value.persona.displayName)
                }
                _uiState.update {
                    it.copy(statusToast = saved.getOrElse { e -> e.message ?: "Save failed" })
                }
            }.onFailure { e ->
                _uiState.update { it.copy(statusToast = e.message ?: "Download failed") }
            }
        }
    }

    fun startVoiceCall(persona: Persona = _uiState.value.persona, pendingVisionB64: String? = null) {
        val chatId = chatIds[persona] ?: "android_${persona.id}"
        viewModelScope.launch {
            val hist = withContext(Dispatchers.IO) { db.getMessages(persona) }
            LiveKitVoiceManager.startCall(appCtx, persona, chatId, hist, pendingVisionB64)
        }
    }

    fun sendCallVisionBitmap(bitmap: Bitmap) {
        viewModelScope.launch {
            val (_, b64) = withContext(Dispatchers.Default) {
                ImageUtils.bitmapToJpegBase64(bitmap, maxDim = 1024, quality = 75)
            }
            LiveKitVoiceManager.sendVision(b64, mode = "camera")
        }
    }

    fun clearCurrentChat() {
        val p = _uiState.value.persona
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.clearPersona(p) }
            _uiState.update { it.copy(messages = emptyList(), statusToast = "${p.displayName} local chat cleared") }
        }
    }

    fun saveSettings(updated: AppSettings) {
        viewModelScope.launch {
            settingsStore.update(updated)
            _uiState.update { it.copy(statusToast = "Settings saved") }
            checkServerHealth()
        }
    }
}
