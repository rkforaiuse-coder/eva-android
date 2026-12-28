package com.rushikesh.eva.voice

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class WakeModelDownloadState(
    val isDownloading: Boolean = false,
    val progress: Float = 0f,
    val message: String = "",
    val isReady: Boolean = false,
    val error: String? = null
)

object WakeWordModelManager {
    private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip"
    private const val MODEL_ROOT_NAME = "vosk-en-in"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dlClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _downloadState = MutableStateFlow(WakeModelDownloadState())
    val downloadState: StateFlow<WakeModelDownloadState> = _downloadState.asStateFlow()

    fun refreshState(context: Context) {
        val ready = isModelReady(context)
        if (!_downloadState.value.isDownloading) {
            _downloadState.value = WakeModelDownloadState(
                isDownloading = false,
                progress = if (ready) 1f else 0f,
                message = if (ready) "Offline en-in model ready" else "Model not downloaded (~36 MB)",
                isReady = ready,
                error = null
            )
        }
    }

    fun findModelDir(context: Context): File? {
        val root = File(context.applicationContext.filesDir, MODEL_ROOT_NAME)
        if (!root.exists()) return null
        if (File(root, "conf/model.conf").exists()) return root
        root.listFiles()?.forEach { child ->
            if (child.isDirectory && File(child, "conf/model.conf").exists()) {
                return child
            }
        }
        return null
    }

    fun isModelReady(context: Context): Boolean = findModelDir(context) != null

    fun downloadAndExtract(context: Context, onComplete: ((Boolean) -> Unit)? = null) {
        val appCtx = context.applicationContext
        if (_downloadState.value.isDownloading) return
        scope.launch {
            _downloadState.value = WakeModelDownloadState(
                isDownloading = true,
                progress = 0.02f,
                message = "Downloading Indian-English wake model (~36 MB)...",
                isReady = false
            )
            val zipFile = File(appCtx.cacheDir, "vosk_en_in.zip")
            val tmpDir = File(appCtx.filesDir, "${MODEL_ROOT_NAME}_tmp")
            val finalDir = File(appCtx.filesDir, MODEL_ROOT_NAME)
            try {
                if (zipFile.exists()) zipFile.delete()
                if (tmpDir.exists()) tmpDir.deleteRecursively()

                val req = Request.Builder().url(MODEL_URL).get().build()
                dlClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Download failed: HTTP ${resp.code}")
                    val body = resp.body ?: error("Empty download response")
                    val total = body.contentLength().coerceAtLeast(36_000_000L)
                    var copied = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(zipFile).use { out ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val r = input.read(buf)
                                if (r <= 0) break
                                out.write(buf, 0, r)
                                copied += r
                                val pct = (copied.toFloat() / total.toFloat()).coerceIn(0.02f, 0.85f)
                                val mb = copied / (1024 * 1024)
                                _downloadState.value = _downloadState.value.copy(
                                    progress = pct,
                                    message = "Downloading model... ${mb} MB"
                                )
                            }
                        }
                    }
                }

                _downloadState.value = _downloadState.value.copy(
                    progress = 0.90f,
                    message = "Extracting offline wake model..."
                )
                tmpDir.mkdirs()
                val canonicalRoot = tmpDir.canonicalPath
                ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        val outFile = File(tmpDir, entry.name)
                        if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                            error("Invalid zip path")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                while (true) {
                                    val r = zis.read(buf)
                                    if (r <= 0) break
                                    fos.write(buf, 0, r)
                                }
                            }
                        }
                        zis.closeEntry()
                    }
                }
                zipFile.delete()

                if (finalDir.exists()) finalDir.deleteRecursively()
                if (!tmpDir.renameTo(finalDir)) {
                    tmpDir.copyRecursively(finalDir, overwrite = true)
                    tmpDir.deleteRecursively()
                }

                val ok = isModelReady(appCtx)
                if (!ok) error("Extracted model missing conf/model.conf")
                _downloadState.value = WakeModelDownloadState(
                    isDownloading = false,
                    progress = 1f,
                    message = "Offline en-in model ready!",
                    isReady = true
                )
                onComplete?.invoke(true)
            } catch (e: Exception) {
                runCatching { zipFile.delete() }
                runCatching { tmpDir.deleteRecursively() }
                _downloadState.value = WakeModelDownloadState(
                    isDownloading = false,
                    progress = 0f,
                    message = "Download failed: ${e.message ?: "Network error"}",
                    isReady = isModelReady(appCtx),
                    error = e.message ?: "Download failed"
                )
                onComplete?.invoke(false)
            }
        }
    }
}
