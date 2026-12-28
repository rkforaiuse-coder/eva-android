package com.rushikesh.eva.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.ui.MainActivity

class VoiceCallForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                LiveKitVoiceManager.endCall(applicationContext)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val persona = Persona.fromId(intent?.getStringExtra(EXTRA_PERSONA))
                ensureChannel()
                acquireWakeLock()
                val notif = buildNotification(persona)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                } else {
                    startForeground(NOTIF_ID, notif)
                }
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Eva:VoiceCallWakeLock").apply {
            setReferenceCounted(false)
            acquire(2 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(
            CHANNEL_ID,
            "Eva Live Voice Call",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps Eva & Guru LiveKit voice calls active with screen off"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(persona: Persona): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("persona", persona.id)
        }
        val openPi = PendingIntent.getActivity(
            this, 10, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val endIntent = Intent(this, VoiceCallForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val endPi = PendingIntent.getService(
            this, 11, endIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
                .setColor(0xFF38BDF8.toInt())
                .setLargeIcon(com.rushikesh.eva.phone.NotificationBranding.logoBitmap(applicationContext))
            .setContentTitle("${persona.displayName} Voice Call Active")
            .setContentText("Tap to return to call • Screen-off voice enabled")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "End Call", endPi)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "eva_voice_call_channel"
        const val NOTIF_ID = 4201
        const val ACTION_START = "com.rushikesh.eva.action.START_CALL"
        const val ACTION_STOP = "com.rushikesh.eva.action.STOP_CALL"
        const val EXTRA_PERSONA = "extra_persona"
    }
}
