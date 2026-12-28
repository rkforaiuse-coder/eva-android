package com.rushikesh.eva.ui

import android.app.Application
import com.rushikesh.eva.voice.ScreenShareService
import com.rushikesh.eva.voice.CallStatus
import com.rushikesh.eva.config.PersonaManager
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.rushikesh.eva.phone.PhoneRelayService
import android.net.Network
import android.net.ConnectivityManager
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rushikesh.eva.audio.TtsAudioPlayer
import com.rushikesh.eva.config.AppSettings
import com.rushikesh.eva.config.DefaultPersona
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.data.ChatDbHelper
import com.rushikesh.eva.data.ChatMessage
import com.rushikesh.eva.data.ChatSession
import com.rushikesh.eva.data.ImageUtils
import com.rushikesh.eva.data.SettingsStore
import com.rushikesh.eva.network.EvaApiClient
import com.rushikesh.eva.network.HonchoClient
import com.rushikesh.eva.network.ActionLogEntry
import com.rushikesh.eva.network.McpApiClient
import com.rushikesh.eva.network.McpServerInfo
import com.rushikesh.eva.network.PendingApproval
import com.rushikesh.eva.voice.LiveKitVoiceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import com.rushikesh.eva.network.ChatJobEventBus
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PendingAttachment(
    val preview: Bitmap? = null,
    val base64: String? = null,
    val fileName: String? = null,
    val textContent: String? = null,
    val mime: String = "image/jpeg"
)

