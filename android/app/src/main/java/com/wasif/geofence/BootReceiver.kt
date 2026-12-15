package com.wasif.geofence

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val p = Prefs(c)
        if (p.token.isEmpty()) return
        val locOk = ContextCompat.checkSelfPermission(c, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (p.role == "device" && p.tracking && locOk)
            ContextCompat.startForegroundService(c, Intent(c, LocationService::class.java))
        if (p.role == "admin" && p.alertsOn)
            ContextCompat.startForegroundService(c, Intent(c, AlertService::class.java))
    }
}
