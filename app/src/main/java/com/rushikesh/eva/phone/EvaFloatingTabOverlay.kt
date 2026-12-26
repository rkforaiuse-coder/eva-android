package com.rushikesh.eva.phone

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.rushikesh.eva.BuildConfig
import com.rushikesh.eva.ui.MainActivity
import com.rushikesh.eva.voice.CallStatus
import com.rushikesh.eva.voice.LiveKitVoiceManager
import com.rushikesh.eva.voice.ScreenShareService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

object EvaFloatingTabOverlay {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var uiScope: CoroutineScope? = null
    private var rootView: LinearLayout? = null
    private var compactRow: LinearLayout? = null
    private var expandedBox: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var statusDot: View? = null
    private var pillLabelTv: TextView? = null
    private var vidPillBtn: TextView? = null
    private var guideExpBtn: TextView? = null
    private var micPillBtn: TextView? = null
    private var micExpBtn: TextView? = null
    private var subtitleTv: TextView? = null
    private var headerBadgeTv: TextView? = null
    private var replyInput: EditText? = null
    private var expanded = false
    private var actionOverride: String? = null
    private var observeJobs = mutableListOf<Job>()

    @Volatile
    var isShowing: Boolean = false
        private set

    fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun setActionBanner(label: String?) {
        actionOverride = label
        mainHandler.post { updateLabels() }
    }

    fun show(context: Context, startExpanded: Boolean = false) {
        if (!canDraw(context)) return
        mainHandler.post {
            val appCtx = context.applicationContext
            if (rootView != null) {
                if (startExpanded && !expanded) setExpanded(appCtx, true)
                updateLabels()
                return@post
            }

            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val dp = appCtx.resources.displayMetrics.density
            fun d(v: Int): Int = (v * dp).toInt()

            val container = LinearLayout(appCtx).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#F213151B"))
                    cornerRadius = d(22).toFloat()
                    setStroke(d(1), Color.parseColor("#A8C7FA"))
                }
                elevation = d(14).toFloat()
            }

            // --- Compact Floating Tab Row ---
            val compact = LinearLayout(appCtx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(d(10), d(7), d(8), d(7))
            }

