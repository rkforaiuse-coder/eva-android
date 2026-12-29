package com.rushikesh.eva.phone

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.view.KeyEvent
import com.google.gson.JsonObject
import java.net.URLEncoder

data class PhoneExecResult(val ok: Boolean, val message: String)

object PhoneToolExecutor {

    private fun JsonObject.str(key: String, def: String = ""): String =
        get(key)?.takeIf { !it.isJsonNull }?.asString ?: def

    private fun JsonObject.intVal(key: String, def: Int = -1): Int =
        runCatching { get(key)?.takeIf { !it.isJsonNull }?.asInt ?: def }.getOrDefault(def)

    private fun JsonObject.boolVal(key: String, def: Boolean = false): Boolean =
        runCatching {
            val el = get(key)?.takeIf { !it.isJsonNull } ?: return@runCatching def
            if (el.isJsonPrimitive && el.asJsonPrimitive.isBoolean) el.asBoolean
            else el.asString.equals("true", ignoreCase = true) || el.asString == "1"
        }.getOrDefault(def)

    fun execute(context: Context, action: String, args: JsonObject): PhoneExecResult {
        val act = action.trim().lowercase()
        return runCatching {
            when (act) {
                "open_app" -> openApp(context, args.str("app").ifBlank { args.str("query") }, args.boolVal("with_tree", false))
                "return_to_eg", "open_eg", "bring_to_front" -> returnToEg(context)
                "get_location", "location", "gps" -> LocationMapsHelper.getLocation(context, args)
                "maps_navigate", "navigate", "directions" -> LocationMapsHelper.navigate(context, args)
                "maps_search", "find_place", "maps" -> LocationMapsHelper.search(context, args)
                "maps_open_pin", "open_pin", "share_location" -> LocationMapsHelper.openPin(context, args)
                "list_apps" -> listApps(context, args.str("query"))
                "set_alarm" -> setAlarm(context, args.intVal("hour", 7), args.intVal("minute", 0), args.str("text", "Eva Alarm"))
                "set_timer" -> setTimer(context, args.intVal("seconds", 60), args.str("text", "Eva Timer"))
                "torch" -> toggleTorch(context, args.str("state", "on"))
                "volume" -> adjustVolume(context, args.str("direction").ifBlank { args.str("state", "up") })
                "dnd" -> toggleDnd(context, args.str("state", "on"))
                "battery" -> readBattery(context)
                "media" -> controlMedia(context, args.str("direction", "play_pause"))
                "open_url" -> openUrl(context, args.str("url"))
                "read_notifications" -> readNotifications(context, args.str("query"))
                "dial", "call" -> openDialer(context, args.str("phone"))
                "whatsapp" -> openWhatsApp(context, args.str("phone"), args.str("text").ifBlank { args.str("message") })
                "sms" -> openSms(context, args.str("phone"), args.str("text").ifBlank { args.str("message") })
                "screen_read" -> runAcc { it.readScreenTree() }
                "screen_vision", "screenshot", "look_screen" -> runAcc { it.readScreenTree() }
                "screen_tap" -> runAcc(withTree = args.boolVal("with_tree", false), settleMinMs = 190L, settleMaxMs = 500L) { it.tapTarget(args.str("target").ifBlank { args.str("text") }) }
                "screen_type" -> { val sub = args.boolVal("submit", false); runAcc(withTree = args.boolVal("with_tree", false), settleMinMs = if (sub) 380L else 170L, settleMaxMs = if (sub) 820L else 460L) { it.typeText(args.str("text"), args.str("target"), sub) } }
                "screen_scroll" -> runAcc(withTree = args.boolVal("with_tree", false), settleMinMs = 180L, settleMaxMs = 440L) { it.scroll(args.str("direction", "down")) }
                "screen_nav" -> runAcc(withTree = args.boolVal("with_tree", false), settleMinMs = 190L, settleMaxMs = 480L) { it.navigate(args.str("direction", "back")) }
                else -> PhoneExecResult(false, "Unknown phone action: $act")
            }
        }.getOrElse { err ->
            PhoneExecResult(false, err.message ?: "Phone execution error")
        }
    }

