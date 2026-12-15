package com.wasif.geofence

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.BatteryManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.google.android.gms.location.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Device ki background tracking.
 * - Normal: 60s when far inside, 30s in between, 15s near the edge or outside
 * - Admin is watching the map ("fast"): 5s  => real-time
 * - Server commands (alarm, photo request) arrive in the same response (no Firebase needed)
 */
class LocationService : Service() {

    private lateinit var client: FusedLocationProviderClient
    private var curInterval = 15_000L
    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()

    private val cb = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) {
            val l = r.lastLocation ?: return
            exec.execute { postLocation(applicationContext, l) }
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    private fun request(ms: Long) {
        client.removeLocationUpdates(cb)
        val prio = if (ms >= 60_000L) Priority.PRIORITY_BALANCED_POWER_ACCURACY else Priority.PRIORITY_HIGH_ACCURACY
        val req = LocationRequest.Builder(prio, ms).setMinUpdateIntervalMillis(ms / 2).build()
        client.requestLocationUpdates(req, cb, Looper.getMainLooper())
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        AlertHelper.ensureChannels(this)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, DeviceActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, AlertHelper.CH_SERVICE)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Location sharing is on")
            .setContentText("Your location is being shared with the admin")
            .setContentIntent(open).setOngoing(true).build()
        ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)

        client = LocationServices.getFusedLocationProviderClient(this)
        request(curInterval)
        onInterval = { ms ->
            main.post { if (ms != curInterval) { curInterval = ms; request(ms) } }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        onInterval = null
        if (::client.isInitialized) client.removeLocationUpdates(cb)
        exec.shutdown()
        super.onDestroy()
    }

    companion object {
        @Volatile var onInterval: ((Long) -> Unit)? = null

        @Synchronized
        fun postLocation(c: Context, l: Location) {
            val bm = c.getSystemService(BatteryManager::class.java)
            val body = JSONObject()
                .put("lat", l.latitude).put("lng", l.longitude)
                .put("acc", l.accuracy.toDouble())
                .put("battery", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
            val p = Prefs(c)
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            val r = Api.callSync(c, "location", body)
            if (r == null) { p.lastStatus = "⚠ Cannot reach the server ($time)"; return }
            if (!r.optBoolean("ok")) { p.lastStatus = "⚠ ${r.optString("error", "Server error")} ($time)"; return }

            handleCommands(c, r)
            if (PhotoQueue.pending(c) > 0) PhotoQueue.flush(c)

            val f = r.optJSONObject("fence")
            if (f == null) { p.lastStatus = "The admin has not set a boundary yet ($time)"; onInterval?.invoke(30_000L); return }

            val rad = f.getInt("radius")
            val dist = r.optInt("dist", 0)
            val inside = r.optInt("inside", 1) == 1
            val leave = r.optInt("leave_left", 0)
            p.lastStatus = (if (inside) "✔ Inside the boundary" else if (leave > 0) "⏳ Out with permission (${leave / 60 + 1} min left)" else "⚠ Outside the boundary") +
                " — $dist m from the center (boundary $rad m) | $time"

            val key = "${f.getDouble("lat")},${f.getDouble("lng")},$rad"
            if (p.fenceKey != key) registerFence(c, f.getDouble("lat"), f.getDouble("lng"), rad, key)

            val ratio = dist.toDouble() / rad
            val ms = when {
                r.optBoolean("fast") -> 5_000L
                ratio < 0.5 -> 60_000L
                ratio < 0.8 -> 30_000L
                else -> 15_000L
            }
            onInterval?.invoke(ms)
        }

        private fun handleCommands(c: Context, r: JSONObject) {
            val cmds = r.optJSONArray("cmds") ?: return
            for (i in 0 until cmds.length()) {
                val m = cmds.getJSONObject(i)
                when (m.optString("type")) {
                    "alarm" -> AlertHelper.alarm(c, m.optString("message", "Please get in touch"))
                    "photo" -> AlertHelper.photoRequest(c, m.optInt("request_id"), m.optString("reason"), m.optInt("due_min", 10))
                }
            }
        }

        @SuppressLint("MissingPermission")
        fun registerFence(c: Context, lat: Double, lng: Double, radius: Int, key: String) {
            val g = Geofence.Builder()
                .setRequestId("fence")
                .setCircularRegion(lat, lng, radius.toFloat())
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                .build()
            val req = GeofencingRequest.Builder().setInitialTrigger(0).addGeofence(g).build()
            val pi = PendingIntent.getBroadcast(
                c, 0, Intent(c, GeofenceReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            LocationServices.getGeofencingClient(c).addGeofences(req, pi)
                .addOnSuccessListener { Prefs(c).fenceKey = key }
        }
    }
}
