package com.rushikesh.eva.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

object TtsAudioPlayer {
    private var player: MediaPlayer? = null
    private val _playingId = MutableStateFlow<String?>(null)
    val playingId: StateFlow<String?> = _playingId.asStateFlow()

    @Synchronized
    fun play(context: Context, messageId: String, bytes: ByteArray, onError: (String) -> Unit = {}) {
        stop()
        try {
            val file = File(context.cacheDir, "eva_tts_current.wav").apply { writeBytes(bytes) }
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener { stop() }
                setOnErrorListener { _, what, extra ->
                    stop()
                    onError("Audio playback error ($what/$extra)")
                    true
                }
                prepare()
                start()
            }
            player = mp
            _playingId.value = messageId
        } catch (e: Exception) {
            stop()
            onError(e.message ?: "Failed to play TTS audio")
        }
    }

    @Synchronized
    fun stop() {
        runCatching {
            player?.let {
                if (it.isPlaying) it.stop()
                it.reset()
                it.release()
            }
        }
        player = null
        _playingId.value = null
    }
}