            val dot = View(appCtx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#81C995"))
                }
                layoutParams = LinearLayout.LayoutParams(d(9), d(9)).apply { marginEnd = d(7) }
            }
            statusDot = dot

            val labelTv = TextView(appCtx).apply {
                text = if (com.rushikesh.eva.config.IsGuruActive) "Guru Live" else "${com.rushikesh.eva.config.AppBrandName} Live"
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                maxWidth = d(96)
                setPadding(0, 0, d(8), 0)
            }
            pillLabelTv = labelTv

            fun makeChip(txt: String, bgHex: String, fgHex: String = "#FFFFFF", onClick: () -> Unit): TextView =
                TextView(appCtx).apply {
                    text = txt
                    setTextColor(Color.parseColor(fgHex))
                    textSize = 11.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(d(9), d(5), d(9), d(5))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor(bgHex))
                        cornerRadius = 999f
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = d(5) }
                    setOnClickListener { onClick() }
                }

            val vidBtn = makeChip("Vid", "#2A3244", "#FCD34D") {
                ScreenShareService.toggleVideoWatch()
            }
            vidPillBtn = vidBtn

            val chatBtn = makeChip("Chat", "#2A3244", "#A8C7FA") {
                setExpanded(appCtx, !expanded)
            }
            val micBtn = makeChip("Mic", "#22362B", "#81C995") {
                LiveKitVoiceManager.toggleMute()
            }
            micPillBtn = micBtn

            val stopBtn = makeChip("STOP", "#D93025", "#FFFFFF") {
                ScreenShareService.setVideoWatch(false)
                ScreenShareService.setGuideEnabled(false)
                PhoneRelayService.triggerEmergencyStop(appCtx)
                LiveKitVoiceManager.interruptAi()
            }

            compact.addView(dot)
            compact.addView(labelTv)
            compact.addView(vidBtn)
            compact.addView(chatBtn)
            compact.addView(micBtn)
            compact.addView(stopBtn)
            compactRow = compact

            // --- Expanded Mini Co-Pilot Card (Text + Voice + Controls) ---
            val exp = LinearLayout(appCtx).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding(d(12), d(2), d(12), d(10))
                layoutParams = LinearLayout.LayoutParams(d(305), LinearLayout.LayoutParams.WRAP_CONTENT)
            }

            val headerRow = LinearLayout(appCtx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, d(2), 0, d(6))
            }
            val badge = TextView(appCtx).apply {
                text = "Screen Live • Voice Active"
                setTextColor(Color.parseColor("#A8C7FA"))
                textSize = 11.5f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            headerBadgeTv = badge
            val openAppBtn = makeChip("App", "#2A3244", "#FFFFFF") {
                setExpanded(appCtx, false)
                val i = Intent(appCtx, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                appCtx.startActivity(i)
            }
            val endBtn = makeChip("End", "#5C1E1B", "#FFB4AB") {
                PhoneRelayService.triggerEmergencyStop(appCtx)
                ScreenShareService.stop(appCtx)
                LiveKitVoiceManager.endCall(appCtx)
                hide(appCtx)
            }
            headerRow.addView(badge)
            headerRow.addView(openAppBtn)
            headerRow.addView(endBtn)

            val sub = TextView(appCtx).apply {
                text = "${com.rushikesh.eva.config.AppBrandName} is watching your screen live. Speak or type below..."
                setTextColor(Color.parseColor("#E3E3E8"))
                textSize = 12.5f
                maxLines = 4
                ellipsize = TextUtils.TruncateAt.END
                setPadding(d(9), d(7), d(9), d(7))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1D202A"))
                    cornerRadius = d(12).toFloat()
                }
            }
            subtitleTv = sub

            val inputRow = LinearLayout(appCtx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, d(8), 0, d(6))
            }
            val et = EditText(appCtx).apply {
                hint = "Reply to ${com.rushikesh.eva.config.AppBrandName} (text)..."
                setHintTextColor(Color.parseColor("#8E918F"))
                setTextColor(Color.WHITE)
                textSize = 13.5f
                isSingleLine = true
                imeOptions = EditorInfo.IME_ACTION_SEND
                setPadding(d(12), d(8), d(12), d(8))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1F232E"))
                    cornerRadius = d(14).toFloat()
                    setStroke(d(1), Color.parseColor("#3B404E"))
                }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            replyInput = et

            fun sendReply() {
                val txt = et.text?.toString()?.trim().orEmpty()
                if (txt.isBlank()) return
                if (LiveKitVoiceManager.state.value.status == CallStatus.CONNECTED) {
                    LiveKitVoiceManager.sendUserText(txt)
                    et.setText("")
                    subtitleTv?.text = "You: $txt"
                    setExpanded(appCtx, false)
                } else {
                    Toast.makeText(appCtx, "Live voice call connect nahiye — App madhun call start kar", Toast.LENGTH_SHORT).show()
                }
            }

            et.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendReply(); true
                } else false
            }

            val sendBtn = makeChip("Send", "#A8C7FA", "#0B0D14") { sendReply() }
            inputRow.addView(et)
            inputRow.addView(sendBtn)

            val quickRow = LinearLayout(appCtx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            val guideExp = makeChip("Guide", "#1E3A34", "#81C995") { ScreenShareService.toggleGuide() }
            guideExpBtn = guideExp
            val clearVidBtn = makeChip("Clear Vid", "#3B2630", "#F28B82") { ScreenShareService.clearWatchBuffer() }
            val micExp = makeChip("Mic", "#22362B", "#81C995") { LiveKitVoiceManager.toggleMute() }
            micExpBtn = micExp
            val minBtn = makeChip("Min", "#282B34", "#C4C7C5") { setExpanded(appCtx, false) }
            quickRow.addView(guideExp)
            quickRow.addView(clearVidBtn)
            quickRow.addView(micExp)
            quickRow.addView(minBtn)

            exp.addView(headerRow)
            exp.addView(sub)
            exp.addView(inputRow)
            exp.addView(quickRow)
            expandedBox = exp

            container.addView(compact)
            container.addView(exp)

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = d(16)
                y = d(64)
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
            params = lp

            // Drag handle on compact label + dot
            var initX = 0; var initY = 0; var downX = 0f; var downY = 0f; var moved = false
            val dragListener = View.OnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = lp.x; initY = lp.y; downX = ev.rawX; downY = ev.rawY; moved = false; true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - downX
                        val dy = ev.rawY - downY
                        if (abs(dx) > 10 || abs(dy) > 10) moved = true
                        lp.x = initX + dx.toInt()
                        lp.y = initY + dy.toInt()
                        runCatching { wm.updateViewLayout(container, lp) }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) setExpanded(appCtx, !expanded)
                        true
                    }
                    else -> false
                }
            }
            labelTv.setOnTouchListener(dragListener)
            dot.setOnTouchListener(dragListener)

            runCatching {
                wm.addView(container, lp)
                rootView = container
                isShowing = true
                expanded = false
                if (startExpanded) setExpanded(appCtx, true)
                startObservers(appCtx)
                updateLabels()
            }
        }
    }

    private fun setExpanded(appCtx: Context, expand: Boolean) {
        val v = rootView ?: return
        val lp = params ?: return
        val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        expanded = expand
        expandedBox?.visibility = if (expand) View.VISIBLE else View.GONE
        lp.flags = if (expand) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        runCatching { wm.updateViewLayout(v, lp) }
        val imm = appCtx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (expand) {
            replyInput?.requestFocus()
            replyInput?.postDelayed({
                replyInput?.let { imm.showSoftInput(it, InputMethodManager.SHOW_IMPLICIT) }
            }, 120)
        } else {
            replyInput?.windowToken?.let { imm.hideSoftInputFromWindow(it, 0) }
        }
        updateLabels()
    }

    private fun startObservers(appCtx: Context) {
        stopObservers()
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        uiScope = sc
        observeJobs.add(sc.launch {
            LiveKitVoiceManager.state.collectLatest { updateLabels() }
        })
        observeJobs.add(sc.launch {
            LiveKitVoiceManager.latestEvaText.collectLatest { txt ->
                if (txt.isNotBlank()) subtitleTv?.text = txt
            }
        })
        observeJobs.add(sc.launch {
            ScreenShareService.isSharing.collectLatest { updateLabels() }
        })
        observeJobs.add(sc.launch {
            ScreenShareService.isVideoWatchMode.collectLatest { updateLabels() }
        })
        observeJobs.add(sc.launch {
            ScreenShareService.guideEnabled.collectLatest { updateLabels() }
        })
        observeJobs.add(sc.launch {
            ScreenShareService.watchStatus.collectLatest { updateLabels() }
        })
        observeJobs.add(sc.launch {
            PhoneRelayService.state.collectLatest { st ->
                if (!st.activeTaskLabel.isNullOrBlank()) {
                    actionOverride = st.activeTaskLabel
                } else if (actionOverride?.startsWith("Eva:") == true) {
                    actionOverride = null
                }
                updateLabels()
            }
        })
    }

    private fun stopObservers() {
        observeJobs.forEach { it.cancel() }
        observeJobs.clear()
        uiScope = null
    }

    private fun updateLabels() {
        val callSt = LiveKitVoiceManager.state.value
        val sharing = ScreenShareService.isSharing.value
        val connected = callSt.status == CallStatus.CONNECTED
        val muted = callSt.isMuted

        pillLabelTv?.text = actionOverride ?: when {
            sharing && connected -> if (com.rushikesh.eva.config.IsGuruActive) "Guru Screen" else "Eva Screen"
            connected -> if (com.rushikesh.eva.config.IsGuruActive) "Guru Live" else "${com.rushikesh.eva.config.AppBrandName} Live"
            sharing -> "Screen ON"
            else -> if (com.rushikesh.eva.config.IsGuruActive) "Guru Active" else "Eva Active"
        }

        val dotBg = statusDot?.background as? GradientDrawable
        dotBg?.setColor(
            Color.parseColor(
                when {
                    actionOverride != null -> "#FDD663"
                    sharing && connected -> "#81C995"
                    connected -> "#A8C7FA"
                    else -> "#9AA0A6"
                }
            )
        )

        micPillBtn?.text = if (muted) "Muted" else "Mic"
        (micPillBtn?.background as? GradientDrawable)?.setColor(
            Color.parseColor(if (muted) "#4A2323" else "#22362B")
        )
        micPillBtn?.setTextColor(Color.parseColor(if (muted) "#FFB4AB" else "#81C995"))

        val vidOn = ScreenShareService.isVideoWatchMode.value
        val guideOn = ScreenShareService.guideEnabled.value
        val ws = ScreenShareService.watchStatus.value

        vidPillBtn?.visibility = if (sharing) View.VISIBLE else View.GONE
        vidPillBtn?.text = if (vidOn) "Vid ON" else "Vid"
        (vidPillBtn?.background as? GradientDrawable)?.setColor(
            Color.parseColor(if (vidOn) "#3A2E14" else "#2A3244")
        )
        vidPillBtn?.setTextColor(
            Color.parseColor(if (vidOn) "#FCD34D" else "#C4C7C5")
        )

        guideExpBtn?.text = if (guideOn) "Guide ON" else "Guide OFF"
        (guideExpBtn?.background as? GradientDrawable)?.setColor(
            Color.parseColor(if (guideOn) "#1E3A34" else "#282B34")
        )
        guideExpBtn?.setTextColor(
            Color.parseColor(if (guideOn) "#81C995" else "#9AA0A6")
        )

        micExpBtn?.text = if (muted) "Unmute" else "Mute"
        headerBadgeTv?.text = buildString {
            if (!sharing) {
                append("Screen OFF")
            } else if (vidOn) {
                append(if (ws.isNotBlank()) ws else "Vid Watch ON")
            } else {
                append(if (guideOn) "Screen • Guide ON" else "Screen • Quiet")
            }
            append(" • ")
            append(if (connected) (if (muted) "Voice Muted" else "Voice Live") else "Voice Idle")
        }
    }

    fun hide(context: Context) {
        mainHandler.post {
            stopObservers()
            val v = rootView ?: return@post
            val appCtx = context.applicationContext
            val imm = appCtx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            replyInput?.windowToken?.let { imm.hideSoftInputFromWindow(it, 0) }
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            runCatching { wm.removeView(v) }
            rootView = null
            compactRow = null
            expandedBox = null
            params = null
            statusDot = null
            pillLabelTv = null
            vidPillBtn = null
            guideExpBtn = null
            micPillBtn = null
            micExpBtn = null
            subtitleTv = null
            headerBadgeTv = null
            replyInput = null
            expanded = false
            actionOverride = null
            isShowing = false
        }
    }
}
