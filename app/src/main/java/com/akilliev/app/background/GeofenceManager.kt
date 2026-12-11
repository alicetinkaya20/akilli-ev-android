package com.akilliev.app.background

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Pil dostu konum tabanlı otomasyon (Görev I).
 * Android'in yerleşik LocationManager proximity alert mekanizmasını kullanır;
 * yalnızca kullanıcı Ayarlar'dan etkinleştirip konum izni verdiğinde aktiftir.
 */
object GeofenceManager {

    const val ACTION_PROXIMITY = "com.akilliev.app.ACTION_HOME_PROXIMITY"

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GeofenceReceiver::class.java).apply {
            action = ACTION_PROXIMITY
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 3001, intent, flags)
    }

    @SuppressLint("MissingPermission")
    fun register(context: Context, lat: Double, lon: Double, radiusMeters: Float): Boolean {
        if (!hasLocationPermission(context)) return false
        if (lat == 0.0 && lon == 0.0) return false
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm.addProximityAlert(lat, lon, radiusMeters.coerceIn(50f, 1000f), -1L, pendingIntent(context))
        return true
    }

    @SuppressLint("MissingPermission")
    fun unregister(context: Context) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        runCatching { lm.removeProximityAlert(pendingIntent(context)) }
    }
}
