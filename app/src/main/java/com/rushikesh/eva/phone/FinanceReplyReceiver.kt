package com.rushikesh.eva.phone

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.data.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class FinanceReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val txId = intent.getStringExtra(EXTRA_TX_ID).orEmpty()
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        if (txId.isBlank()) return

        val remote = RemoteInput.getResultsFromIntent(intent)
        val replyText = remote?.getCharSequence(KEY_TEXT_REPLY)?.toString()?.trim().orEmpty()
        val quickCat = intent.getStringExtra(EXTRA_QUICK_CAT).orEmpty()
        if (replyText.isBlank() && quickCat.isBlank()) return

        val pending = goAsync()
        Thread {
            try {
                val base = runBlocking {
                    SettingsStore(context.applicationContext).settingsFlow.first().cleanWorkerUrl().trimEnd('/')
                }
                val client = com.rushikesh.eva.network.EgAuth.newClientBuilder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .build()
                val body = JsonObject().apply {
                    if (quickCat.isNotBlank()) addProperty("category", quickCat)
                    if (replyText.isNotBlank()) addProperty("reply", replyText)
                    addProperty("learn", true)
                }
                val req = Request.Builder()
                    .url("$base/api/finance/tx/$txId/clarify")
                    .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    val obj = runCatching { Gson().fromJson(raw, JsonObject::class.java) }.getOrNull()
                    val cat = obj?.get("category")?.takeIf { !it.isJsonNull }?.asString ?: (quickCat.ifBlank { "Updated" })
                    val amt = obj?.get("amount")?.asDouble ?: 0.0
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    if (resp.isSuccessful && notifId != 0) {
                        val done = NotificationCompat.Builder(context, EvaNotificationListener.FIN_LOG_CHANNEL)
                            .setSmallIcon(com.rushikesh.eva.R.drawable.ic_eg_notif)
                .setColor(0xFF38BDF8.toInt())
                .setLargeIcon(com.rushikesh.eva.phone.NotificationBranding.logoBitmap(context))
                            .setContentTitle("${com.rushikesh.eva.config.AppBrandName} Finance • Saved")
                            .setContentText("₹${amt.toLong()} categorized under $cat")
                            .setAutoCancel(true)
                            .build()
                        nm.notify(notifId, done)
                    }
                }
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_REPLY = "com.rushikesh.eva.finance.QUICK_REPLY"
        const val KEY_TEXT_REPLY = "finance_reply_text"
        const val EXTRA_TX_ID = "tx_id"
        const val EXTRA_NOTIF_ID = "notif_id"
        const val EXTRA_QUICK_CAT = "quick_cat"
    }
}
