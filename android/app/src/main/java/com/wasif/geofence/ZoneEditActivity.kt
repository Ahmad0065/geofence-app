package com.wasif.geofence

import android.app.TimePickerDialog
import android.graphics.Color
import android.os.Bundle
import android.widget.SeekBar
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polygon

class ZoneEditActivity : BaseActivity() {
    companion object { const val ZONE = "zone" }

    private lateinit var map: MapView
    private lateinit var tvRadius: TextView
    private lateinit var etStart: TextInputEditText
    private lateinit var etEnd: TextInputEditText
    private var zone: JSONObject? = null
    private var radius = 200
    private val poly by lazy { Polygon(map) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Configuration.getInstance().load(this, getSharedPreferences("osm", MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = packageName
        setContentView(R.layout.activity_zone_edit)
        zone = intent.getStringExtra(ZONE)?.let { JSONObject(it) }
        setupToolbar(if (zone == null) "New zone" else "Zone edit")

        map = findViewById(R.id.map)
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.controller.setZoom(16.0)
        val z = zone
        map.controller.setCenter(if (z != null) GeoPoint(z.getDouble("lat"), z.getDouble("lng")) else GeoPoint(32.5775, 71.5361))

        tvRadius = findViewById(R.id.tvRadius)
        etStart = findViewById(R.id.etStart)
        etEnd = findViewById(R.id.etEnd)
        val etName = findViewById<TextInputEditText>(R.id.etName)
        val seek = findViewById<SeekBar>(R.id.seek)

        if (z != null) {
            etName.setText(z.optString("name"))
            radius = z.optInt("radius", 200)
            if (!z.isNull("start_time")) etStart.setText(z.optString("start_time"))
            if (!z.isNull("end_time")) etEnd.setText(z.optString("end_time"))
        } else {
            findViewById<MaterialButton>(R.id.btnDelete).visibility = android.view.View.GONE
        }
        seek.progress = ((radius - 50) / 10).coerceIn(0, 295)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { radius = 50 + p * 10; drawCircle() }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        poly.fillPaint.color = Color.argb(40, 11, 87, 208)
        poly.outlinePaint.color = Color.rgb(11, 87, 208)
        poly.outlinePaint.strokeWidth = 5f
        map.overlays.add(poly)
        map.addMapListener(object : MapListener {
            override fun onScroll(e: ScrollEvent?): Boolean { drawCircle(); return false }
            override fun onZoom(e: ZoomEvent?): Boolean { drawCircle(); return false }
        })
        drawCircle()

        etStart.setOnClickListener { pickTime(etStart, 8) }
        etEnd.setOnClickListener { pickTime(etEnd, 16) }
        findViewById<MaterialButton>(R.id.btnClearTime).setOnClickListener { etStart.setText(""); etEnd.setText("") }

        findViewById<MaterialButton>(R.id.btnSave).setOnClickListener {
            val c = map.mapCenter
            val body = JSONObject().put("name", etName.text.toString().trim()).put("radius", radius)
                .put("start", etStart.text.toString()).put("end", etEnd.text.toString())
                .put("lat", c.latitude).put("lng", c.longitude)
            zone?.let { body.put("id", it.getInt("id")) }
            Api.call(this, "save_zone", body) { r ->
                if (r?.optBoolean("ok") == true) { Util.toast(this, "Zone saved"); finish() }
                else Util.toast(this, r?.optString("error") ?: "Could not reach the server")
            }
        }
        findViewById<MaterialButton>(R.id.btnDelete).setOnClickListener {
            val zz = zone ?: return@setOnClickListener
            MaterialAlertDialogBuilder(this).setTitle("Delete this zone?")
                .setMessage("Devices in this zone will move to the default (first) zone.")
                .setPositiveButton("Delete") { _, _ ->
                    Api.call(this, "delete_zone", JSONObject().put("id", zz.getInt("id"))) { r ->
                        if (r?.optBoolean("ok") == true) finish() else Util.toast(this, "Could not delete")
                    }
                }
                .setNegativeButton("Cancel", null).show()
        }
    }

    private fun drawCircle() {
        tvRadius.text = "Radius: $radius m"
        val c = map.mapCenter
        poly.points = Polygon.pointsAsCircle(GeoPoint(c.latitude, c.longitude), radius.toDouble())
        map.invalidate()
    }

    private fun pickTime(et: TextInputEditText, defHour: Int) {
        val cur = et.text.toString().split(":")
        val h = cur.getOrNull(0)?.toIntOrNull() ?: defHour
        val m = cur.getOrNull(1)?.toIntOrNull() ?: 0
        TimePickerDialog(this, { _, hh, mm -> et.setText(String.format("%02d:%02d", hh, mm)) }, h, m, true).show()
    }

    override fun onResume() { super.onResume(); map.onResume() }
    override fun onPause() { super.onPause(); map.onPause() }
}
