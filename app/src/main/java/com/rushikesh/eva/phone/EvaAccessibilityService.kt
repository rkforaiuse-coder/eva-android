package com.rushikesh.eva.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import java.util.concurrent.Executor
import java.io.ByteArrayOutputStream
import android.view.Display
import android.util.Base64
import android.os.Build
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class UiNodeSnap(
    val id: Int,
    val text: String,
    val desc: String,
    val clickable: Boolean,
    val editable: Boolean,
    val cx: Int,
    val cy: Int
)

class EvaAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isRunning.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        _isRunning.value = false
        super.onDestroy()
    }

    /**
     * Multi-window safe root picker: skips Eva's own floating tab overlay so Eva
     * always reads, taps, and types inside the underlying active app.
     */
    private fun getTargetAppRoot(): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        val activePkg = active?.packageName?.toString().orEmpty()
        if (active != null && activePkg.isNotBlank() && activePkg != packageName && activePkg != "com.android.systemui") {
            return active
        }
        val appWin = runCatching {
            windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.layer }
                .mapNotNull { it.root }
                .firstOrNull { r ->
                    val p = r.packageName?.toString().orEmpty()
                    p.isNotBlank() && p != packageName && p != "com.android.systemui"
                }
        }.getOrNull()
        return appWin ?: active
    }

    fun getCurrentPackage(): String {
        return getTargetAppRoot()?.packageName?.toString().orEmpty()
    }

    fun captureSafeScreenshotBase64(maxDim: Int = 960, quality: Int = 72): Result<Pair<String, String>> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return Result.failure(UnsupportedOperationException("Android 11+ required for native screenshot"))
        }
        val fgPkg = getCurrentPackage()
        if (fgPkg.isBlank() || fgPkg == packageName) {
            return Result.failure(IllegalStateException("Target app not in foreground (current: ${fgPkg.ifBlank { "none" }})"))
        }
        if (PhoneSafetyGate.isPackageBlocked(fgPkg)) {
            return Result.failure(SecurityException("BLOCKED: Protected banking/UPI/security app ($fgPkg)"))
        }
        val latch = CountDownLatch(1)
        var outB64: String? = null
        var errMsg: String? = null
        val exec = Executor { r -> Thread(r, "eg-a11y-shot").start() }
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                exec,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hwBuf = screenshot.hardwareBuffer
                        try {
                            val hwBmp = Bitmap.wrapHardwareBuffer(hwBuf, screenshot.colorSpace)
                            if (hwBmp == null) {
                                errMsg = "Hardware buffer wrap returned null"
                            } else {
                                try {
                                    val swBmp = hwBmp.copy(Bitmap.Config.ARGB_8888, false)
                                    if (swBmp == null) {
                                        errMsg = "Software bitmap copy failed"
                                    } else {
                                        try {
                                            val w = swBmp.width
                                            val h = swBmp.height
                                            val scale = minOf(1f, maxDim.toFloat() / maxOf(w, h).toFloat())
                                            val scaled = if (scale < 1f) {
                                                Bitmap.createScaledBitmap(
                                                    swBmp,
                                                    (w * scale).toInt().coerceAtLeast(1),
                                                    (h * scale).toInt().coerceAtLeast(1),
                                                    true
                                                )
                                            } else {
                                                swBmp
                                            }
                                            try {
                                                val baos = ByteArrayOutputStream()
                                                scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                                                outB64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                                            } finally {
                                                if (scaled !== swBmp) runCatching { scaled.recycle() }
                                            }
                                        } finally {
                                            runCatching { swBmp.recycle() }
                                        }
                                    }
                                } finally {
                                    runCatching { hwBmp.recycle() }
                                }
                            }
                        } catch (e: Exception) {
                            errMsg = e.message ?: "Screenshot encode failed"
                        } finally {
                            runCatching { hwBuf.close() }
                            latch.countDown()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        errMsg = when (errorCode) {
                            ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> "Toggle E.G. Screen Agent OFF/ON once to enable screenshot"
                            ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "Screenshot rate-limited, retry in 1s"
                            ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY -> "Invalid display"
                            ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR -> "Android screenshot internal error"
                            else -> "Screenshot blocked or failed (code=$errorCode)"
                        }
                        latch.countDown()
                    }
                }
            )
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val finished = latch.await(4, TimeUnit.SECONDS)
        if (!finished) {
            return Result.failure(IllegalStateException("Screenshot timed out (4s)"))
        }
        val b64 = outB64
        return if (!b64.isNullOrBlank()) {
            Result.success(fgPkg to b64)
        } else {
            Result.failure(IllegalStateException(errMsg ?: "Empty screenshot"))
        }
    }

    fun readScreenTreeAfterSettle(
        minWaitMs: Long = 160L,
        maxWaitMs: Long = 480L
    ): Result<String> {
        if (minWaitMs > 0) Thread.sleep(minWaitMs)
        val start = System.currentTimeMillis()
        var res = readScreenTree()
        while (System.currentTimeMillis() - start < (maxWaitMs - minWaitMs)) {
            val txt = res.getOrNull().orEmpty()
            if (res.isSuccess && txt.count { it == '\n' } >= 3) break
            Thread.sleep(65)
            res = readScreenTree()
        }
        return res
    }

    fun readScreenTree(): Result<String> {
        val root = getTargetAppRoot() ?: return Result.failure(IllegalStateException("No active screen window"))
        val pkg = root.packageName?.toString().orEmpty()
        if (PhoneSafetyGate.isPackageBlocked(pkg)) {
            return Result.failure(SecurityException("BLOCKED: Protected banking/UPI/security app ($pkg)"))
        }

        val snaps = mutableListOf<UiNodeSnap>()
        val allText = StringBuilder()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 30 || snaps.size >= 160) return
            val txt = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val clickable = node.isClickable
            val editable = node.isEditable
            if (txt.isNotBlank()) allText.append(txt).append(' ')
            if (desc.isNotBlank()) allText.append(desc).append(' ')

            if (node.isVisibleToUser && (txt.isNotBlank() || desc.isNotBlank() || editable)) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 4 && rect.height() > 4) {
                    snaps.add(
                        UiNodeSnap(
                            id = snaps.size + 1,
                            text = txt.take(90),
                            desc = desc.take(60),
                            clickable = clickable,
                            editable = editable,
                            cx = rect.centerX(),
                            cy = rect.centerY()
                        )
                    )
                }
            }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1)
            }
        }

        walk(root, 0)
        if (PhoneSafetyGate.isSecurityScreen(pkg, allText.toString())) {
            return Result.failure(SecurityException("BLOCKED: Sensitive security/payment screen detected"))
        }

        lastSnaps.clear()
        lastSnaps.addAll(snaps)
        lastSnapsPkg = pkg

        val sb = StringBuilder()
        sb.append("Package: ").append(pkg).append('\n')
        snaps.forEach { n ->
            val label = when {
                n.text.isNotBlank() && n.desc.isNotBlank() && n.text != n.desc -> "${n.text} (${n.desc})"
                n.text.isNotBlank() -> n.text
                n.desc.isNotBlank() -> n.desc
                else -> "(input)"
            }
            val flags = buildList {
                if (n.clickable) add("click")
                if (n.editable) add("edit")
            }.joinToString(",")
            sb.append("[${n.id}] $label @(${n.cx},${n.cy})")
            if (flags.isNotBlank()) sb.append(" [$flags]")
            sb.append('\n')
        }
        return Result.success(sb.toString().trim())
    }

    private fun ensureSafeForeground(): Result<AccessibilityNodeInfo> {
        val root = getTargetAppRoot() ?: return Result.failure(IllegalStateException("No active screen window"))
        val pkg = root.packageName?.toString().orEmpty()
        if (PhoneSafetyGate.isPackageBlocked(pkg)) {
            return Result.failure(SecurityException("BLOCKED: Protected app ($pkg)"))
        }
        return Result.success(root)
    }

    private fun performTapXY(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 35L))
            .build()
        val latch = CountDownLatch(1)
        var ok = false
        val started = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { ok = true; latch.countDown() }
            override fun onCancelled(gestureDescription: GestureDescription?) { ok = false; latch.countDown() }
        }, null)
        if (!started) return false
        latch.await(700, TimeUnit.MILLISECONDS)
        return ok
    }

    fun tapTarget(target: String): Result<String> {
        val fgPkg = getCurrentPackage()
        if (fgPkg == packageName) {
            return Result.failure(IllegalStateException("Current foreground is E.G. app ($fgPkg), not target app. Call open_app first."))
        }
        ensureSafeForeground().onFailure { return Result.failure(it) }
        val clean = target.trim()
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Missing tap target"))
        if (lastSnapsPkg.isNotBlank() && !lastSnapsPkg.equals(fgPkg, ignoreCase = true)) {
            readScreenTree()
        }

        // 1. x,y coordinates
        val xy = Regex("""^(\d+)\s*,\s*(\d+)$""").matchEntire(clean)
        if (xy != null) {
            val x = xy.groupValues[1].toFloat()
            val y = xy.groupValues[2].toFloat()
            return if (performTapXY(x, y)) Result.success("Tapped ($x,$y)")
            else Result.failure(RuntimeException("Tap gesture failed"))
        }

        // 2. Node index from last screen_read
        val idNum = clean.removePrefix("[").removeSuffix("]").toIntOrNull()
        if (idNum != null) {
            val snap = lastSnaps.firstOrNull { it.id == idNum }
                ?: return Result.failure(IllegalArgumentException("Node [$idNum] not found. Call screen_read first."))
            return if (performTapXY(snap.cx.toFloat(), snap.cy.toFloat())) {
                Result.success("Tapped [$idNum] ${snap.text.ifBlank { snap.desc }}")
            } else Result.failure(RuntimeException("Tap gesture failed"))
        }

        // 3. Text / contentDescription match (auto-refresh UI tree if needed)
        val low = clean.lowercase()
        var snap = lastSnaps.firstOrNull { it.text.lowercase() == low || it.desc.lowercase() == low }
            ?: lastSnaps.firstOrNull { it.text.lowercase().contains(low) || it.desc.lowercase().contains(low) }
        if (snap == null) {
            readScreenTree()
            snap = lastSnaps.firstOrNull { it.text.lowercase() == low || it.desc.lowercase() == low }
                ?: lastSnaps.firstOrNull { it.text.lowercase().contains(low) || it.desc.lowercase().contains(low) }
        }
        if (snap != null) {
            return if (performTapXY(snap.cx.toFloat(), snap.cy.toFloat())) {
                Result.success("Tapped '${snap.text.ifBlank { snap.desc }}'")
            } else Result.failure(RuntimeException("Tap gesture failed"))
        }
        return Result.failure(IllegalArgumentException("Target '$clean' not found on screen."))
    }

    fun typeText(text: String, target: String = "", submit: Boolean = false): Result<String> {
        val fgPkg = getCurrentPackage()
        if (fgPkg == packageName) {
            return Result.failure(IllegalStateException("Current foreground is E.G. app ($fgPkg), not target app. Call open_app first."))
        }
        val root = ensureSafeForeground().getOrElse { return Result.failure(it) }
        if (target.isNotBlank()) {
            tapTarget(target)
            for (i in 0 until 5) {
                Thread.sleep(65)
                val r = getTargetAppRoot() ?: root
                if (r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isEditable == true) break
            }
        }
        val activeRoot = getTargetAppRoot() ?: root
        var editNode = activeRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (editNode == null || !editNode.isEditable) {
            fun findEditable(n: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
                if (n == null || depth > 28) return null
                if (n.isEditable && n.isVisibleToUser) return n
                for (i in 0 until n.childCount) {
                    findEditable(n.getChild(i), depth + 1)?.let { return it }
                }
                return null
            }
            editNode = findEditable(activeRoot, 0)
        }
        if (editNode == null) return Result.failure(IllegalStateException("No editable text field found on screen"))

        editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        editNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        Thread.sleep(30)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        var typed = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        var how = "Typed"
        if (!typed) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("eva_input", text))
            typed = editNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            how = "Typed (pasted)"
        }
        if (typed) {
            if (submit) {
                Thread.sleep(75)
                val entered = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    editNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                } else {
                    false
                }
                return Result.success(
                    if (entered) "$how & submitted via IME Enter"
                    else "$how into input field (IME Enter unavailable — tap Search button/suggestion)"
                )
            }
            return Result.success("$how into input field")
        }
        return Result.failure(RuntimeException("Could not set text on field"))
    }

    fun scroll(direction: String): Result<String> {
        ensureSafeForeground().onFailure { return Result.failure(it) }
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val (sx, sy, ex, ey) = when (direction.trim().lowercase()) {
            "up" -> listOf(w * 0.5f, h * 0.30f, w * 0.5f, h * 0.76f)
            "left" -> listOf(w * 0.80f, h * 0.5f, w * 0.20f, h * 0.5f)
            "right" -> listOf(w * 0.20f, h * 0.5f, w * 0.80f, h * 0.5f)
            else -> listOf(w * 0.5f, h * 0.76f, w * 0.5f, h * 0.28f)
        }
        val path = Path().apply { moveTo(sx, sy); lineTo(ex, ey) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 175L))
            .build()
        val latch = CountDownLatch(1)
        var ok = false
        val started = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { ok = true; latch.countDown() }
            override fun onCancelled(gestureDescription: GestureDescription?) { ok = false; latch.countDown() }
        }, null)
        if (!started) return Result.failure(RuntimeException("Scroll gesture failed"))
        latch.await(700, TimeUnit.MILLISECONDS)
        return if (ok) Result.success("Scrolled $direction") else Result.failure(RuntimeException("Scroll cancelled"))
    }

    fun navigate(direction: String): Result<String> {
        val action = when (direction.trim().lowercase()) {
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            else -> GLOBAL_ACTION_BACK
        }
        val ok = performGlobalAction(action)
        return if (ok) Result.success("Navigated: $direction") else Result.failure(RuntimeException("Global nav failed"))
    }

    companion object {
        @Volatile
        var instance: EvaAccessibilityService? = null

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val lastSnaps = CopyOnWriteArrayList<UiNodeSnap>()
    private var lastSnapsPkg: String = ""
    }
}
