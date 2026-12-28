package com.rushikesh.eva.voice

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Base64
import androidx.core.app.NotificationCompat
import com.rushikesh.eva.data.ImageUtils
import com.rushikesh.eva.phone.EvaAccessibilityService
import com.rushikesh.eva.phone.PhoneSafetyGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

class ScreenShareService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null
    private var audioJob: Job? = null
    private var handlerThread: HandlerThread? = null
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var audioRecord: AudioRecord? = null
    private var capW = 0
    private var capH = 0
    @Volatile private var stopped = false
    @Volatile private var audioInitAttempted = false
    @Volatile private var audioUnavailableReason = ""

    // Proactive screen-change & stuck detection state (active when Vid is OFF & Guide is ON)
    private var prevSig: IntArray? = null
    private var lastStablePkg: String = ""
    private var pendingChange = false
    private var changeStartTs = 0L
    private var lastTriggerTs = 0L
    private var lastFrameSentTs = 0L
    private var stuckCount = 0

    // Dedicated Vid Watch Mode rolling chunk collector (5.5s audio + up to 3 keyframes)
    private val watchLock = Any()
    private val watchFrames = mutableListOf<Pair<String, String>>()
    private val watchPcm = ByteArrayOutputStream()
    private var watchChunkStartTs = 0L
    private var watchLastPkg = ""
    private var watchChunksSent = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }

        if (resultCode != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()
        startCapture(resultCode, data)
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val brand = runCatching { applicationInfo.loadLabel(packageManager).toString() }
            .getOrDefault("Eva")
            .ifBlank { "Eva" }
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "$brand Screen Share",
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
                .setColor(0xFF38BDF8.toInt())
                .setLargeIcon(com.rushikesh.eva.phone.NotificationBranding.logoBitmap(applicationContext))
            .setContentTitle("$brand Live Screen Share")
            .setContentText("Sharing your screen with $brand")
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        stopCapture()
        stopped = false
        activeInstance = this
        audioInitAttempted = false
        audioUnavailableReason = ""
        prevSig = null
        lastStablePkg = ""
        pendingChange = false
        changeStartTs = 0L
        lastTriggerTs = 0L
        lastFrameSentTs = 0L
        stuckCount = 0
        watchChunksSent = 0
        synchronized(watchLock) {
            watchFrames.clear()
            watchPcm.reset()
            watchChunkStartTs = System.currentTimeMillis()
            watchLastPkg = ""
        }
        _guideEnabled.value = true
        _isVideoWatchMode.value = false
        _watchStatus.value = ""

        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = mgr.getMediaProjection(resultCode, data) ?: run {
            stopSelf()
            return
        }
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                if (!stopped) {
                    stopCapture()
                    stopSelf()
                }
            }
        }, Handler(Looper.getMainLooper()))

        val dm = resources.displayMetrics
        val maxSrc = maxOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(1)
        val scale = minOf(1f, 1024f / maxSrc)
        capW = ((dm.widthPixels * scale).toInt() and 1.inv()).coerceAtLeast(2)
        capH = ((dm.heightPixels * scale).toInt() and 1.inv()).coerceAtLeast(2)

        val thread = HandlerThread("EvaScreenCapture").apply { start() }
        handlerThread = thread
        val reader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        virtualDisplay = mp.createVirtualDisplay(
            "EvaScreen",
            capW,
            capH,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            Handler(thread.looper)
        )

        _isSharing.value = true
        captureJob = scope.launch {
            var wasVidOn = false
            while (isActive && !stopped) {
                val vidOn = _isVideoWatchMode.value
                if (vidOn && !wasVidOn) {
                    synchronized(watchLock) {
                        watchFrames.clear()
                        watchPcm.reset()
                        watchChunkStartTs = System.currentTimeMillis()
                    }
                    _watchStatus.value = "Vid • Live"
                } else if (!vidOn && wasVidOn) {
                    runCatching { maybeFlushWatchChunk(force = true) }
                }
                wasVidOn = vidOn

                if (LiveKitVoiceManager.state.value.status == CallStatus.CONNECTED) {
                    runCatching { grabAndSendFrame() }
                    if (vidOn) {
                        ensureAudioCaptureLoop()
                        runCatching { maybeFlushWatchChunk(force = false) }
                    }
                }
                delay(800L)
            }
        }
    }

    internal fun flushNowAsync() {
        if (stopped || !_isVideoWatchMode.value) return
        scope.launch {
            runCatching { maybeFlushWatchChunk(force = true) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun ensureAudioCaptureLoop() {
        if (audioInitAttempted || stopped) return
        val mp = projection ?: return
        audioInitAttempted = true
        try {
            val sampleRate = 16000
            val captureCfg = AudioPlaybackCaptureConfiguration.Builder(mp)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .excludeUid(Process.myUid())
                .build()
            val fmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)
            val ar = AudioRecord.Builder()
                .setAudioFormat(fmt)
                .setBufferSizeInBytes(maxOf(minBuf * 2, sampleRate * 2))
                .setAudioPlaybackCaptureConfig(captureCfg)
                .build()
            if (ar.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { ar.release() }
                audioUnavailableReason = "unsupported"
                _watchStatus.value = "Vid • Visual only"
                return
            }
            audioRecord = ar
            ar.startRecording()
            audioJob = scope.launch(Dispatchers.IO) {
                val buf = ByteArray(3200)
                while (isActive && !stopped) {
                    val read = runCatching { ar.read(buf, 0, buf.size) }.getOrDefault(-1)
                    if (read > 0) {
                        if (_isVideoWatchMode.value &&
                            LiveKitVoiceManager.state.value.status == CallStatus.CONNECTED
                        ) {
                            val curPkg = runCatching { EvaAccessibilityService.instance?.getCurrentPackage().orEmpty() }.getOrDefault("")
                            val skip = (curPkg == packageName) || (curPkg.isNotBlank() && PhoneSafetyGate.isPackageBlocked(curPkg))
                            if (!skip) {
                                synchronized(watchLock) {
                                    if (watchPcm.size() < 16000 * 2 * 10) {
                                        watchPcm.write(buf, 0, read)
                                    }
                                }
                            }
                        }
                    } else if (read < 0) {
                        break
                    }
                }
            }
        } catch (_: Throwable) {
            audioUnavailableReason = "unsupported"
            _watchStatus.value = "Vid • Visual only"
        }
    }

    private fun pcmBytesToWavAndRms(pcm: ByteArray): Pair<ByteArray, Double> {
        val sampleCount = pcm.size / 2
        if (sampleCount <= 0) return ByteArray(0) to 0.0
        var sumSq = 0.0
        val bbIn = ByteBuffer.wrap(pcm, 0, sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        while (bbIn.hasRemaining()) {
            val s = bbIn.short.toDouble()
            sumSq += s * s
        }
        val rms = sqrt(sumSq / sampleCount)
        val dataLen = sampleCount * 2
        val totalLen = 44 + dataLen
        val out = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray(Charsets.US_ASCII))
        out.putInt(36 + dataLen)
        out.put("WAVE".toByteArray(Charsets.US_ASCII))
        out.put("fmt ".toByteArray(Charsets.US_ASCII))
        out.putInt(16)
        out.putShort(1.toShort())
        out.putShort(1.toShort())
        out.putInt(16000)
        out.putInt(32000)
        out.putShort(2.toShort())
        out.putShort(16.toShort())
        out.put("data".toByteArray(Charsets.US_ASCII))
        out.putInt(dataLen)
        out.put(pcm, 0, dataLen)
        return out.array() to rms
    }

    private fun maybeFlushWatchChunk(force: Boolean) {
        val now = System.currentTimeMillis()
        var framesToSend: List<Pair<String, String>> = emptyList()
        var pcmToSend = ByteArray(0)
        var chunkSec = 5.5f
        var pkg = ""
        synchronized(watchLock) {
            if (watchChunkStartTs == 0L) watchChunkStartTs = now
            val elapsed = now - watchChunkStartTs
            val minWait = if (force) 1200L else WATCH_CHUNK_MS
            if (elapsed < minWait) return
            if (watchFrames.isEmpty() && watchPcm.size() == 0) {
                watchChunkStartTs = now
                return
            }
            framesToSend = watchFrames.toList()
            watchFrames.clear()
            pcmToSend = watchPcm.toByteArray()
            watchPcm.reset()
            chunkSec = (elapsed / 1000f).coerceIn(1f, 20f)
            pkg = watchLastPkg
            watchChunkStartTs = now
        }

        val (wavBytes, rms) = pcmBytesToWavAndRms(pcmToSend)
        val audioState = when {
            audioUnavailableReason.isNotBlank() -> audioUnavailableReason
            wavBytes.size <= 44 -> "silent"
            rms >= 20.0 -> "ok"
            else -> "blocked_or_muted"
        }
        val audioB64 = if (audioState == "ok") Base64.encodeToString(wavBytes, Base64.NO_WRAP) else ""
        watchChunksSent++
        _watchStatus.value = when (audioState) {
            "ok" -> "Vid • Audio OK ($watchChunksSent)"
            "blocked_or_muted" -> "Vid • Muted/DRM ($watchChunksSent)"
            else -> "Vid • Visual ($watchChunksSent)"
        }
        LiveKitVoiceManager.sendWatchChunk(
            pkg = pkg,
            chunkSec = chunkSec,
            audioB64 = audioB64,
            audioRms = rms,
            audioState = audioState,
            frames = framesToSend
        )
    }

    private fun computeSignature(bmp: Bitmap): IntArray {
        val tw = 16
        val th = 28
        val thumb = Bitmap.createScaledBitmap(bmp, tw, th, true)
        val pixels = IntArray(tw * th)
        thumb.getPixels(pixels, 0, tw, 0, 0, tw, th)
        if (thumb !== bmp) thumb.recycle()
        return IntArray(pixels.size) { i ->
            val p = pixels[i]
            (Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100
        }
    }

    private fun meanAbsDiff(a: IntArray?, b: IntArray): Double {
        if (a == null || a.size != b.size) return 255.0
        var sum = 0L
        for (i in a.indices) {
            sum += abs(a[i] - b[i])
        }
        return sum.toDouble() / b.size
    }

    private fun grabAndSendFrame() {
        val reader = imageReader ?: return
        val image = reader.acquireLatestImage() ?: return
        image.use { img ->
            val curPkg = runCatching { EvaAccessibilityService.instance?.getCurrentPackage().orEmpty() }.getOrDefault("")
            if (curPkg.isNotBlank() && PhoneSafetyGate.isPackageBlocked(curPkg)) {
                return
            }

            val plane = img.planes[0]
            val pixelStride = plane.pixelStride
            val rowPadding = plane.rowStride - pixelStride * capW
            val padW = capW + (rowPadding / pixelStride).coerceAtLeast(0)
            val padded = Bitmap.createBitmap(padW, capH, Bitmap.Config.ARGB_8888)
            plane.buffer.rewind()
            padded.copyPixelsFromBuffer(plane.buffer)
            val cropped = if (padW != capW) {
                Bitmap.createBitmap(padded, 0, 0, capW, capH).also { padded.recycle() }
            } else {
                padded
            }

            try {
                val now = System.currentTimeMillis()
                val sig = computeSignature(cropped)
                val hadPrev = (prevSig != null)
                val mad = meanAbsDiff(prevSig, sig)
                val pkgChanged = curPkg.isNotBlank() && curPkg != lastStablePkg
                val inSelfApp = (curPkg == packageName)
                val vidOn = _isVideoWatchMode.value
                val activeGuide = _guideEnabled.value && !vidOn

                // Keep live visual stream extra responsive while Vid ON so Eva sees current video frame instantly
                val liveIntervalMs = if (vidOn) 1600L else 2400L
                val madFloor = if (vidOn) 3.0 else 4.0
                val shouldSendFrame = !hadPrev || mad >= madFloor || pkgChanged || (now - lastFrameSentTs >= liveIntervalMs)
                var trigger = false
                var reason = ""

                if (!inSelfApp && activeGuide) {
                    if (!pendingChange && hadPrev && (mad >= 10.0 || pkgChanged)) {
                        pendingChange = true
                        changeStartTs = now
                        stuckCount = 0
                    } else if (pendingChange && (mad < 6.0 || (now - changeStartTs >= 1800L))) {
                        if (now - lastTriggerTs >= 5500L) {
                            trigger = true
                            reason = "changed"
                            pendingChange = false
                            lastTriggerTs = now
                            stuckCount = 0
                        }
                    } else if (!pendingChange && hadPrev && stuckCount < 2 &&
                        (now - maxOf(lastTriggerTs, changeStartTs) >= 12000L)
                    ) {
                        trigger = true
                        reason = "stuck"
                        lastTriggerTs = now
                        stuckCount++
                    }
                } else {
                    pendingChange = false
                }

                if (!inSelfApp && vidOn) {
                    var needKeyframe = false
                    synchronized(watchLock) {
                        if (curPkg.isNotBlank()) watchLastPkg = curPkg
                        val elapsed = now - watchChunkStartTs
                        if (watchFrames.isEmpty()) needKeyframe = true
                        else if (watchFrames.size < 3 && (mad >= 9.0 || pkgChanged)) needKeyframe = true
                        else if (watchFrames.size == 1 && elapsed >= WATCH_CHUNK_MS - 1400L) needKeyframe = true
                    }
                    if (needKeyframe) {
                        val (wScaled, wB64) = ImageUtils.bitmapToJpegBase64(cropped, maxDim = 768, quality = 58)
                        if (wScaled !== cropped) wScaled.recycle()
                        synchronized(watchLock) {
                            if (watchFrames.size < 3) watchFrames.add("image/jpeg" to wB64)
                        }
                    }
                }

                prevSig = sig
                if (curPkg.isNotBlank()) lastStablePkg = curPkg

                if (shouldSendFrame || trigger) {
                    val (scaled, b64) = ImageUtils.bitmapToJpegBase64(cropped, maxDim = 720, quality = 55)
                    if (scaled !== cropped) scaled.recycle()
                    lastFrameSentTs = now
                    LiveKitVoiceManager.sendVision(
                        imageB64 = b64,
                        mode = "screen",
                        quiet = true,
                        trigger = trigger,
                        reason = reason,
                        pkg = curPkg,
                        guideEnabled = activeGuide
                    )
                }
            } finally {
                cropped.recycle()
            }
        }
    }

    private fun stopCapture() {
        stopped = true
        if (activeInstance === this) activeInstance = null
        _isSharing.value = false
        _isVideoWatchMode.value = false
        audioJob?.cancel()
        audioJob = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        captureJob?.cancel()
        captureJob = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.stop() }
        projection = null
        runCatching { handlerThread?.quitSafely() }
        handlerThread = null
    }

    override fun onDestroy() {
        stopCapture()
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "eva_screen_share"
        private const val NOTIF_ID = 4102
        private const val WATCH_CHUNK_MS = 5_500L
        private const val ACTION_STOP = "com.rushikesh.eva.STOP_SCREEN_SHARE"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_DATA = "result_data"

        @Volatile private var activeInstance: ScreenShareService? = null

        private val _isSharing = MutableStateFlow(false)
        val isSharing: StateFlow<Boolean> = _isSharing.asStateFlow()

        private val _guideEnabled = MutableStateFlow(true)
        val guideEnabled: StateFlow<Boolean> = _guideEnabled.asStateFlow()

        private val _isVideoWatchMode = MutableStateFlow(false)
        val isVideoWatchMode: StateFlow<Boolean> = _isVideoWatchMode.asStateFlow()

        private val _watchStatus = MutableStateFlow("")
        val watchStatus: StateFlow<String> = _watchStatus.asStateFlow()

        fun setGuideEnabled(enabled: Boolean) {
            _guideEnabled.value = enabled
        }

        fun toggleGuide() {
            _guideEnabled.value = !_guideEnabled.value
        }

        fun setVideoWatch(enabled: Boolean) {
            _isVideoWatchMode.value = enabled
        }

        fun toggleVideoWatch() {
            _isVideoWatchMode.value = !_isVideoWatchMode.value
        }

        fun requestImmediateFlush() {
            activeInstance?.flushNowAsync()
        }

        fun clearWatchBuffer() {
            LiveKitVoiceManager.resetWatchBuffer()
            _watchStatus.value = "Vid buffer cleared"
        }

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenShareService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ScreenShareService::class.java).apply { action = ACTION_STOP }
            )
        }
    }
}
