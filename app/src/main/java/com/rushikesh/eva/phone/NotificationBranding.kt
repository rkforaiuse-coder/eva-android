package com.rushikesh.eva.phone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.rushikesh.eva.R

object NotificationBranding {
    private const val BRAND_COLOR = 0xFF38BDF8.toInt()

    @Volatile
    private var cachedLogo: Bitmap? = null

    fun logoBitmap(context: Context): Bitmap? {
        cachedLogo?.let { if (!it.isRecycled) return it }
        return runCatching {
            val d = ContextCompat.getDrawable(context.applicationContext, R.mipmap.ic_launcher) ?: return@runCatching null
            val size = 128
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            d.setBounds(0, 0, size, size)
            d.draw(canvas)
            cachedLogo = bmp
            bmp
        }.getOrNull()
    }

    fun cleanText(raw: String): String =
        raw.replace("**", "").replace("__", "").replace("### ", "").replace("## ", "").trim()

    fun apply(context: Context, builder: NotificationCompat.Builder, includeLargeIcon: Boolean = true): NotificationCompat.Builder {
        builder.setSmallIcon(R.drawable.ic_eg_notif)
        builder.setColor(BRAND_COLOR)
        if (includeLargeIcon) {
            logoBitmap(context)?.let { builder.setLargeIcon(it) }
        }
        return builder
    }
}
