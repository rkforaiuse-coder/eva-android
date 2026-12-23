package com.rushikesh.eva.assistant

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

object PendingScreenContext {
    @Volatile
    private var visionB64: String? = null

    fun setVisionImage(b64: String?) {
        visionB64 = b64
    }

    fun consumeVisionImage(): String? {
        val current = visionB64
        visionB64 = null
        return current
    }
}

class EvaVoiceInteractionService : VoiceInteractionService()

class EvaVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = EvaVoiceInteractionSession(this)
}

class EvaRecognitionService : RecognitionService() {
    override fun onStartListening(intent: Intent?, callback: Callback?) {
        callback?.error(SpeechRecognizer.ERROR_CLIENT)
    }

    override fun onCancel(callback: Callback?) = Unit
    override fun onStopListening(callback: Callback?) = Unit
}
