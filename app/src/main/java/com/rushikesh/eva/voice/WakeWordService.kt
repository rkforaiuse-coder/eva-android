package com.rushikesh.eva.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.gson.JsonParser
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.vosk.Model
import org.vosk.Recognizer
import kotlin.math.sqrt

data class WakeWordState(
    val running: Boolean = false,
    val listening: Boolean = false,
    val pausedForCall: Boolean = false,
    val statusText: String = "Off",
    val lastTrigger: String = ""
)

class WakeWordService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listenJob: Job? = null
    private var partialWakeLock: PowerManager.WakeLock? = null
    private var voskModel: Model? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            setEnabledFlag(this, false)
            stopSelf()
            return START_NOT_STICKY
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _state.update { it.copy(running = false, listening = false, statusText = "Mic permission required") }
            stopSelf()
            return START_NOT_STICKY
        }

        val modelDir = WakeWordModelManager.findModelDir(this)
        if (modelDir == null) {
            _state.update { it.copy(running = false, listening = false, statusText = "Download offline model first") }
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundSafe("Listening for \"Hey Guru\" / \"Hey Eva\"")
        acquirePartialWakeLock()
        _state.update { it.copy(running = true, statusText = "Loading offline wake engine...") }

        if (listenJob == null || listenJob?.isActive != true) {
            listenJob = scope.launch { runWakeLoop(modelDir.absolutePath) }
        }
        return START_STICKY
    }

    private fun startForegroundSafe(subtitle: String) {
        ensureChannels()
        val notif = buildForegroundNotification(subtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } catch (_: SecurityException) {
                startForeground(NOTIF_ID, notif)
            }
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun ensureChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "E.G. Wake Word (Hey Guru / Hey Eva)", NotificationManager.IMPORTANCE_LOW)
            )
        }
        if (nm.getNotificationChannel(WAKE_CALL_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(WAKE_CALL_CHANNEL_ID, "E.G. Hands-Free Wake Call", NotificationManager.IMPORTANCE_HIGH).apply {
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setSound(null, null)
                }
            )
        }
    }

    private fun buildForegroundNotification(subtitle: String): Notification {
        val openPi = PendingIntent.getActivity(
            this, 31, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 32, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
            .setColor(0xFF38BDF8.toInt())
            .setLargeIcon(com.rushikesh.eva.phone.NotificationBranding.logoBitmap(applicationContext))
            .setContentTitle("E.G. Wake Word Active")
            .setContentText(subtitle)
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_media_pause, "Pause Wake", stopPi)
            .build()
    }

    private fun updateNotif(subtitle: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildForegroundNotification(subtitle))
    }

    private fun acquirePartialWakeLock() {
        if (partialWakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        partialWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "EG:WakeWordLock").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releasePartialWakeLock() {
        runCatching {
            if (partialWakeLock?.isHeld == true) partialWakeLock?.release()
        }
        partialWakeLock = null
    }

    private fun isAudioBusy(): Boolean {
        if (LiveKitVoiceManager.state.value.status != CallStatus.IDLE) return true
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val mode = am?.mode ?: AudioManager.MODE_NORMAL
        return mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_RINGTONE
    }

    @SuppressLint("MissingPermission")
    private suspend fun runWakeLoop(modelPath: String) {
        val model = try {
            voskModel ?: Model(modelPath).also { voskModel = it }
        } catch (e: Exception) {
            _state.update { it.copy(running = false, listening = false, statusText = "Model load failed: ${e.message}") }
            stopSelf()
            return
        }

        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val chunk = ShortArray(1600) // 100ms @ 16kHz
        var lastTriggerMs = 0L

        while (scope.isActive) {
            if (isAudioBusy()) {
                if (!_state.value.pausedForCall) {
                    _state.update { it.copy(listening = false, pausedForCall = true, statusText = "Paused during call") }
                    updateNotif("Paused while call is active")
                }
                delay(700)
                continue
            }

            var recorder: AudioRecord? = null
            var recognizer: Recognizer? = null
            try {
                val rec = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                recorder = rec
                if (rec.state != AudioRecord.STATE_INITIALIZED) {
                    rec.release()
                    recorder = null
                    _state.update { it.copy(listening = false, statusText = "Mic busy — retrying...") }
                    delay(2000)
                    continue
                }

                val recog = Recognizer(model, sampleRate.toFloat(), WAKE_GRAMMAR_JSON)
                recognizer = recog
                rec.startRecording()
                _state.update {
                    it.copy(
                        running = true,
                        listening = true,
                        pausedForCall = false,
                        statusText = "Listening: \"Hey Guru\" / \"Hey Eva\""
                    )
                }
                updateNotif("Listening for \"Hey Guru\" / \"Hey Eva\"")

                var lastVoiceMs = 0L
                var recognizerHasAudio = false

                while (scope.isActive) {
                    if (isAudioBusy()) break
                    val read = rec.read(chunk, 0, chunk.size)
                    if (read <= 0) {
                        delay(50)
                        continue
                    }

                    // RMS Energy Gate: skip Vosk inference during silence to save battery
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val v = chunk[i].toDouble()
                        sumSq += v * v
                    }
                    val rms = sqrt(sumSq / read)
                    val now = System.currentTimeMillis()
                    if (rms >= 240.0) {
                        lastVoiceMs = now
                    }

                    if (now - lastVoiceMs <= 2600L) {
                        recognizerHasAudio = true
                        val isFinal = recog.acceptWaveForm(chunk, read)
                        val jsonStr = if (isFinal) recog.result else recog.partialResult
                        val heard = extractHeardText(jsonStr)
                        val matched = matchWakePersona(heard)
                        if (matched != null && (now - lastTriggerMs) > 5000L) {
                            lastTriggerMs = now
                            _state.update {
                                it.copy(
                                    listening = false,
                                    pausedForCall = true,
                                    lastTrigger = "${matched.displayName} (${heard})",
                                    statusText = "Woke ${matched.displayName}! Starting call..."
                                )
                            }
                            // Release mic BEFORE launching LiveKit call so audio handoff is clean
                            runCatching { rec.stop() }
                            runCatching { rec.release() }
                            recorder = null
                            runCatching { recog.close() }
                            recognizer = null

                            triggerHandsFreeCall(matched)
                            delay(3500) // allow LiveKit to transition out of IDLE
                            break
                        }
                    } else if (recognizerHasAudio) {
                        recog.reset()
                        recognizerHasAudio = false
                    }
                }
            } catch (e: Exception) {
                _state.update { it.copy(listening = false, statusText = "Wake mic retry: ${e.javaClass.simpleName}") }
                delay(2000)
            } finally {
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                runCatching { recognizer?.close() }
            }
            delay(600)
        }
    }

    private fun extractHeardText(jsonStr: String?): String {
        if (jsonStr.isNullOrBlank()) return ""
        return runCatching {
            val obj = JsonParser.parseString(jsonStr).asJsonObject
            (obj.get("text")?.asString ?: obj.get("partial")?.asString ?: "").trim().lowercase()
        }.getOrDefault("")
    }

    private fun matchWakePersona(text: String): Persona? {
        if (text.isBlank()) return null
        val t = " $text "
        return when {
            t.contains(" hey guru ") || t.contains(" ok guru ") || t.contains(" okay guru ") -> Persona.GURU
            t.contains(" hey eva ") || t.contains(" ok eva ") || t.contains(" okay eva ") ||
                t.contains(" hey iva ") || t.contains(" hey eba ") -> Persona.EVA
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun triggerHandsFreeCall(persona: Persona) {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val screenWl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "EG:WakeScreenLock"
            )
            screenWl.acquire(4500L)
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("start_call", true)
            putExtra("wake_call", true)
            putExtra("wake_persona", persona.id)
        }

        val fullScreenPi = PendingIntent.getActivity(
            this,
            3901,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val wakeNotif = NotificationCompat.Builder(this, WAKE_CALL_CHANNEL_ID)
            .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
            .setColor(0xFF38BDF8.toInt())
            .setContentTitle("Waking ${persona.displayName}...")
            .setContentText("Starting hands-free voice call")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setTimeoutAfter(4500L)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .build()
        nm.notify(WAKE_CALL_NOTIF_ID, wakeNotif)

        runCatching { startActivity(launchIntent) }
    }

    override fun onDestroy() {
        listenJob?.cancel()
        scope.cancel()
        runCatching { voskModel?.close() }
        voskModel = null
        releasePartialWakeLock()
        _state.update { WakeWordState(running = false, listening = false, statusText = "Off") }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "eva_wake_word"
        private const val WAKE_CALL_CHANNEL_ID = "eva_wake_call"
        private const val NOTIF_ID = 3201
        private const val WAKE_CALL_NOTIF_ID = 3202
        private const val PREFS = "eg_wake_prefs"
        private const val KEY_ENABLED = "wake_enabled"
        const val ACTION_START = "com.rushikesh.eva.voice.WAKE_START"
        const val ACTION_STOP = "com.rushikesh.eva.voice.WAKE_STOP"

        private const val WAKE_GRAMMAR_JSON =
            """["hey guru", "ok guru", "okay guru", "hey eva", "ok eva", "okay eva", "hey iva", "hey eba", "[unk]"]"""

        private val _state = MutableStateFlow(WakeWordState())
        val state: StateFlow<WakeWordState> = _state.asStateFlow()

        fun isEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

        private fun setEnabledFlag(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
        }

        fun setEnabled(context: Context, enabled: Boolean) {
            setEnabledFlag(context, enabled)
            if (enabled) start(context) else stop(context)
        }

        fun start(context: Context) {
            val i = Intent(context.applicationContext, WakeWordService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context.applicationContext, i) }
        }

        fun stop(context: Context) {
            val i = Intent(context.applicationContext, WakeWordService::class.java).setAction(ACTION_STOP)
            runCatching { context.applicationContext.startService(i) }
        }
    }
}
