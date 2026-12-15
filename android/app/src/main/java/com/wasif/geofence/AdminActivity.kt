package com.wasif.geofence

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline

class AdminActivity : BaseActivity() {

    private lateinit var map: MapView
    private lateinit var adapter: DeviceAdapter
    private lateinit var banner: TextView
    private lateinit var live: TextView
    private val h = Handler(Looper.getMainLooper())
    private var busy = false
    private var firstFit = true
    private var devices = listOf<JSONObject>()
    private var zones = JSONArray()
    private var zoneSig = ""
    private val markers = HashMap<Int, Marker>()
    private val zoneOverlays = ArrayList<Polygon>()
    private var trail: List<GeoPoint>? = null
    private var trailLine: Polyline? = null
    private val palette = intArrayOf(
        Color.rgb(46, 125, 50), Color.rgb(21, 101, 192), Color.rgb(239, 108, 0),
        Color.rgb(106, 27, 154), Color.rgb(0, 131, 143), Color.rgb(173, 20, 87)
    )
    private val tick = object : Runnable {
        override fun run() { refresh(); h.postDelayed(this, 3_000) }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Configuration.getInstance().load(this, getSharedPreferences("osm", MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = packageName
        setContentView(R.layout.activity_admin)
        setupToolbar("GeoFence", false)
        val p = Prefs(this)
        supportActionBar?.subtitle = "${p.name} • Group ${p.group}"

        map = findViewById(R.id.map)
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.controller.setZoom(15.0)
        map.controller.setCenter(GeoPoint(32.5775, 71.5361))
        banner = findViewById(R.id.tvBanner)
        live = findViewById(R.id.tvLive)

        adapter = DeviceAdapter(
            onLocate = { d -> focus(d) },
            onPhoto = { d -> requestPhoto(d) },
            onMenu = { d -> showDeviceMenu(d) }
        )
        val rv = findViewById<RecyclerView>(R.id.rvDevices)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter
        findViewById<FloatingActionButton>(R.id.fabFit).setOnClickListener { fitAll() }

        val nav = findViewById<BottomNavigationView>(R.id.bottomNav)
        nav.selectedItemId = R.id.nav_home
        nav.setOnItemSelectedListener {
            when (it.itemId) {
                R.id.nav_alerts -> startActivity(Intent(this, AlertsActivity::class.java))
                R.id.nav_photos -> startActivity(Intent(this, PhotosActivity::class.java))
                R.id.nav_zones -> startActivity(Intent(this, ZonesActivity::class.java))
                R.id.nav_more -> startActivity(Intent(this, SettingsActivity::class.java))
            }
            false
        }

        if (Build.VERSION.SDK_INT >= 33)
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3)
        if (p.alertsOn) ContextCompat.startForegroundService(this, Intent(this, AlertService::class.java))
        if (!Power.exempt(this) && !getSharedPreferences("geo_ui", MODE_PRIVATE).getBoolean("askedBattery", false)) {
            getSharedPreferences("geo_ui", MODE_PRIVATE).edit().putBoolean("askedBattery", true).apply()
            MaterialAlertDialogBuilder(this)
                .setTitle("Required for alerts")
                .setMessage("To receive alerts on time, this app must be exempt from battery optimization "
                    + "(Unrestricted). Tap 'Allow' on the next screen.")
                .setPositiveButton("OK") { _, _ -> Power.ask(this) }
                .setNegativeButton("Later", null).show()
        }
    }

    override fun onResume() { super.onResume(); map.onResume(); h.post(tick) }
    override fun onPause() { super.onPause(); map.onPause(); h.removeCallbacks(tick) }

    // ------------------------------------------------------------------ live refresh
    private fun refresh() {
        if (busy) return
        busy = true
        Api.call(this, "devices") { r ->
            busy = false
            val p = Prefs(this)
            if (r == null) { live.text = "● OFFLINE"; live.setTextColor(Color.parseColor("#C62828")); showBanner("Cannot reach the server. Check your internet connection and the server URL."); return@call }
            if (!r.optBoolean("ok")) {
                if (r.optInt("_http") == 401) { p.clearSession(); startActivity(Intent(this, LoginActivity::class.java)); finish() }
                return@call
            }
            live.text = "● LIVE"; live.setTextColor(Color.parseColor("#2E7D32"))

            val za = r.getJSONArray("zones")
            drawZones(za)

            val arr = r.getJSONArray("devices")
            val list = ArrayList<JSONObject>()
            val seen = HashSet<Int>()
            for (i in 0 until arr.length()) {
                val d = arr.getJSONObject(i)
                list.add(d)
                if (d.isNull("lat") || d.isNull("lng")) continue
                val id = d.getInt("id")
                seen.add(id)
                val st = DeviceAdapter.state(d)
                val pos = GeoPoint(d.getDouble("lat"), d.getDouble("lng"))
                var m = markers[id]
                if (m == null) {
                    m = Marker(map)
                    m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    map.overlays.add(m)
                    markers[id] = m
                }
                m.position = pos
                m.icon = Util.marker(this, st.fg, Util.initial(d.optString("name")))
                m.title = "${d.optString("name")} — ${st.label}"
                m.snippet = "📞 ${d.optString("phone")}  " + (if (d.isNull("age_sec")) "" else Util.ago(d.optLong("age_sec")))
            }
            val gone = markers.keys.filter { it !in seen }
            for (id in gone) { markers.remove(id)?.let { map.overlays.remove(it) } }

            devices = list
            adapter.submitList(list)
            if (firstFit && (list.any { !it.isNull("lat") } || za.length() > 0)) { fitAll(); firstFit = false }
            map.invalidate()

            // Important warnings
            val warn = StringBuilder()
            if (za.length() == 0) warn.append("No zone yet: create your first zone from 'Zones' below.  ")
            if (!Power.exempt(this)) warn.append("Turn off battery optimization (Settings).  ")
            if (!p.alertsOn) warn.append("Alerts service is off (Settings).  ")
            else if (!p.pollOk && p.lastPoll > 0) warn.append("Alerts cannot connect to the server: ${p.pollError}.  ")
            if (warn.isEmpty()) banner.visibility = View.GONE else showBanner(warn.toString().trim())
        }
    }

    private fun showBanner(t: String) { banner.text = t; banner.visibility = View.VISIBLE }

    private fun drawZones(za: JSONArray) {
        val sig = za.toString()
        if (sig == zoneSig) return
        zoneSig = sig
        for (o in zoneOverlays) map.overlays.remove(o)
        zoneOverlays.clear()
        zones = za
        for (i in 0 until za.length()) {
            val z = za.getJSONObject(i)
            val col = palette[i % palette.size]
            val poly = Polygon(map)
            poly.points = Polygon.pointsAsCircle(GeoPoint(z.getDouble("lat"), z.getDouble("lng")), z.getDouble("radius"))
            poly.fillPaint.color = Color.argb(34, Color.red(col), Color.green(col), Color.blue(col))
            poly.outlinePaint.color = col
            poly.outlinePaint.strokeWidth = 4f
            poly.title = "${z.getString("name")} (${z.getInt("radius")} m)"
            map.overlays.add(0, poly)
            zoneOverlays.add(poly)
        }
    }

    private fun fitAll() {
        val pts = ArrayList<GeoPoint>()
        for (d in devices) if (!d.isNull("lat")) pts.add(GeoPoint(d.getDouble("lat"), d.getDouble("lng")))
        for (i in 0 until zones.length()) {
            val z = zones.getJSONObject(i)
            pts.add(GeoPoint(z.getDouble("lat"), z.getDouble("lng")))
        }
        if (pts.size >= 2) map.zoomToBoundingBox(BoundingBox.fromGeoPoints(pts).increaseByScale(1.5f), true, 80)
        else if (pts.size == 1) { map.controller.setZoom(16.0); map.controller.animateTo(pts[0]) }
    }

    private fun focus(d: JSONObject) {
        if (d.isNull("lat")) { Util.toast(this, "No location received from this device yet"); return }
        map.controller.animateTo(GeoPoint(d.getDouble("lat"), d.getDouble("lng")))
        map.controller.setZoom(18.0)
    }

    // ------------------------------------------------------------------ device actions
    private fun requestPhoto(d: JSONObject) {
        Api.call(this, "request_photo", JSONObject().put("device_id", d.getInt("id"))) { r ->
            Util.toast(this, if (r?.optBoolean("ok") == true) "Photo request sent to ${d.optString("name")} (10 minutes to respond)"
                             else (r?.optString("error") ?: "Could not reach the server"))
        }
    }

    private fun showDeviceMenu(d: JSONObject) {
        val id = d.getInt("id")
        val name = d.getString("name")
        val phone = d.getString("phone")
        val items = arrayOf(
            "Show on map",
            "📷 Request verification photo",
            "Trail: last 3 hours",
            "Trail: last 24 hours",
            "Clear trail",
            "Assign zone",
            "Custom alert hours for this device",
            "Routine photo verification (interval)",
            "Send alarm / message",
            "Call",
            "Send SMS",
            "Remove device"
        )
        MaterialAlertDialogBuilder(this).setTitle(name).setItems(items) { _, w ->
            when (w) {
                0 -> focus(d)
                1 -> requestPhoto(d)
                2 -> loadTrail(id, 3)
                3 -> loadTrail(id, 24)
                4 -> { trail = null; trailLine?.let { map.overlays.remove(it) }; trailLine = null; map.invalidate() }
                5 -> assignDialog(id, name)
                6 -> scheduleDialog(id, name, d)
                7 -> verifyDialog(id, name, d.optInt("verify_every", 0))
                8 -> ringDialog(id, name)
                9 -> startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                10 -> startActivity(
                    Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone"))
                        .putExtra("sms_body", "Please return inside the boundary.")
                )
                11 -> MaterialAlertDialogBuilder(this)
                    .setTitle("Remove $name?")
                    .setMessage("This device's account, trail, photos and history will be deleted.")
                    .setPositiveButton("Remove") { _, _ ->
                        Api.call(this, "delete_device", JSONObject().put("device_id", id)) { r ->
                            Util.toast(this, if (r?.optBoolean("ok") == true) "Removed" else "Could not remove")
                            refresh()
                        }
                    }
                    .setNegativeButton("Cancel", null).show()
            }
        }.show()
    }

    private fun assignDialog(id: Int, name: String) {
        if (zones.length() == 0) { Util.toast(this, "Create a zone first"); return }
        val names = ArrayList<String>()
        names.add("Default (first zone)")
        for (i in 0 until zones.length()) names.add(zones.getJSONObject(i).getString("name"))
        MaterialAlertDialogBuilder(this).setTitle("Zone for $name").setItems(names.toTypedArray()) { _, w ->
            val zid = if (w == 0) 0 else zones.getJSONObject(w - 1).getInt("id")
            Api.call(this, "assign_zone", JSONObject().put("device_id", id).put("zone_id", zid)) { r ->
                Util.toast(this, if (r?.optBoolean("ok") == true) "Zone assigned" else "Could not assign zone")
                refresh()
            }
        }.show()
    }

    private fun scheduleDialog(id: Int, name: String, d: JSONObject) {
        val st = EditText(this)
        st.hint = "Start HH:MM (leave both empty = use zone hours)"
        st.setText(if (d.isNull("sched_start")) "" else d.getString("sched_start"))
        st.inputType = InputType.TYPE_CLASS_TEXT
        val en = EditText(this)
        en.hint = "End HH:MM"
        en.setText(if (d.isNull("sched_end")) "" else d.getString("sched_end"))
        en.inputType = InputType.TYPE_CLASS_TEXT
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(Util.dp(this, 20), Util.dp(this, 8), Util.dp(this, 20), 0)
        box.addView(st); box.addView(en)
        MaterialAlertDialogBuilder(this).setTitle("Alert hours for $name").setView(box)
            .setPositiveButton("Save") { _, _ ->
                val body = JSONObject().put("device_id", id)
                    .put("start", st.text.toString().trim()).put("end", en.text.toString().trim())
                Api.call(this, "set_device_schedule", body) { r ->
                    Util.toast(this, if (r?.optBoolean("ok") == true) "Hours saved" else (r?.optString("error") ?: "Could not reach the server"))
                    refresh()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun verifyDialog(id: Int, name: String, current: Int) {
        val labels = arrayOf("Off", "Every 30 minutes", "Every 1 hour", "Every 2 hours", "Every 4 hours")
        val mins = intArrayOf(0, 30, 60, 120, 240)
        var sel = mins.indexOf(current).let { if (it < 0) 0 else it }
        MaterialAlertDialogBuilder(this).setTitle("$name: routine photo verification")
            .setSingleChoiceItems(labels, sel) { _, w -> sel = w }
            .setPositiveButton("Save") { _, _ ->
                Api.call(this, "set_verify", JSONObject().put("device_id", id).put("minutes", mins[sel])) { r ->
                    Util.toast(this, if (r?.optBoolean("ok") == true) "Saved" else "Could not save")
                    refresh()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun ringDialog(id: Int, name: String) {
        val et = EditText(this)
        et.setText("The admin is calling you. Please get in touch immediately.")
        val box = LinearLayout(this)
        box.setPadding(Util.dp(this, 20), Util.dp(this, 8), Util.dp(this, 20), 0)
        box.addView(et, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        MaterialAlertDialogBuilder(this).setTitle("Alarm + message to $name").setView(box)
            .setPositiveButton("Send") { _, _ ->
                Api.call(this, "ring", JSONObject().put("device_id", id).put("message", et.text.toString())) { r ->
                    Util.toast(this, if (r?.optBoolean("ok") == true) "Alarm sent (the device receives it on its next update)" else "Could not send")
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun loadTrail(id: Int, hours: Int) {
        Api.call(this, "trail", JSONObject().put("device_id", id).put("hours", hours)) { r ->
            if (r == null || !r.optBoolean("ok")) { Util.toast(this, "Could not load trail"); return@call }
            val a = r.getJSONArray("points")
            if (a.length() == 0) { Util.toast(this, "No trail found for this period"); return@call }
            val pts = ArrayList<GeoPoint>()
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                pts.add(GeoPoint(o.getDouble("lat"), o.getDouble("lng")))
            }
            trail = pts
            trailLine?.let { map.overlays.remove(it) }
            val line = Polyline(map)
            line.setPoints(pts)
            line.outlinePaint.color = Color.RED
            line.outlinePaint.strokeWidth = 7f
            map.overlays.add(line)
            trailLine = line
            if (pts.size >= 2) map.zoomToBoundingBox(BoundingBox.fromGeoPoints(pts), true, 100)
            else map.controller.animateTo(pts[0])
            map.invalidate()
            Util.toast(this, "Trail: ${pts.size} points (red line)")
        }
    }
}