    private fun runAcc(
        withTree: Boolean = false,
        settleMinMs: Long = 190L,
        settleMaxMs: Long = 500L,
        block: (EvaAccessibilityService) -> Result<String>
    ): PhoneExecResult {
        val svc = EvaAccessibilityService.instance
            ?: return PhoneExecResult(false, "Eva Screen Agent (Accessibility) band aahe. Drawer -> Phone Control madhe ON kar.")
        val res = block(svc)
        return res.fold(
            onSuccess = { msg ->
                if (!msg.startsWith("Package:")) {
                    if (withTree) {
                        val tree = svc.readScreenTreeAfterSettle(minWaitMs = settleMinMs, maxWaitMs = settleMaxMs).getOrNull().orEmpty()
                        val cur = svc.getCurrentPackage()
                        val suffix = if (tree.isNotBlank()) "\n--- SCREEN ---\n$tree" else ""
                        PhoneExecResult(true, "VERIFIED: $msg | Foreground: $cur$suffix")
                    } else {
                        Thread.sleep(75)
                        val cur = svc.getCurrentPackage()
                        PhoneExecResult(true, "VERIFIED: $msg | Foreground: $cur")
                    }
                } else {
                    PhoneExecResult(true, msg)
                }
            },
            onFailure = { PhoneExecResult(false, "NOT_VERIFIED: ${it.message ?: "Screen action failed"}") }
        )
    }

