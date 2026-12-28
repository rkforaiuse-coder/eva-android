package com.rushikesh.eva.ui

import android.Manifest
import com.rushikesh.eva.config.PersonaManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rushikesh.eva.assistant.PendingScreenContext
import com.rushikesh.eva.config.DefaultPersona
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.voice.CallStatus
import com.rushikesh.eva.voice.LiveKitVoiceManager
import com.rushikesh.eva.phone.PhoneRelayService
import com.rushikesh.eva.phone.EvaFloatingTabOverlay
import com.rushikesh.eva.voice.ScreenShareService

class MainActivity : FragmentActivity() {
    private val vm: MainViewModel by viewModels()
    private var showSettings by mutableStateOf(false)
    private var showCallScreen by mutableStateOf(false)
    private var lockedCallMode by mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.rushikesh.eva.network.EgAuth.initCoil(applicationContext)
        PersonaManager.init(this)
        val oledBg = AndroidColor.parseColor("#131314")
        window.statusBarColor = oledBg
        window.navigationBarColor = oledBg

        requestRuntimePermissions()
        if (PhoneRelayService.isBridgeEnabled(this)) PhoneRelayService.start(this)
        if (com.rushikesh.eva.voice.WakeWordService.isEnabled(this) && com.rushikesh.eva.voice.WakeWordModelManager.isModelReady(this)) {
            com.rushikesh.eva.voice.WakeWordService.start(this)
        }
        handleLaunchIntent(intent)

