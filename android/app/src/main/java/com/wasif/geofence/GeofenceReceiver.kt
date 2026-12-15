package com.wasif.geofence

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.GeofencingEvent

/** Receives Android's native geofence ENTER/EXIT events and immediately sends the location to the server. */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val ev = GeofencingEvent.fromIntent(i) ?: return
        if (ev.hasError()) return
        val loc = ev.triggeringLocation ?: return
        val app = c.applicationContext
        val pr = goAsync()
        Thread {
            try { LocationService.postLocation(app, loc) } finally { pr.finish() }
        }.start()
    }
}
