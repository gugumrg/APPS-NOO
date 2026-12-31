package com.gugum.noosmart

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * One-shot, on-device GPS capture. No location is uploaded or persisted by this helper.
 * The caller stores the returned values with the local NOO record.
 */
data class GpsPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val capturedAtMillis: Long
)

@Suppress("DEPRECATION")
suspend fun captureFreshGpsPoint(
    context: Context,
    timeoutMillis: Long = 25_000L
): GpsPoint? {
    val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val coarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    if (!fine && !coarse) return null

    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = buildList {
        if (fine && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
        if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
    }
    if (providers.isEmpty()) return null

    return suspendCancellableCoroutine { continuation ->
        val handler = Handler(Looper.getMainLooper())
        var best: Location? = null
        lateinit var timeout: Runnable
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (best == null || location.accuracy < best!!.accuracy) best = location
                // A fresh fix with <= 50 m accuracy is sufficient; otherwise keep waiting for a better fix.
                if (location.accuracy <= 50f && continuation.isActive) {
                    val point = location.toGpsPoint()
                    handler.removeCallbacks(timeout)
                    providers.forEach { runCatching { manager.removeUpdates(this) } }
                    continuation.resume(point)
                }
            }
            @Deprecated("Deprecated by Android")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }
        timeout = Runnable {
            if (continuation.isActive) {
                providers.forEach { runCatching { manager.removeUpdates(listener) } }
                continuation.resume(best?.toGpsPoint())
            }
        }
        continuation.invokeOnCancellation {
            handler.removeCallbacks(timeout)
            providers.forEach { runCatching { manager.removeUpdates(listener) } }
        }
        try {
            providers.forEach { provider ->
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
            handler.postDelayed(timeout, timeoutMillis)
        } catch (_: SecurityException) {
            handler.removeCallbacks(timeout)
            runCatching { manager.removeUpdates(listener) }
            if (continuation.isActive) continuation.resume(null)
        } catch (_: IllegalArgumentException) {
            handler.removeCallbacks(timeout)
            runCatching { manager.removeUpdates(listener) }
            if (continuation.isActive) continuation.resume(null)
        }
    }
}

private fun Location.toGpsPoint() = GpsPoint(
    latitude = latitude,
    longitude = longitude,
    accuracyMeters = accuracy,
    capturedAtMillis = time
)
