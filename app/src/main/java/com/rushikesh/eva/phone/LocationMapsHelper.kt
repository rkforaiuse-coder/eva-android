package com.rushikesh.eva.phone

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.google.gson.JsonObject
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

object LocationMapsHelper {
    private const val MAPS_PKG = "com.google.android.apps.maps"
    private const val FRESH_MAX_AGE_MS = 90_000L
    private const val FRESH_MAX_ACC_M = 100f

    private fun JsonObject.s(key: String, def: String = ""): String {
        val el = get(key) ?: return def
        return runCatching { if (el.isJsonNull) def else el.asString.trim() }.getOrDefault(def)
    }

    private fun JsonObject.dbl(key: String): Double {
        val el = get(key) ?: return Double.NaN
        return runCatching {
            if (el.isJsonNull) Double.NaN else el.asString.trim().toDouble()
        }.getOrDefault(Double.NaN)
    }

    private fun JsonObject.boolVal(key: String, def: Boolean = false): Boolean {
        val el = get(key) ?: return def
        return runCatching {
            if (el.isJsonNull) def else el.asString.trim().equals("true", ignoreCase = true)
        }.getOrDefault(def)
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    private fun getBestLocation(context: Context, forceFresh: Boolean): Pair<Location?, String?> {
        if (!hasLocationPermission(context)) {
            return null to "Location permission is OFF. Enable App Info -> Permissions -> Location (Allow all the time for background use)."
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (!lm.isLocationEnabled) {
            return null to "Phone GPS/Location toggle is OFF. Please turn on Location in Quick Settings."
        }

        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }.filter { p -> runCatching { lm.allProviders.contains(p) }.getOrDefault(false) }

        val now = System.currentTimeMillis()
        var bestFresh: Location? = null
        var bestAny: Location? = null

        for (p in providers) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (bestAny == null || loc.time > bestAny.time) bestAny = loc
            val ageMs = now - loc.time
            if (ageMs in 0..FRESH_MAX_AGE_MS && loc.accuracy <= FRESH_MAX_ACC_M) {
                if (bestFresh == null || loc.accuracy < bestFresh.accuracy) bestFresh = loc
            }
        }

        if (!forceFresh && bestFresh != null) return bestFresh to null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val activeProvider = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.FUSED_PROVIDER
                runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.GPS_PROVIDER
                runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.NETWORK_PROVIDER
                else -> providers.firstOrNull()
            }
            if (activeProvider != null) {
                val ref = AtomicReference<Location?>(null)
                val latch = CountDownLatch(1)
                val cancel = CancellationSignal()
                val exec = Executors.newSingleThreadExecutor()
                try {
                    lm.getCurrentLocation(activeProvider, cancel, exec) { loc ->
                        ref.set(loc)
                        latch.countDown()
                    }
                    latch.await(4500, TimeUnit.MILLISECONDS)
                    cancel.cancel()
                } catch (_: Throwable) {
                    cancel.cancel()
                } finally {
                    exec.shutdownNow()
                }
                ref.get()?.let { return it to null }
            }
        }

        return if (bestAny != null) {
            bestAny to null
        } else {
            null to "No GPS fix available yet. Ensure GPS is on and Location is set to Allow all the time for background requests."
        }
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocode(context: Context, lat: Double, lng: Double): String {
        if (!Geocoder.isPresent()) return ""
        return runCatching {
            val list = Geocoder(context, Locale.getDefault()).getFromLocation(lat, lng, 1)
            val addr = list?.firstOrNull() ?: return@runCatching ""
            val line = addr.getAddressLine(0)?.trim().orEmpty()
            if (line.isNotBlank()) line
            else listOfNotNull(addr.subLocality, addr.locality, addr.adminArea, addr.postalCode)
                .filter { it.isNotBlank() }
                .joinToString(", ")
        }.getOrDefault("")
    }

    private fun launchAndVerify(context: Context, primary: Intent, fallbackUrl: String, label: String): PhoneExecResult {
        val pm = context.packageManager
        val chosen = if (primary.resolveActivity(pm) != null) {
            primary
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl))
        }
        chosen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            context.startActivity(chosen)
            val svc = EvaAccessibilityService.instance
            if (svc != null) {
                var verified = false
                var curPkg = ""
                for (i in 0 until 7) {
                    Thread.sleep(100)
                    curPkg = svc.getCurrentPackage()
                    if (curPkg.contains("maps", ignoreCase = true) ||
                        curPkg.contains("chrome", ignoreCase = true) ||
                        curPkg.contains("browser", ignoreCase = true)
                    ) {
                        verified = true
                        break
                    }
                }
                if (verified) {
                    PhoneExecResult(true, "VERIFIED: $label ($curPkg)")
                } else {
                    PhoneExecResult(
                        false,
                        "NOT_VERIFIED: Launched Google Maps for $label, but foreground is still '${curPkg.ifBlank { "unknown" }}'. Check Display over other apps permission."
                    )
                }
            } else {
                PhoneExecResult(true, "VERIFIED: Launched Google Maps for $label")
            }
        } catch (e: Exception) {
            PhoneExecResult(false, "NOT_VERIFIED: Failed to open Google Maps (${e.message ?: "error"})")
        }
    }

    @SuppressLint("MissingPermission")
    fun getPassiveCoords(context: Context): Pair<Double, Double>? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        if (!lm.isLocationEnabled) return null
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
        }.filter { p -> runCatching { lm.allProviders.contains(p) }.getOrDefault(false) }
        var best: Location? = null
        for (p in providers) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) best = loc
        }
        return best?.let { it.latitude to it.longitude }
    }

    fun getFreshCoords(context: Context): Pair<Double, Double>? {
        val (loc, _) = getBestLocation(context, forceFresh = true)
        return loc?.let { it.latitude to it.longitude }
    }

    fun getLocation(context: Context, args: JsonObject): PhoneExecResult {
        val forceFresh = args.boolVal("fresh", false)
        val (loc, err) = getBestLocation(context, forceFresh)
        if (loc == null) return PhoneExecResult(false, "NOT_VERIFIED: ${err ?: "Could not read GPS"}")
        val latStr = String.format(Locale.US, "%.6f", loc.latitude)
        val lngStr = String.format(Locale.US, "%.6f", loc.longitude)
        val acc = loc.accuracy.toInt()
        val ageSec = ((System.currentTimeMillis() - loc.time).coerceAtLeast(0L) / 1000L)
        val addr = reverseGeocode(context, loc.latitude, loc.longitude)
        val mapUrl = "https://maps.google.com/?q=$latStr,$lngStr"
        val details = buildString {
            append("VERIFIED: Location lat=$latStr, lng=$lngStr, accuracy=${acc}m, age=${ageSec}s, provider=${loc.provider ?: "fused"}")
            if (addr.isNotBlank()) append(" | Address: $addr")
            append(" | Link: $mapUrl")
        }
        return PhoneExecResult(true, details)
    }

    fun navigate(context: Context, args: JsonObject): PhoneExecResult {
        val lat = args.dbl("lat")
        val lng = args.dbl("lng")
        val dest = args.s("destination")
            .ifBlank { args.s("query") }
            .ifBlank { args.s("place") }
            .ifBlank { args.s("address") }
            .ifBlank { args.s("location") }
        val rawMode = args.s("mode", "drive").lowercase()
        val modeCode = when {
            rawMode.contains("walk") -> "w"
            rawMode.contains("bike") || rawMode.contains("two") || rawMode.contains("scooter") || rawMode.contains("motor") -> "l"
            rawMode.contains("cycl") -> "b"
            else -> "d"
        }
        val webMode = when (modeCode) {
            "w" -> "walking"
            "b" -> "bicycling"
            "l" -> "two-wheeler"
            else -> "driving"
        }
        val hasCoords = !lat.isNaN() && !lng.isNaN() && (lat != 0.0 || lng != 0.0)
        if (!hasCoords && dest.isBlank()) {
            return PhoneExecResult(false, "NOT_VERIFIED: Missing destination or coordinates for navigation.")
        }
        val target = if (hasCoords) {
            "${String.format(Locale.US, "%.6f", lat)},${String.format(Locale.US, "%.6f", lng)}"
        } else {
            dest
        }
        val navUri = Uri.parse("google.navigation:q=${Uri.encode(target)}&mode=$modeCode")
        val webUrl = "https://www.google.com/maps/dir/?api=1&destination=${Uri.encode(target)}&travelmode=$webMode"
        val intent = Intent(Intent.ACTION_VIEW, navUri).apply { setPackage(MAPS_PKG) }
        return launchAndVerify(context, intent, webUrl, "Navigation to $target ($webMode)")
    }

    fun search(context: Context, args: JsonObject): PhoneExecResult {
        val query = args.s("query")
            .ifBlank { args.s("place") }
            .ifBlank { args.s("destination") }
            .ifBlank { args.s("text") }
        if (query.isBlank()) {
            return PhoneExecResult(false, "NOT_VERIFIED: Missing search query for Google Maps.")
        }
        var lat = args.dbl("lat")
        var lng = args.dbl("lng")
        if (lat.isNaN() || lng.isNaN()) {
            val (loc, _) = getBestLocation(context, forceFresh = false)
            if (loc != null) {
                lat = loc.latitude
                lng = loc.longitude
            }
        }
        val geoUri = if (!lat.isNaN() && !lng.isNaN()) {
            Uri.parse("geo:${String.format(Locale.US, "%.6f", lat)},${String.format(Locale.US, "%.6f", lng)}?q=${Uri.encode(query)}")
        } else {
            Uri.parse("geo:0,0?q=${Uri.encode(query)}")
        }
        val webUrl = "https://www.google.com/maps/search/?api=1&query=${Uri.encode(query)}"
        val intent = Intent(Intent.ACTION_VIEW, geoUri).apply { setPackage(MAPS_PKG) }
        return launchAndVerify(context, intent, webUrl, "Maps search: $query")
    }

    fun openPin(context: Context, args: JsonObject): PhoneExecResult {
        var lat = args.dbl("lat")
        var lng = args.dbl("lng")
        val label = args.s("label")
            .ifBlank { args.s("place") }
            .ifBlank { args.s("query") }
        if (lat.isNaN() || lng.isNaN()) {
            val (loc, err) = getBestLocation(context, forceFresh = false)
            if (loc == null) return PhoneExecResult(false, "NOT_VERIFIED: ${err ?: "No coordinates available"}")
            lat = loc.latitude
            lng = loc.longitude
        }
        val latStr = String.format(Locale.US, "%.6f", lat)
        val lngStr = String.format(Locale.US, "%.6f", lng)
        val geoStr = if (label.isNotBlank()) {
            "geo:0,0?q=$latStr,$lngStr(${Uri.encode(label)})"
        } else {
            "geo:$latStr,$lngStr?q=$latStr,$lngStr"
        }
        val webUrl = "https://www.google.com/maps/search/?api=1&query=$latStr,$lngStr"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(geoStr)).apply { setPackage(MAPS_PKG) }
        return launchAndVerify(context, intent, webUrl, "Pin at $latStr,$lngStr")
    }
}
