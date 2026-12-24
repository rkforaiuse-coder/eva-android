package com.rushikesh.eva.phone

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

data class SafeNotifItem(
    val pkg: String,
    val appName: String,
    val title: String,
    val text: String,
    val ts: Long
)

class EvaNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val body = big.ifBlank { extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty() }
        if (title.isBlank() && body.isBlank()) return
        if (PhoneSafetyGate.isNotificationSensitive(pkg, title, body)) return

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))

        val item = SafeNotifItem(pkg, appLabel, title.take(120), body.take(280), sbn.postTime)
        recent.add(0, item)
        while (recent.size > 40) {
            recent.removeAt(recent.lastIndex)
        }
    }

    companion object {
        private val recent = CopyOnWriteArrayList<SafeNotifItem>()

        fun isEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun getSummary(query: String = ""): String {
            val q = query.trim().lowercase()
            val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
            val filtered = recent.filter {
                q.isBlank() || it.appName.lowercase().contains(q) || it.title.lowercase().contains(q) || it.text.lowercase().contains(q)
            }.take(15)
            if (filtered.isEmpty()) return "No recent allowed notifications found."
            return filtered.joinToString("\n") { n ->
                "[${fmt.format(Date(n.ts))}] ${n.appName} | ${n.title}: ${n.text}"
            }
        }
    }
}