        setContent {
            val uiState by vm.uiState.collectAsState()
            val callState by vm.callState.collectAsState()
            val playingTtsId by vm.playingTtsId.collectAsState()

            LaunchedEffect(uiState.statusToast) {
                uiState.statusToast?.let {
                    Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show()
                    vm.clearToast()
                }
            }

            LaunchedEffect(callState.status) {
                if (callState.status == CallStatus.IDLE) {
                    showCallScreen = false
                    ScreenShareService.stop(this@MainActivity)
                    if (lockedCallMode) {
                        lockedCallMode = false
                        setShowWhenLocked(false)
                        setTurnScreenOn(false)
                        val km = getSystemService(android.app.KeyguardManager::class.java)
                        if (km?.isKeyguardLocked == true) {
                            moveTaskToBack(true)
                        }
                    }
                }
            }

            EvaTheme(persona = uiState.persona) {
                when {
                    showCallScreen && callState.status != CallStatus.IDLE -> VoiceCallScreen(
                        callState = callState,
                        onToggleMute = { LiveKitVoiceManager.toggleMute() },
                        onToggleSleep = { LiveKitVoiceManager.toggleSleep() },
                        onInterrupt = { LiveKitVoiceManager.interruptAi() },
                        onToggleEchoGuard = { LiveKitVoiceManager.toggleEchoGuard() },
                        onToggleMicMode = { LiveKitVoiceManager.toggleMicMode() },
                        onSelectVoice = { vm.setLiveVoice(it) },
                        onCycleAudioRoute = { LiveKitVoiceManager.cycleAudioRoute(this@MainActivity) },
                        onSendText = { vm.sendVoiceCallText(it) },
                        onSendVision = { bmp, quiet -> vm.sendCallVisionBitmap(bmp, quiet) },
                        onMinimize = { showCallScreen = false },
                        onEndCall = {
                            ScreenShareService.stop(this@MainActivity)
                            LiveKitVoiceManager.endCall(this@MainActivity)
                            showCallScreen = false
                        },
                        onRetryCall = { vm.startVoiceCall(uiState.persona) },
                        pendingApprovals = uiState.pendingApprovals,
                        decidingApprovalId = uiState.decidingApprovalId,
                        onApproveAction = { vm.decideApproval(it, "approve") },
                        onRejectAction = { vm.decideApproval(it, "reject") }
                    )

                    showSettings -> SettingsScreen(
                        uiState = uiState,
                        onBack = { showSettings = false },
                        onSave = { vm.saveSettings(it) },
                        onCheckHealth = { vm.checkServerHealth() },
                        onClearChat = { vm.clearCurrentChat() }
                    )

                    else -> ChatScreen(
                        uiState = uiState,
                        callState = callState,
                        playingTtsId = playingTtsId,
                        onNewSession = { vm.startNewSession() },
                        onSelectSession = { vm.selectSession(it) },
                        onSearchSessions = { vm.updateSessionSearch(it) },
                        onRenameSession = { sid, title -> vm.renameSession(sid, title) },
                        onTogglePinSession = { sid, pinned -> vm.togglePinSession(sid, pinned) },
                        onDeleteSession = { vm.deleteSession(it) },
                        onDraftChange = { vm.saveDraft(it) },
                        onSend = { vm.sendMessage(it) },
                        onStopGenerating = { vm.stopGenerating() },
                        onRetry = { vm.retryErrorMessage(it) },
                        onEditAndResend = { msg, txt -> vm.editAndResend(msg, txt) },
                        onRegenerate = { vm.regenerateFrom(it) },
                        onToggleTts = { vm.toggleTts(it) },
                        onAttachBitmap = { vm.attachBitmap(it) },
                        onAttachAnyUri = { vm.attachAnyUri(it) },
                        onClearAttachment = { vm.clearAttachment() },
                        onToggleImageGen = { vm.toggleImageGenMode() },
                        onSaveImage = { vm.saveRemoteImage(it) },
                        onSyncHoncho = { vm.syncHonchoNow() },
                        onRefreshGallery = { vm.refreshGallery() },
                        onRefreshMemory = { vm.refreshMemory() },
                        onCheckHealth = { vm.checkServerHealth() },
                        onStartVoiceCall = {
                            vm.startVoiceCall(uiState.persona)
                            showCallScreen = true
                        },
                        onOpenCallScreen = { showCallScreen = true },
                        onEndCall = {
                            ScreenShareService.stop(this@MainActivity)
                            LiveKitVoiceManager.endCall(this@MainActivity)
                            showCallScreen = false
                        },
                        onOpenSettings = { showSettings = true },
                        onRefreshMcp = { vm.refreshMcpServers(it) },
                        onToggleMcp = { id, en -> vm.toggleMcpServer(id, en) },
                        onRefreshOneMcp = { vm.refreshSingleMcpServer(it) },
                        onSaveMcp = { id, name, url, hn, hv, pol, en -> vm.saveMcpServer(id, name, url, hn, hv, pol, en) },
                        onDeleteMcp = { vm.deleteMcpServer(it) },
                        onApproveAction = { vm.decideApproval(it, "approve") },
                        onRejectAction = { vm.decideApproval(it, "reject") },
                        onRefreshActionLogs = { vm.refreshActionLogs() },
                        onSwitchPersona = { vm.switchPersona(it) }
                    )
                }
            }
        }
    }

    private var locationPromptedOnce = false

    private fun requestLocationPermissionOnceIfNeeded() {
        if (locationPromptedOnce) return
        val prefs = getSharedPreferences("eva_runtime_prefs", MODE_PRIVATE)
        if (prefs.getBoolean("loc_prompted_v34", false)) {
            locationPromptedOnce = true
            return
        }
        val fine = androidx.core.content.ContextCompat.checkSelfPermission(
            this, android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val coarse = androidx.core.content.ContextCompat.checkSelfPermission(
            this, android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        locationPromptedOnce = true
        if (!fine && !coarse) {
            prefs.edit().putBoolean("loc_prompted_v34", true).apply()
            androidx.core.app.ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                9101
            )
        }
    }

    override fun onStart() {
        super.onStart()
        EvaFloatingTabOverlay.hide(this)
        requestLocationPermissionOnceIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        vm.onAppResumed()
    }

    override fun onStop() {
        super.onStop()
        val liveOrSharing = ScreenShareService.isSharing.value ||
            LiveKitVoiceManager.state.value.status == CallStatus.CONNECTED
        if (!isChangingConfigurations && liveOrSharing) {
            EvaFloatingTabOverlay.show(applicationContext)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra("wake_call", false)) {
            intent.removeExtra("wake_call")
            intent.removeExtra("start_call")
            val pId = intent.getStringExtra("wake_persona").orEmpty()
            intent.removeExtra("wake_persona")
            val target = Persona.fromId(pId.ifBlank { PersonaManager.active.id })
            val km = getSystemService(android.app.KeyguardManager::class.java)
            if (km?.isKeyguardLocked == true) {
                lockedCallMode = true
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            }
            vm.startWakeVoiceCall(target)
            showCallScreen = true
            return
        }
        if (intent.getBooleanExtra("start_call", false)) {
            intent.removeExtra("start_call")
            val visionB64 = PendingScreenContext.consumeVisionImage()
            vm.startVoiceCall(PersonaManager.active, pendingVisionB64 = visionB64)
            showCallScreen = true
        }
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        permissionLauncher.launch(perms.toTypedArray())
    }
}
