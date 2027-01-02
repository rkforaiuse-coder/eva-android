package com.rushikesh.eva.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.data.SettingsStore
import com.rushikesh.eva.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

data class SafeNotifItem(
    val pkg: String,
    val appName: String,
    val title: String,
    val text: String,
    val ts: Long
)

class EvaNotificationListener : NotificationListenerService() {
    private val finScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val finClient = com.rushikesh.eva.network.EgAuth.newClientBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val gson = Gson()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName || pkg == "com.rushikesh.eva" || pkg == "com.rushikesh.guru") return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val body = big.ifBlank { extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty() }
        if (title.isBlank() && body.isBlank()) return

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))

        // Auto-capture Bank SMS & UPI transactions (strictly blocks OTP/PIN/CVV/promos, queues offline if VPS unreachable)
        maybeIngestFinanceAlert(pkg, appLabel, title, body, sbn.postTime)

        if (PhoneSafetyGate.isNotificationSensitive(pkg, title, body)) return

        val isOngoing = sbn.isOngoing || ((sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        if (!isOngoing) {
            maybeIngestDailyDigest(pkg, appLabel, title, body, sbn.postTime)
        }

        val item = SafeNotifItem(pkg, appLabel, title.take(120), body.take(280), sbn.postTime)
        recent.add(0, item)
        while (recent.size > 40) {
            recent.removeAt(recent.lastIndex)
        }
    }

    private fun maybeIngestDailyDigest(pkg: String, appLabel: String, title: String, body: String, postTime: Long) {
        if (pkg.startsWith("android") || pkg.startsWith("com.android.systemui")) return
        val full = "$title $body"
        if (OTP_BLOCK.containsMatchIn(full)) return
        if (PROMO_BLOCK.containsMatchIn(full)) return
        finScope.launch {
            runCatching {
                val base = SettingsStore(applicationContext).settingsFlow.first().cleanWorkerUrl().trimEnd('/')
                val payload = JsonObject().apply {
                    addProperty("pkg", pkg)
                    addProperty("app_name", appLabel)
                    addProperty("title", title.take(120))
                    addProperty("body", body.take(300))
                    addProperty("ts_ms", postTime)
                }
                val req = Request.Builder()
                    .url("$base/api/daily/notif/ingest")
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                finClient.newCall(req).execute().close()
            }
        }
    }

    private fun maybeIngestFinanceAlert(pkg: String, appLabel: String, title: String, body: String, postTime: Long) {
        val full = "$title $body"
        if (OTP_BLOCK.containsMatchIn(full)) return
        if (PROMO_BLOCK.containsMatchIn(full)) return
        if (!TX_VERB_RE.containsMatchIn(full)) return
        if (!AMOUNT_OR_VERB_AMT_RE.containsMatchIn(full)) return
        if (DUE_REMINDER_BLOCK.containsMatchIn(full) && !PAID_VERB_RE.containsMatchIn(full)) return

        com.rushikesh.eva.config.PersonaManager.init(applicationContext)
        val payload = JsonObject().apply {
            addProperty("pkg", pkg)
            addProperty("app_name", appLabel)
            addProperty("title", title.take(140))
            addProperty("body", body.take(440))
            addProperty("ts_ms", postTime)
            addProperty("persona", com.rushikesh.eva.config.DefaultPersona.id)
        }

        finScope.launch {
            val sentOnline = runCatching {
                val base = SettingsStore(applicationContext).settingsFlow.first().cleanWorkerUrl().trimEnd('/')
                val req = Request.Builder()
                    .url("$base/api/finance/ingest")
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                finClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    val raw = resp.body?.string().orEmpty()
                    val obj = runCatching { gson.fromJson(raw, JsonObject::class.java) }.getOrNull()
                    if (obj != null && (obj.get("created")?.asBoolean == true)) {
                        handleIngestCreated(applicationContext, obj)
                    }
                    true
                }
            }.getOrDefault(false)

            if (!sentOnline) {
                FinanceOfflineQueue.enqueue(applicationContext, payload)
            } else if (FinanceOfflineQueue.pendingCount(applicationContext) > 0) {
                FinanceOfflineQueue.flushNow(applicationContext)
            }
        }
    }

    override fun onDestroy() {
        finScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val FIN_REVIEW_CHANNEL = "eva_finance_review"
        const val FIN_LOG_CHANNEL = "eva_finance_logged"

        private val OTP_BLOCK = Regex("(?i)\\b(otp|one[\\s-]*time[\\s-]*password|verification\\s*code|cvv|mpin|upi\\s*pin|tpin|atm\\s*pin|login\\s*code|do\\s*not\\s*share|secret\\s*code)\\b")
        private val PROMO_BLOCK = Regex("(?i)\\b(pre[\\s-]*approved|loan\\s*offer|apply\\s*now|cashback\\s*up\\s*to|get\\s*up\\s*to|win\\s*(?:rs|₹|inr)|flat\\s*\\d+%\\s*off|voucher|congratulations)\\b")
        private val DUE_REMINDER_BLOCK = Regex("(?i)\\b(bill\\s+is\\s+due|payment\\s+due|due\\s+on|due\\s+date|minimum\\s+due|total\\s+due|statement\\s+generated|reminder\\s+to\\s+pay|please\\s+pay|kindly\\s+pay|renewal\\s+pending|renewal\\s+reminder)\\b")
        private val PAID_VERB_RE = Regex("(?i)\\b(debited|paid|deducted|settled|received|credited)\\b")
        private val AMOUNT_OR_VERB_AMT_RE = Regex(
            "(?i)(₹|rs\\.?|inr)\\s*[0-9][0-9,]*(?:\\.[0-9]{1,2})?" +
                "|[0-9][0-9,]*(?:\\.[0-9]{1,2})?\\s*(rs\\.?|inr|rupees)" +
                "|\\b(debited|credited|spent|paid|sent|received|withdrawn|deducted|charged|transferred)\\s+(?:by|for|of|with)?\\s*[0-9][0-9,]*(?:\\.[0-9]{1,2})?"
        )
        private val TX_VERB_RE = Regex("(?i)\\b(debited|debit\\s+of|credited|credit\\s+of|spent|paid|sent|received|withdrawn|transferred|trf\\s+to|purchase|deducted|auto[\\s-]*debit|autopay|mandate|emi|sip|payment|upi|vpa|a/c|acct)\\b")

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

        private fun ensureFinanceChannels(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val brand = com.rushikesh.eva.config.AppBrandName
            if (nm.getNotificationChannel(FIN_REVIEW_CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(FIN_REVIEW_CHANNEL, "$brand Finance Clarifications", NotificationManager.IMPORTANCE_HIGH)
                )
            }
            if (nm.getNotificationChannel(FIN_LOG_CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(FIN_LOG_CHANNEL, "$brand Auto-Logged Expenses", NotificationManager.IMPORTANCE_LOW)
                )
            }
        }

        fun handleIngestCreated(context: Context, obj: JsonObject) {
            val txId = obj.get("tx_id")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val amt = obj.get("amount")?.asDouble ?: 0.0
            val merch = obj.get("merchant")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val cat = obj.get("category")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val txType = obj.get("tx_type")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val needsReview = obj.get("needs_review")?.asBoolean ?: false
            val question = obj.get("review_question")?.takeIf { !it.isJsonNull }?.asString.orEmpty()

            if (txId.isNotBlank()) {
                FinancePopupActivity.launch(context, txId, amt, merch, txType)
                ensureFinanceChannels(context)
                val popIntent = Intent(context, FinancePopupActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(FinancePopupActivity.EXTRA_TX_ID, txId)
                    putExtra(FinancePopupActivity.EXTRA_AMOUNT, amt)
                    putExtra(FinancePopupActivity.EXTRA_MERCHANT, merch)
                    putExtra(FinancePopupActivity.EXTRA_TX_TYPE, txType)
                }
                val popPi = PendingIntent.getActivity(
                    context, 6200 + (txId.hashCode() and 0x1FF), popIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val popNotif = NotificationCompat.Builder(context, FIN_REVIEW_CHANNEL)
                    .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
                    .setColor(0xFF38BDF8.toInt())
                    .setContentTitle("${com.rushikesh.eva.config.AppBrandName} Finance • ₹${amt.toLong()}")
                    .setContentText("Tap to add note for $merch")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_CALL)
                    .setFullScreenIntent(popPi, true)
                    .setContentIntent(popPi)
                    .setAutoCancel(true)
                    .build()
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                    .notify(6200 + (txId.hashCode() and 0x1FF), popNotif)
            }
            if (needsReview && txId.isNotBlank()) {
                showClarifyNotification(context, txId, amt, question.ifBlank { "₹${amt.toLong()} ($merch) — what was this for?" })
            } else {
                showLoggedNotification(context, txId, txType, amt, merch, cat)
            }
        }

        private fun showClarifyNotification(context: Context, txId: String, amount: Double, question: String) {
            ensureFinanceChannels(context)
            val notifId = 5300 + (txId.hashCode() and 0x1FF)
            val openPi = PendingIntent.getActivity(
                context, notifId, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val remoteInput = RemoteInput.Builder(FinanceReplyReceiver.KEY_TEXT_REPLY)
                .setLabel("e.g. Petrol, Groceries, Dinner...")
                .build()
            val replyIntent = Intent(context, FinanceReplyReceiver::class.java).apply {
                action = FinanceReplyReceiver.ACTION_REPLY
                putExtra(FinanceReplyReceiver.EXTRA_TX_ID, txId)
                putExtra(FinanceReplyReceiver.EXTRA_NOTIF_ID, notifId)
            }
            val replyPi = PendingIntent.getBroadcast(
                context,
                notifId + 1000,
                replyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            val replyAction = NotificationCompat.Action.Builder(
                android.R.drawable.ic_menu_send,
                "Reply Category",
                replyPi
            ).addRemoteInput(remoteInput).build()

            val notif = NotificationCompat.Builder(context, FIN_REVIEW_CHANNEL)
                .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
                .setColor(0xFF38BDF8.toInt())
                .setLargeIcon(com.rushikesh.eva.phone.NotificationBranding.logoBitmap(context))
                .setContentTitle("${com.rushikesh.eva.config.AppBrandName} Finance • ₹${amount.toLong()} Unclear")
                .setContentText(question)
                .setStyle(NotificationCompat.BigTextStyle().bigText(question))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .addAction(replyAction)
                .build()

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(notifId, notif)
        }

        private fun showLoggedNotification(context: Context, txId: String, txType: String, amount: Double, merchant: String, category: String) {
            ensureFinanceChannels(context)
            val notifId = 5800 + (txId.hashCode() and 0xFF)
            val openPi = PendingIntent.getActivity(
                context, notifId, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val label = when (txType) {
                "income" -> "Income"
                "savings" -> "Savings"
                else -> "Expense"
            }
            val notif = NotificationCompat.Builder(context, FIN_LOG_CHANNEL)
                .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
                .setColor(0xFF38BDF8.toInt())
                .setLargeIcon(com.rushikesh.eva.phone.NotificationBranding.logoBitmap(context))
                .setContentTitle("${com.rushikesh.eva.config.AppBrandName} • $label ₹${amount.toLong()} logged")
                .setContentText("$merchant • $category")
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .build()
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(notifId, notif)
        }
    }
}
