package com.rushikesh.eva.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.rushikesh.eva.audio.TtsAudioPlayer
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.data.ImageUtils
import com.rushikesh.eva.ui.MainActivity

class EvaVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    private val owner = ComposeSessionOwner()

    private var screenshot by mutableStateOf<Bitmap?>(null)
    private var screenshotB64 by mutableStateOf<String?>(null)
    private var screenText by mutableStateOf("")
    private var screenUrl by mutableStateOf("")

    override fun onCreateContentView(): View {
        window?.window?.let { win ->
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            win.decorView.setViewTreeLifecycleOwner(owner)
            win.decorView.setViewTreeViewModelStoreOwner(owner)
            win.decorView.setViewTreeSavedStateRegistryOwner(owner)
        }
        return ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                AssistantOverlayUi(
                    screenshot = screenshot,
                    screenshotB64 = screenshotB64,
                    screenText = screenText,
                    screenUrl = screenUrl,
                    onDismiss = { hide() },
                    onOpenFullApp = { persona ->
                        openMainApp(persona, startCall = false, visionB64 = null)
                    },
                    onStartLiveCallWithScreen = { persona, visionB64 ->
                        openMainApp(persona, startCall = true, visionB64 = visionB64)
                    }
                )
            }
        }
    }

    private fun openMainApp(persona: Persona, startCall: Boolean, visionB64: String?) {
        PendingScreenContext.setVisionImage(visionB64)
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("persona", persona.id)
            putExtra("start_call", startCall)
        }
        runCatching { startAssistantActivity(intent) }.onFailure {
            runCatching { context.startActivity(intent) }
        }
        hide()
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        owner.resume()
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        if (screenshot == null) return
        val (scaled, b64) = ImageUtils.bitmapToJpegBase64(screenshot, maxDim = 1280, quality = 75)
        this.screenshot = scaled
        this.screenshotB64 = b64
    }

    override fun onHandleAssist(state: AssistState) {
        state.assistStructure?.let { screenText = ScreenParser.parse(it) }
        state.assistContent?.webUri?.let { screenUrl = it.toString() }
    }

    override fun onHide() {
        screenshot = null
        screenshotB64 = null
        screenText = ""
        screenUrl = ""
        TtsAudioPlayer.stop()
        owner.pause()
        super.onHide()
    }

    override fun onDestroy() {
        TtsAudioPlayer.stop()
        owner.destroy()
        super.onDestroy()
    }
}
