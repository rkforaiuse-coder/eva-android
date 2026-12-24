package com.rushikesh.eva.phone

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

object EvaKillSwitchOverlay {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null
    private var statusText: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun show(context: Context, label: String = "Eva Active", onStopClick: () -> Unit) {
        if (!canDraw(context)) return
        if (EvaFloatingTabOverlay.isShowing) {
            EvaFloatingTabOverlay.setActionBanner(label)
            return
        }
        mainHandler.post {
            val appCtx = context.applicationContext
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            if (overlayView != null) {
                statusText?.text = label
                return@post
            }

            val dp = appCtx.resources.displayMetrics.density
            val container = LinearLayout(appCtx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((14 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#EE16171A"))
                    cornerRadius = 999f
                    setStroke((1.5f * dp).toInt(), Color.parseColor("#A8C7FA"))
                }
                elevation = 12 * dp
            }

            val dot = View(appCtx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#81C995"))
                }
                layoutParams = LinearLayout.LayoutParams((9 * dp).toInt(), (9 * dp).toInt()).apply {
                    marginEnd = (8 * dp).toInt()
                }
            }

            val titleTv = TextView(appCtx).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 13f
                setPadding(0, 0, (10 * dp).toInt(), 0)
            }
            statusText = titleTv

            val stopBtn = TextView(appCtx).apply {
                text = "STOP"
                setTextColor(Color.WHITE)
                textSize = 12f
                setPadding((12 * dp).toInt(), (5 * dp).toInt(), (12 * dp).toInt(), (5 * dp).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#D93025"))
                    cornerRadius = 999f
                }
                setOnClickListener { onStopClick() }
            }

            container.addView(dot)
            container.addView(titleTv)
            container.addView(stopBtn)

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = (56 * dp).toInt()
            }
            params = lp

            var initX = 0; var initY = 0; var touchX = 0f; var touchY = 0f
            container.setOnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = lp.x; initY = lp.y; touchX = ev.rawX; touchY = ev.rawY; true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lp.x = initX + (ev.rawX - touchX).toInt()
                        lp.y = initY + (ev.rawY - touchY).toInt()
                        runCatching { wm.updateViewLayout(container, lp) }
                        true
                    }
                    else -> false
                }
            }

            runCatching {
                wm.addView(container, lp)
                overlayView = container
            }
        }
    }

    fun hide(context: Context) {
        EvaFloatingTabOverlay.setActionBanner(null)
        mainHandler.post {
            val v = overlayView ?: return@post
            val wm = context.applicationContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            runCatching { wm.removeView(v) }
            overlayView = null
            statusText = null
        }
    }
}