    private fun launchableApps(context: Context): List<Pair<String, String>> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                if (PhoneSafetyGate.isPackageBlocked(pkg)) return@mapNotNull null
                val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                label to pkg
            }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
    }

    private fun listApps(context: Context, query: String): PhoneExecResult {
        val q = query.trim().lowercase()
        val apps = launchableApps(context)
            .filter { q.isBlank() || it.first.lowercase().contains(q) || it.second.lowercase().contains(q) }
            .take(35)
        if (apps.isEmpty()) return PhoneExecResult(true, "No matching allowed apps found.")
        return PhoneExecResult(true, apps.joinToString("\n") { "${it.first} (${it.second})" })
    }

    private fun returnToEg(context: Context): PhoneExecResult {
        val intent = Intent(context, com.rushikesh.eva.ui.MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
        }
        context.startActivity(intent)
        return PhoneExecResult(true, "Returned to E.G. app")
    }

    private fun openApp(context: Context, query: String, withTree: Boolean = false): PhoneExecResult {
        val q = query.trim().lowercase()
        if (q.isBlank()) return PhoneExecResult(false, "App name missing")
        if (PhoneSafetyGate.isPackageBlocked(q)) {
            return PhoneExecResult(false, "BLOCKED: Protected banking/UPI/security app.")
        }
        val apps = launchableApps(context)
        val match = apps.firstOrNull { it.second.lowercase() == q || it.first.lowercase() == q }
            ?: apps.firstOrNull { it.first.lowercase().contains(q) || it.second.lowercase().contains(q) }
            ?: return PhoneExecResult(false, "Allowed app '$query' sapadla nahi (banking/UPI apps blocked aahet).")
        val launch = context.packageManager.getLaunchIntentForPackage(match.second)
            ?: return PhoneExecResult(false, "Cannot launch ${match.first}")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        context.startActivity(launch)
        val svc = EvaAccessibilityService.instance
        if (svc != null) {
            var verified = false
            var curPkg = ""
            for (i in 0 until 56) {
                Thread.sleep(50)
                curPkg = svc.getCurrentPackage()
                if (curPkg.equals(match.second, ignoreCase = true)) {
                    verified = true
                    break
                }
            }
            return if (verified) {
                PhoneExecResult(true, "VERIFIED: Opened ${match.first} (${match.second})" + if (withTree) { val t = svc.readScreenTreeAfterSettle(minWaitMs = 180L, maxWaitMs = 680L).getOrNull().orEmpty(); if (t.isNotBlank()) "\n--- SCREEN ---\n$t" else "" } else "")
            } else {
                PhoneExecResult(false, "NOT_VERIFIED: Launch intent sent for ${match.first} (${match.second}), waited 2.8s, foreground is still '${curPkg.ifBlank { "unknown" }}'. App may still be loading or paused by OxygenOS background launch limits.")
            }
        }
        return PhoneExecResult(true, "VERIFIED: Launched ${match.first} (Accessibility off, could not inspect foreground)")
    }

    private fun setAlarm(context: Context, hour: Int, minute: Int, label: String): PhoneExecResult {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, h)
            putExtra(AlarmClock.EXTRA_MINUTES, m)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return PhoneExecResult(true, String.format("Alarm set for %02d:%02d (%s)", h, m, label))
    }

    private fun setTimer(context: Context, seconds: Int, label: String): PhoneExecResult {
        val secs = seconds.coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, secs)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return PhoneExecResult(true, "Timer started for ${secs}s ($label)")
    }

    private fun toggleTorch(context: Context, state: String): PhoneExecResult {
        val turnOn = !state.trim().lowercase().startsWith("off")
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val camId = cm.cameraIdList.firstOrNull { id ->
            val chars = cm.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm.cameraIdList.firstOrNull() ?: return PhoneExecResult(false, "No flashlight camera found")
        cm.setTorchMode(camId, turnOn)
        return PhoneExecResult(true, if (turnOn) "Flashlight turned ON" else "Flashlight turned OFF")
    }

    private fun adjustVolume(context: Context, dir: String): PhoneExecResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val low = dir.trim().lowercase()
        val pct = low.removeSuffix("%").toIntOrNull()
        when {
            pct != null -> {
                val target = ((pct.coerceIn(0, 100) / 100f) * max).toInt()
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            }
            low == "mute" || low == "silent" -> am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
            low == "max" -> am.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
            low == "down" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            else -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
        }
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return PhoneExecResult(true, "Media volume is now $cur/$max")
    }

    private fun toggleDnd(context: Context, state: String): PhoneExecResult {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            return PhoneExecResult(false, "DND permission not granted. Enable it in Drawer -> Phone Control.")
        }
        val turnOn = !state.trim().lowercase().startsWith("off")
        nm.setInterruptionFilter(
            if (turnOn) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return PhoneExecResult(true, if (turnOn) "Do Not Disturb ON" else "Do Not Disturb OFF")
    }

    private fun readBattery(context: Context): PhoneExecResult {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        return PhoneExecResult(true, "Battery: $pct% (${if (charging) "charging" else "on battery"})")
    }

    private fun controlMedia(context: Context, dir: String): PhoneExecResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val code = when (dir.trim().lowercase()) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev", "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return PhoneExecResult(true, "Media command sent: $dir")
    }

    private fun openUrl(context: Context, rawUrl: String): PhoneExecResult {
        val u = rawUrl.trim()
        if (u.isBlank()) return PhoneExecResult(false, "URL missing")
        if (PhoneSafetyGate.isUrlBlocked(u)) return PhoneExecResult(false, "BLOCKED: Payment/UPI URL scheme blocked.")
        val safeUrl = if (u.startsWith("http://") || u.startsWith("https://")) u else "https://$u"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return PhoneExecResult(true, "Opened $safeUrl")
    }

    private fun readNotifications(context: Context, query: String): PhoneExecResult {
        if (!EvaNotificationListener.isEnabled(context)) {
            return PhoneExecResult(false, "Notification Access band aahe. Drawer -> Phone Control madhe ON kar.")
        }
        return PhoneExecResult(true, EvaNotificationListener.getSummary(query))
    }

    private fun openDialer(context: Context, phone: String): PhoneExecResult {
        val num = phone.trim()
        if (num.isBlank()) return PhoneExecResult(false, "Phone number missing")
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$num")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return PhoneExecResult(true, "Opened dialer for $num")
    }

    private fun openWhatsApp(context: Context, phone: String, text: String): PhoneExecResult {
        val clean = phone.filter { it.isDigit() }
        val encoded = URLEncoder.encode(text, "UTF-8")
        val url = if (clean.isNotBlank()) "https://wa.me/$clean?text=$encoded" else "https://wa.me/?text=$encoded"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return PhoneExecResult(true, "Opened WhatsApp draft")
    }

    private fun openSms(context: Context, phone: String, text: String): PhoneExecResult {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${phone.trim()}")).apply {
            putExtra("sms_body", text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return PhoneExecResult(true, "Opened SMS draft for ${phone.trim()}")
    }
}