data class MainUiState(
    val persona: Persona = DefaultPersona,
    val sessions: List<ChatSession> = emptyList(),
    val activeSessionId: String = "",
    val activeSessionTitle: String = "New Chat",
    val sessionSearch: String = "",
    val draftText: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val galleryItems: List<ChatMessage> = emptyList(),
    val memorySummary: String = "",
    val isLoadingMemory: Boolean = false,
    val isSending: Boolean = false,
    val activeJobId: String? = null,
    val activeJobProgress: String? = null,
    val isSyncingHoncho: Boolean = false,
    val serverOnline: Boolean? = null,
    val imageGenMode: Boolean = false,
    val attachment: PendingAttachment? = null,
    val settings: AppSettings = AppSettings(),
    val statusToast: String? = null,
    val ttsLoadingId: String? = null,
    val mcpServers: List<McpServerInfo> = emptyList(),
    val isLoadingMcp: Boolean = false,
    val pendingApprovals: List<PendingApproval> = emptyList(),
    val decidingApprovalId: String? = null,
    val actionLogs: List<ActionLogEntry> = emptyList()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val appCtx = application.applicationContext
    private val db = ChatDbHelper(appCtx)
    private val settingsStore = SettingsStore(appCtx)
    private var sendJob: Job? = null
    private var activeJobPollJob: Job? = null
    private var activeJobId: String? = null
    private var activeJobSessionId: String? = null
    private var offlineRetryJob: Job? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val callState = LiveKitVoiceManager.state
    val playingTtsId = TtsAudioPlayer.playingId

    init {
        PersonaManager.init(appCtx)
        _uiState.update { it.copy(persona = PersonaManager.active) }
        LiveKitVoiceManager.setTranscriptListener { sid, role, text, imageUrl ->
            val targetSid = sid.ifBlank { _uiState.value.activeSessionId }
            if (targetSid.isNotBlank() && (role == "user" || role == "assistant")) {
                val msg = ChatMessage(
                    persona = LiveKitVoiceManager.state.value.persona.id,
                    role = role,
                    text = text,
                    imageUrl = imageUrl,
                    sessionId = targetSid,
                    source = "live"
                )
                viewModelScope.launch {
                    withContext(Dispatchers.IO) { db.insertMessage(msg) }
                    if (_uiState.value.activeSessionId == targetSid) {
                        reloadActive(refreshSessions = true)
                    } else {
                        refreshSessionsOnly()
                    }
                    if (!imageUrl.isNullOrBlank()) refreshGallery()
                }
            }
        }
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { s ->
                _uiState.update { it.copy(settings = s) }
            }
        }
        loadInitialSession(PersonaManager.active)
        checkServerHealth()
        LiveKitVoiceManager.setApprovalListener { refreshApprovals() }
        refreshMcpServers(false)
        refreshApprovals()
        viewModelScope.launch {
            PhoneRelayService.state.collect { rs ->
                if (rs.connected && _uiState.value.serverOnline != true) {
                    _uiState.update { it.copy(serverOnline = true) }
                    offlineRetryJob?.cancel()
                    offlineRetryJob = null
                }
            }
        }
        runCatching {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    EvaApiClient.evictConnections()
                    checkServerHealth()
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            netCallback = cb
        }
    }

    override fun onCleared() {
        offlineRetryJob?.cancel()
        runCatching {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            netCallback?.let { cm.unregisterNetworkCallback(it) }
        }
        netCallback = null
        LiveKitVoiceManager.setTranscriptListener(null)
        LiveKitVoiceManager.setApprovalListener(null)
        super.onCleared()
    }

    fun switchPersona(target: Persona) {
        if (target == _uiState.value.persona) return
        sendJob?.cancel()
        sendJob = null
        TtsAudioPlayer.stop()
        if (LiveKitVoiceManager.state.value.status != CallStatus.IDLE) {
            ScreenShareService.stop(appCtx)
            LiveKitVoiceManager.endCall(appCtx)
        }
        PersonaManager.set(appCtx, target)
        _uiState.update {
            it.copy(
                persona = target,
                isSending = false,
                sessionSearch = "",
                imageGenMode = false,
                attachment = null,
                statusToast = "Switched to ${target.displayName}"
            )
        }
        loadInitialSession(target)
    }

    private fun loadInitialSession(persona: Persona) {
        viewModelScope.launch {
            val (session, msgs, list, gallery) = withContext(Dispatchers.IO) {
                val s = db.getOrCreateLatestSession(persona)
                Quad(
                    s,
                    db.getMessagesForSession(s.id),
                    db.getSessions(persona, _uiState.value.sessionSearch),
                    db.getGeneratedImages(persona)
                )
            }
            _uiState.update {
                it.copy(
                    persona = persona,
                    activeSessionId = session.id,
                    activeSessionTitle = session.title,
                    draftText = session.draftText,
                    messages = msgs,
                    sessions = list,
                    galleryItems = gallery
                )
            }
            syncHonchoNow(silent = true)
            resumePersistedJobIfAny()
            viewModelScope.launch {
                ChatJobEventBus.events.collect { evSid ->
                    if (evSid.isBlank() || evSid == _uiState.value.activeSessionId) {
                        reloadActive(refreshSessions = true)
                    }
                }
            }
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun reloadActive(refreshSessions: Boolean = false) {
        val sid = _uiState.value.activeSessionId
        val p = _uiState.value.persona
        val q = _uiState.value.sessionSearch
        if (sid.isBlank()) return
        viewModelScope.launch {
            val msgs = withContext(Dispatchers.IO) { db.getMessagesForSession(sid) }
            val list = if (refreshSessions) withContext(Dispatchers.IO) { db.getSessions(p, q) } else _uiState.value.sessions
            val title = list.firstOrNull { it.id == sid }?.title ?: _uiState.value.activeSessionTitle
            _uiState.update { it.copy(messages = msgs, sessions = list, activeSessionTitle = title) }
        }
    }

    private fun refreshSessionsOnly() {
        val p = _uiState.value.persona
        val q = _uiState.value.sessionSearch
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { db.getSessions(p, q) }
            _uiState.update { it.copy(sessions = list) }
        }
    }

    fun selectPersona(persona: Persona) {
        if (_uiState.value.persona == persona && _uiState.value.activeSessionId.isNotBlank()) return
        TtsAudioPlayer.stop()
        _uiState.update { it.copy(persona = persona, attachment = null, imageGenMode = false) }
        loadInitialSession(persona)
    }

    fun startNewSession() {
        TtsAudioPlayer.stop()
        viewModelScope.launch {
            val p = _uiState.value.persona
            val prevSid = _uiState.value.activeSessionId
            val created = withContext(Dispatchers.IO) {
                if (prevSid.isNotBlank()) db.saveSessionDraft(prevSid, _uiState.value.draftText)
                db.createSession(p, "New Chat")
            }
            val list = withContext(Dispatchers.IO) { db.getSessions(p, "") }
            _uiState.update {
                it.copy(
                    activeSessionId = created.id,
                    activeSessionTitle = created.title,
                    sessionSearch = "",
                    draftText = "",
                    messages = emptyList(),
                    sessions = list,
                    attachment = null,
                    imageGenMode = false
                )
            }
        }
    }

    fun selectSession(sessionId: String) {
        if (sessionId == _uiState.value.activeSessionId) return
        TtsAudioPlayer.stop()
        viewModelScope.launch {
            val p = _uiState.value.persona
            val prevSid = _uiState.value.activeSessionId
            val prevDraft = _uiState.value.draftText
            val (msgs, list) = withContext(Dispatchers.IO) {
                if (prevSid.isNotBlank()) db.saveSessionDraft(prevSid, prevDraft)
                Pair(db.getMessagesForSession(sessionId), db.getSessions(p, _uiState.value.sessionSearch))
            }
            val target = list.firstOrNull { it.id == sessionId }
            _uiState.update {
                it.copy(
                    activeSessionId = sessionId,
                    activeSessionTitle = target?.title ?: "Chat",
                    draftText = target?.draftText.orEmpty(),
                    messages = msgs,
                    sessions = list,
                    attachment = null,
                    imageGenMode = false
                )
            }
        }
    }

    fun saveDraft(text: String) {
        _uiState.update { it.copy(draftText = text) }
        val sid = _uiState.value.activeSessionId
        if (sid.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) { db.saveSessionDraft(sid, text) }
        }
    }

    fun updateSessionSearch(query: String) {
        _uiState.update { it.copy(sessionSearch = query) }
        refreshSessionsOnly()
    }

    fun renameSession(sessionId: String, title: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.renameSession(sessionId, title) }
            val list = withContext(Dispatchers.IO) { db.getSessions(_uiState.value.persona, _uiState.value.sessionSearch) }
            _uiState.update {
                it.copy(
                    sessions = list,
                    activeSessionTitle = if (it.activeSessionId == sessionId) title.trim().take(60) else it.activeSessionTitle
                )
            }
        }
    }

    fun togglePinSession(sessionId: String, pinned: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.togglePinSession(sessionId, pinned) }
            refreshSessionsOnly()
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            val p = _uiState.value.persona
            val wasActive = sessionId == _uiState.value.activeSessionId
            withContext(Dispatchers.IO) { db.deleteSession(sessionId) }
            if (wasActive) {
                loadInitialSession(p)
            } else {
                val list = withContext(Dispatchers.IO) { db.getSessions(p, _uiState.value.sessionSearch) }
                val gallery = withContext(Dispatchers.IO) { db.getGeneratedImages(p) }
                _uiState.update { it.copy(sessions = list, galleryItems = gallery) }
            }
        }
    }

    fun refreshGallery() {
        val p = _uiState.value.persona
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) { db.getGeneratedImages(p) }
            _uiState.update { it.copy(galleryItems = items) }
        }
    }

    fun refreshMemory() {
        val url = _uiState.value.settings.cleanHonchoUrl()
        val p = _uiState.value.persona
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMemory = true) }
            val res = HonchoClient.fetchMemoryContext(url, p, tokens = 4000)
            res.onSuccess { mem ->
                _uiState.update {
                    it.copy(
                        isLoadingMemory = false,
                        memorySummary = mem.summary.ifBlank { "Ajun Honcho summary tayar nahiye." }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoadingMemory = false, memorySummary = "Memory load error: ${err.message}")
                }
            }
        }
    }

    fun clearToast() { _uiState.update { it.copy(statusToast = null) } }
    fun toggleImageGenMode() { _uiState.update { it.copy(imageGenMode = !it.imageGenMode) } }
    fun clearAttachment() { _uiState.update { it.copy(attachment = null) } }

    fun attachBitmap(bitmap: Bitmap) {
        viewModelScope.launch {
            val (scaled, b64) = withContext(Dispatchers.Default) { ImageUtils.bitmapToJpegBase64(bitmap) }
            _uiState.update { it.copy(attachment = PendingAttachment(preview = scaled, base64 = b64), imageGenMode = false) }
        }
    }

    fun attachUri(uri: Uri) { attachAnyUri(uri) }

    fun attachAnyUri(uri: Uri) {
        viewModelScope.launch {
            val mime = appCtx.contentResolver.getType(uri).orEmpty()
            val fileName = queryDisplayName(uri) ?: "file"
            when {
                mime.startsWith("image/") -> {
                    val pair = withContext(Dispatchers.IO) { ImageUtils.uriToJpegBase64(appCtx, uri) }
                    if (pair != null) {
                        _uiState.update {
                            it.copy(attachment = PendingAttachment(pair.first, pair.second, fileName = fileName), imageGenMode = false)
                        }
                    } else {
                        _uiState.update { it.copy(statusToast = "Image load zali nahi") }
                    }
                }
                mime == "application/pdf" || fileName.endsWith(".pdf", ignoreCase = true) -> {
                    val pair = withContext(Dispatchers.IO) { renderPdfFirstPage(uri) }
                    if (pair != null) {
                        _uiState.update {
                            it.copy(
                                attachment = PendingAttachment(pair.first, pair.second, fileName = "$fileName (p.1)"),
                                imageGenMode = false,
                                statusToast = "PDF page 1 attached"
                            )
                        }
                    } else {
                        _uiState.update { it.copy(statusToast = "PDF read karta aala nahi") }
                    }
                }
                else -> {
                    val txt = withContext(Dispatchers.IO) {
                        runCatching {
                            appCtx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(12000) }
                        }.getOrNull()
                    }
                    if (!txt.isNullOrBlank()) {
                        _uiState.update {
                            it.copy(attachment = PendingAttachment(fileName = fileName, textContent = txt, mime = mime.ifBlank { "text/plain" }), imageGenMode = false)
                        }
                    } else {
                        _uiState.update { it.copy(statusToast = "File read karta aali nahi") }
                    }
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        appCtx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun renderPdfFirstPage(uri: Uri): Pair<Bitmap, String>? = runCatching {
        appCtx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return null
                renderer.openPage(0).use { page ->
                    val scale = (1280f / maxOf(page.width, page.height).coerceAtLeast(1)).coerceAtMost(2f)
                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    ImageUtils.bitmapToJpegBase64(bmp)
                }
            }
        }
    }.getOrNull()

    fun checkServerHealth() {
        val url = _uiState.value.settings.cleanWorkerUrl()
        viewModelScope.launch {
            val ok = EvaApiClient.checkHealth(url)
            _uiState.update { it.copy(serverOnline = ok) }
            if (ok) {
                offlineRetryJob?.cancel()
                offlineRetryJob = null
            } else {
                startOfflineAutoRetryLoop()
            }
        }
    }

    fun onAppResumed() {
        if (PhoneRelayService.isBridgeEnabled(appCtx) && !PhoneRelayService.state.value.running) {
            PhoneRelayService.start(appCtx)
        }
        if (PhoneRelayService.state.value.connected) {
            _uiState.update { it.copy(serverOnline = true) }
        }
        if (_uiState.value.serverOnline != true) {
            EvaApiClient.evictConnections()
        }
        checkServerHealth()
        if (activeJobId == null) {
            viewModelScope.launch { resumePersistedJobIfAny() }
        }
    }

    private fun startOfflineAutoRetryLoop() {
        if (offlineRetryJob?.isActive == true) return
        offlineRetryJob = viewModelScope.launch {
            while (isActive && _uiState.value.serverOnline != true) {
                delay(5000)
                val url = _uiState.value.settings.cleanWorkerUrl()
                if (url.isBlank()) continue
                EvaApiClient.evictConnections()
                val ok = EvaApiClient.checkHealth(url)
                if (ok) {
                    _uiState.update { it.copy(serverOnline = true) }
                    break
                }
            }
        }
    }

    fun syncHonchoNow(silent: Boolean = false) {
        val st = _uiState.value
        if (st.isSyncingHoncho) return
        val url = st.settings.cleanHonchoUrl()
        val p = st.persona
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingHoncho = true) }
            val res = HonchoClient.fetchMemoryContext(url, p, tokens = 3000)
            res.onSuccess { mem ->
                val historySid = db.defaultSessionId(p)
                val added = withContext(Dispatchers.IO) { db.mergeHonchoMessages(p, mem.messages, historySid) }
                val list = withContext(Dispatchers.IO) { db.getSessions(p, _uiState.value.sessionSearch) }
                _uiState.update {
                    it.copy(
                        isSyncingHoncho = false,
                        sessions = list,
                        memorySummary = mem.summary.ifBlank { it.memorySummary },
                        statusToast = if (!silent) "Synced ($added new)" else null
                    )
                }
                if (_uiState.value.activeSessionId == historySid || added > 0) reloadActive()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSyncingHoncho = false,
                        statusToast = if (!silent) "Honcho sync failed: ${err.message}" else null
                    )
                }
            }
        }
    }

    fun stopGenerating() {
        val jid = activeJobId
        activeJobId = null
        activeJobSessionId = null
        activeJobPollJob?.cancel()
        activeJobPollJob = null
        sendJob?.cancel()
        sendJob = null
        clearPersistedJob()
        _uiState.update {
            it.copy(isSending = false, activeJobId = null, activeJobProgress = null)
        }
        if (!jid.isNullOrBlank()) {
            val baseUrl = _uiState.value.settings.cleanWorkerUrl()
            viewModelScope.launch(Dispatchers.IO) {
                EvaApiClient.stopChatJob(baseUrl, jid)
            }
        }
    }

    private fun persistActiveJob(jobId: String, sessionId: String, personaId: String) {
        appCtx.getSharedPreferences("eg_async_jobs", Context.MODE_PRIVATE).edit()
            .putString("active_job_id", jobId)
            .putString("active_job_session_id", sessionId)
            .putString("active_job_persona", personaId)
            .apply()
    }

    private fun clearPersistedJob() {
        appCtx.getSharedPreferences("eg_async_jobs", Context.MODE_PRIVATE).edit()
            .remove("active_job_id")
            .remove("active_job_session_id")
            .remove("active_job_persona")
            .apply()
    }

    private suspend fun resumePersistedJobIfAny() {
        val prefs = appCtx.getSharedPreferences("eg_async_jobs", Context.MODE_PRIVATE)
        val jid = prefs.getString("active_job_id", null)?.takeIf { it.isNotBlank() } ?: return
        val sid = prefs.getString("active_job_session_id", null).orEmpty()
        val pId = prefs.getString("active_job_persona", null).orEmpty()
        val baseUrl = _uiState.value.settings.cleanWorkerUrl().ifBlank {
            withContext(Dispatchers.IO) { SettingsStore(appCtx).current().cleanWorkerUrl() }
        }
        val targetSid = sid.ifBlank { _uiState.value.activeSessionId }
        if (baseUrl.isBlank() || targetSid.isBlank()) return
        val persona = Persona.fromId(pId.ifBlank { _uiState.value.persona.id })
        activeJobId = jid
        activeJobSessionId = targetSid
        _uiState.update {
            it.copy(isSending = true, activeJobId = jid, activeJobProgress = "Resuming background task...")
        }
        startJobPolling(baseUrl, jid, persona, targetSid)
    }

    private fun startJobPolling(baseUrl: String, jobId: String, persona: Persona, sid: String) {
        activeJobPollJob?.cancel()
        activeJobPollJob = viewModelScope.launch {
            var retryDelayMs = 2200L
            while (isActive) {
                val res = EvaApiClient.getChatJob(baseUrl, jobId)
                val job = res.getOrNull()
                if (job != null) {
                    retryDelayMs = 2200L
                    when (job.status) {
                        "running" -> {
                            _uiState.update {
                                it.copy(
                                    isSending = true,
                                    serverOnline = true,
                                    activeJobId = jobId,
                                    activeJobProgress = job.progress.ifBlank { "Working in background..." }
                                )
                            }
                        }
                        "done" -> {
                            val replyMsg = ChatMessage(
                                id = "job_${job.id}",
                                persona = persona.id,
                                role = "assistant",
                                text = job.reply.ifBlank { job.caption.orEmpty() },
                                imageUrl = job.imageUrl,
                                sessionId = sid
                            )
                            withContext(Dispatchers.IO) { db.insertMessage(replyMsg) }
                            clearPersistedJob()
                            activeJobId = null
                            activeJobSessionId = null
                            _uiState.update {
                                it.copy(
                                    isSending = false,
                                    serverOnline = true,
                                    activeJobId = null,
                                    activeJobProgress = null
                                )
                            }
                            reloadActive(refreshSessions = true)
                            if (!job.imageUrl.isNullOrBlank()) refreshGallery()
                            refreshApprovals()
                            break
                        }
                        "stopped" -> {
                            val stopMsg = ChatMessage(
                                id = "job_${job.id}",
                                persona = persona.id,
                                role = "assistant",
                                text = job.reply.ifBlank { "Task thambavla aahe (Stopped)." },
                                sessionId = sid
                            )
                            withContext(Dispatchers.IO) { db.insertMessage(stopMsg) }
                            clearPersistedJob()
                            activeJobId = null
                            activeJobSessionId = null
                            _uiState.update {
                                it.copy(isSending = false, serverOnline = true, activeJobId = null, activeJobProgress = null)
                            }
                            reloadActive(refreshSessions = true)
                            break
                        }
                        else -> {
                            val errMsg = ChatMessage(
                                id = "job_${job.id}",
                                persona = persona.id,
                                role = "assistant",
                                text = friendlyError(job.error ?: "Task failed"),
                                isError = true,
                                sessionId = sid
                            )
                            withContext(Dispatchers.IO) { db.insertMessage(errMsg) }
                            clearPersistedJob()
                            activeJobId = null
                            activeJobSessionId = null
                            _uiState.update {
                                it.copy(isSending = false, serverOnline = true, activeJobId = null, activeJobProgress = null)
                            }
                            reloadActive(refreshSessions = true)
                            break
                        }
                    }
                } else {
                    val errStr = res.exceptionOrNull()?.message.orEmpty()
                    if (errStr.contains("404")) {
                        clearPersistedJob()
                        activeJobId = null
                        activeJobSessionId = null
                        _uiState.update {
                            it.copy(isSending = false, activeJobId = null, activeJobProgress = null)
                        }
                        break
                    }
                    retryDelayMs = 3500L
                    _uiState.update {
                        it.copy(
                            isSending = true,
                            serverOnline = false,
                            activeJobProgress = "Reconnecting — VPS var kaam chalu aahe..."
                        )
                    }
                }
                delay(retryDelayMs)
            }
        }
    }

    fun sendMessage(rawText: String, retryFromErrorId: String? = null) {
        val st = _uiState.value
        val att = if (retryFromErrorId == null) st.attachment else null
        val displayMsg = rawText.trim().ifBlank { if (att?.fileName != null) "Analyze ${att.fileName}" else "" }
        if (displayMsg.isBlank() && att?.base64 == null) return

        val sid = st.activeSessionId.ifBlank { db.defaultSessionId(st.persona) }
        val apiMsg = if (!att?.textContent.isNullOrBlank()) {
            "$displayMsg\n\n[Attached file: ${att?.fileName}]\n${att?.textContent}"
        } else displayMsg
        val mode = if (st.imageGenMode) "image" else "chat"
        val userMsg = if (retryFromErrorId == null) {
            ChatMessage(
                persona = st.persona.id,
                role = "user",
                text = displayMsg,
                localImageB64 = att?.base64,
                sessionId = sid
            )
        } else null

        activeJobPollJob?.cancel()
        activeJobId = null
        activeJobSessionId = null
        clearPersistedJob()
        sendJob?.cancel()
        sendJob = viewModelScope.launch {
            val historyBefore = withContext(Dispatchers.IO) {
                if (retryFromErrorId != null) db.deleteMessage(retryFromErrorId)
                userMsg?.let { db.insertMessage(it) }
                db.saveSessionDraft(sid, "")
                db.getMessagesForSession(sid).filter { !it.isError }
            }
            _uiState.update {
                it.copy(
                    isSending = true,
                    activeJobId = null,
                    activeJobProgress = null,
                    attachment = null,
                    imageGenMode = false,
                    draftText = ""
                )
            }
            reloadActive(refreshSessions = true)

            try {
                val baseUrl = st.settings.cleanWorkerUrl()
                val resp = EvaApiClient.sendChat(
                    baseUrl = baseUrl,
                    persona = st.persona,
                    message = apiMsg,
                    history = historyBefore.dropLast(if (userMsg != null) 1 else 0),
                    imageB64 = att?.base64,
                    mime = att?.mime ?: "image/jpeg",
                    mode = mode,
                    sessionId = sid,
                    asyncMode = true,
                    waitSec = 4.5
                )
                if (resp.ok && resp.isAsync && !resp.jobId.isNullOrBlank()) {
                    val jid = resp.jobId
                    activeJobId = jid
                    activeJobSessionId = sid
                    persistActiveJob(jid, sid, st.persona.id)
                    _uiState.update {
                        it.copy(
                            isSending = true,
                            serverOnline = true,
                            activeJobId = jid,
                            activeJobProgress = resp.progress ?: "Working in background..."
                        )
                    }
                    startJobPolling(baseUrl, jid, st.persona, sid)
                } else if (resp.ok) {
                    val replyMsg = ChatMessage(
                        id = resp.jobId?.let { "job_$it" } ?: java.util.UUID.randomUUID().toString(),
                        persona = st.persona.id,
                        role = "assistant",
                        text = resp.reply.ifBlank { resp.caption.orEmpty() },
                        imageUrl = resp.imageUrl,
                        sessionId = sid
                    )
                    withContext(Dispatchers.IO) { db.insertMessage(replyMsg) }
                    _uiState.update {
                        it.copy(isSending = false, serverOnline = true, activeJobId = null, activeJobProgress = null)
                    }
                    reloadActive(refreshSessions = true)
                    if (!resp.imageUrl.isNullOrBlank()) refreshGallery()
                    refreshApprovals()
                } else {
                    val errMsg = ChatMessage(
                        persona = st.persona.id,
                        role = "assistant",
                        text = friendlyError(resp.error ?: "Server error"),
                        isError = true,
                        sessionId = sid
                    )
                    withContext(Dispatchers.IO) { db.insertMessage(errMsg) }
                    _uiState.update {
                        it.copy(isSending = false, serverOnline = false, activeJobId = null, activeJobProgress = null)
                    }
                    reloadActive()
                }
            } catch (e: CancellationException) {
                if (activeJobId == null) {
                    _uiState.update { it.copy(isSending = false, activeJobProgress = null) }
                }
            }
        }
    }

    private fun friendlyError(raw: String): String = when {
        raw.contains("reset", ignoreCase = true) || raw.contains("ECONNREFUSED", ignoreCase = true) ->
            "Connection reset — response yetana drop zala. Internet check karun punha try kar."
        raw.contains("timeout", ignoreCase = true) || raw.contains("UnknownHost", ignoreCase = true) ->
            "Request timeout / server reach hot nahiye — task server var purna zala asu shakto; aadhi check kar mag Retry kar."
        else -> raw
    }

    fun retryErrorMessage(errorMsg: ChatMessage) {
        val prevUser = _uiState.value.messages
            .takeWhile { it.id != errorMsg.id }
            .lastOrNull { it.role == "user" }
        if (prevUser != null) sendMessage(prevUser.text, retryFromErrorId = errorMsg.id)
    }

    fun editAndResend(msg: ChatMessage, newText: String) {
        val clean = newText.trim()
        val sid = _uiState.value.activeSessionId
        if (clean.isBlank() || sid.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.deleteMessagesFrom(sid, msg.id) }
            reloadActive()
            sendMessage(clean)
        }
    }

    fun regenerateFrom(assistantMsg: ChatMessage) {
        val sid = _uiState.value.activeSessionId
        val prevUser = _uiState.value.messages
            .takeWhile { it.id != assistantMsg.id }
            .lastOrNull { it.role == "user" } ?: return
        if (sid.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.deleteMessagesFrom(sid, assistantMsg.id) }
            reloadActive()
            sendMessage(prevUser.text, retryFromErrorId = assistantMsg.id)
        }
    }

    fun toggleTts(msg: ChatMessage) {
        if (playingTtsId.value == msg.id) { TtsAudioPlayer.stop(); return }
        val st = _uiState.value
        val voice = st.settings.voiceFor(st.persona)
        viewModelScope.launch {
            _uiState.update { it.copy(ttsLoadingId = msg.id) }
            val res = EvaApiClient.fetchTts(st.settings.cleanWorkerUrl(), cleanEvaText(msg.text), st.persona, voice)
            _uiState.update { it.copy(ttsLoadingId = null) }
            res.onSuccess { bytes ->
                TtsAudioPlayer.play(appCtx, msg.id, bytes) { err ->
                    _uiState.update { it.copy(statusToast = err) }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusToast = "TTS failed: ${err.message}") }
            }
        }
    }

    fun saveRemoteImage(url: String) {
        viewModelScope.launch {
            val res = EvaApiClient.downloadBytes(url)
            res.onSuccess { bytes ->
                val ok = withContext(Dispatchers.IO) { saveBytesToGallery(bytes, "Eva") }
                _uiState.update { it.copy(statusToast = if (ok) "Saved to Gallery (Pictures/Eva)" else "Save failed") }
            }.onFailure { err ->
                _uiState.update { it.copy(statusToast = "Download failed: ${err.message}") }
            }
        }
    }

    private fun saveBytesToGallery(bytes: ByteArray, prefix: String): Boolean = runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "${prefix}_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Eva")
        }
        val resolver = appCtx.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return false
        true
    }.getOrDefault(false)

    fun startWakeVoiceCall(target: Persona) {
        TtsAudioPlayer.stop()
        if (LiveKitVoiceManager.state.value.status != CallStatus.IDLE) {
            if (LiveKitVoiceManager.state.value.persona == target) return
            ScreenShareService.stop(appCtx)
            LiveKitVoiceManager.endCall(appCtx)
        }
        PersonaManager.set(appCtx, target)
        _uiState.update {
            it.copy(
                persona = target,
                isSending = false,
                sessionSearch = "",
                imageGenMode = false,
                attachment = null
            )
        }
        viewModelScope.launch {
            val (session, msgs, list, gallery) = withContext(Dispatchers.IO) {
                val s = db.getOrCreateLatestSession(target)
                Quad(
                    s,
                    db.getMessagesForSession(s.id),
                    db.getSessions(target, ""),
                    db.getGeneratedImages(target)
                )
            }
            _uiState.update {
                it.copy(
                    persona = target,
                    activeSessionId = session.id,
                    activeSessionTitle = session.title,
                    draftText = session.draftText,
                    messages = msgs,
                    sessions = list,
                    galleryItems = gallery
                )
            }
            LiveKitVoiceManager.startCall(appCtx, target, session.id, msgs, null)
        }
    }

    fun startVoiceCall(persona: Persona = _uiState.value.persona, pendingVisionB64: String? = null) {
        val sid = _uiState.value.activeSessionId.ifBlank { db.defaultSessionId(persona) }
        viewModelScope.launch {
            val hist = withContext(Dispatchers.IO) { db.getMessagesForSession(sid) }
            LiveKitVoiceManager.startCall(appCtx, persona, sid, hist, pendingVisionB64)
        }
    }

    fun sendVoiceCallText(text: String) { LiveKitVoiceManager.sendUserText(text) }

    fun setLiveVoice(voice: String) {
        LiveKitVoiceManager.setVoice(voice)
        viewModelScope.launch {
            val updated = _uiState.value.settings.copy(evaVoice = voice)
            settingsStore.update(updated)
        }
    }

    fun sendCallVisionBitmap(bitmap: Bitmap, quiet: Boolean = true) {
        viewModelScope.launch {
            val (_, b64) = withContext(Dispatchers.Default) {
                ImageUtils.bitmapToJpegBase64(bitmap, maxDim = 960, quality = 70)
            }
            LiveKitVoiceManager.sendVision(b64, mode = "camera", quiet = quiet)
        }
    }

    fun clearCurrentChat() {
        val sid = _uiState.value.activeSessionId
        viewModelScope.launch {
            if (sid.isNotBlank()) withContext(Dispatchers.IO) { db.clearSession(sid) }
            reloadActive(refreshSessions = true)
            refreshGallery()
            _uiState.update { it.copy(statusToast = "Current chat cleared") }
        }
    }

    fun refreshMcpServers(refreshRemote: Boolean = false) {
        val url = _uiState.value.settings.cleanWorkerUrl()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMcp = true) }
            val res = McpApiClient.fetchServers(url, refresh = refreshRemote)
            res.onSuccess { list ->
                _uiState.update { it.copy(isLoadingMcp = false, mcpServers = list) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoadingMcp = false, statusToast = if (refreshRemote) "MCP load failed: ${err.message}" else null) }
            }
        }
    }

    fun toggleMcpServer(id: String, enabled: Boolean) {
        val url = _uiState.value.settings.cleanWorkerUrl()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMcp = true) }
            McpApiClient.toggleServer(url, id, enabled)
            refreshMcpServers(false)
        }
    }

    fun refreshSingleMcpServer(id: String) {
        val url = _uiState.value.settings.cleanWorkerUrl()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMcp = true) }
            McpApiClient.refreshServer(url, id)
            refreshMcpServers(false)
        }
    }

    fun saveMcpServer(
        id: String,
        name: String,
        serverUrl: String,
        hdrName: String,
        hdrVal: String,
        policy: String,
        enabled: Boolean
    ) {
        val baseUrl = _uiState.value.settings.cleanWorkerUrl()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMcp = true) }
            val res = McpApiClient.upsertServer(baseUrl, id, name, serverUrl, hdrName, hdrVal, policy, enabled)
            res.onSuccess {
                _uiState.update { it.copy(statusToast = "Connector saved & tested") }
                refreshMcpServers(false)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoadingMcp = false, statusToast = "Save failed: ${err.message}") }
            }
        }
    }

    fun deleteMcpServer(id: String) {
        val url = _uiState.value.settings.cleanWorkerUrl()
        viewModelScope.launch {
            McpApiClient.deleteServer(url, id)
            refreshMcpServers(false)
        }
    }

    fun refreshApprovals() {
        val url = _uiState.value.settings.cleanWorkerUrl()
        viewModelScope.launch {
            McpApiClient.fetchApprovals(url).onSuccess { list ->
                _uiState.update { it.copy(pendingApprovals = list) }
            }
        }
    }

    fun decideApproval(id: String, decision: String) {
        val url = _uiState.value.settings.cleanWorkerUrl()
        val item = _uiState.value.pendingApprovals.firstOrNull { it.id == id }
        viewModelScope.launch {
            _uiState.update { it.copy(decidingApprovalId = id) }
            val res = McpApiClient.decideApproval(url, id, decision)
            _uiState.update { it.copy(decidingApprovalId = null) }
            res.onSuccess { out ->
                val label = if (decision == "approve") "Approved" else "Rejected"
                _uiState.update { it.copy(statusToast = "$label: ${item?.toolName ?: id}") }
                if (decision == "approve" && item != null) {
                    val sid = _uiState.value.activeSessionId
                    if (sid.isNotBlank()) {
                        val msg = ChatMessage(
                            persona = _uiState.value.persona.id,
                            role = "assistant",
                            text = "**${item.connectorName} → `${item.toolName}`**\n\n${out.take(1200)}",
                            sessionId = sid,
                            source = "mcp"
                        )
                        withContext(Dispatchers.IO) { db.insertMessage(msg) }
                        reloadActive(refreshSessions = true)
                    }
                }
                refreshApprovals()
                refreshActionLogs()
            }.onFailure { err ->
                _uiState.update { it.copy(statusToast = "Approval error: ${err.message}") }
                refreshApprovals()
            }
        }
    }

    fun refreshActionLogs() {
        val url = _uiState.value.settings.cleanWorkerUrl()
        viewModelScope.launch {
            McpApiClient.fetchActionLogs(url, 60).onSuccess { list ->
                _uiState.update { it.copy(actionLogs = list) }
            }
        }
    }

    fun saveSettings(updated: AppSettings) {
        viewModelScope.launch {
            settingsStore.update(updated)
            _uiState.update { it.copy(settings = updated, statusToast = "Settings saved") }
            checkServerHealth()
        }
    }
}
