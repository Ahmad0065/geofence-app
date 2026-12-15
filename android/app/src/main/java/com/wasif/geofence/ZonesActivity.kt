package com.wasif.geofence

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import org.json.JSONArray
import org.json.JSONObject

class ZonesActivity : BaseActivity() {

    private lateinit var tvEmpty: TextView
    private val adapter = ZoneAdapter { z ->
        startActivity(Intent(this, ZoneEditActivity::class.java).putExtra(ZoneEditActivity.ZONE, z.toString()))
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_zones)
        setupToolbar("Zones (boundaries)")
        tvEmpty = findViewById(R.id.tvEmpty)
        val rv = findViewById<RecyclerView>(R.id.rv)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter
        findViewById<ExtendedFloatingActionButton>(R.id.fabAdd).setOnClickListener {
            startActivity(Intent(this, ZoneEditActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        Api.call(this, "devices") { r ->
            if (r == null || !r.optBoolean("ok")) { tvEmpty.text = "Could not load. Check your internet connection."; return@call }
            val z = r.getJSONArray("zones")
            adapter.items = z
            adapter.notifyDataSetChanged()
            tvEmpty.visibility = if (z.length() == 0) View.VISIBLE else View.GONE
            tvEmpty.text = "No zones yet. Tap 'New zone' and place a boundary on the map."
        }
    }
}

class ZoneAdapter(private val onClick: (JSONObject) -> Unit) : RecyclerView.Adapter<ZoneAdapter.VH>() {
    var items = JSONArray()

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val name: TextView = v.findViewById(R.id.tvName)
        val info: TextView = v.findViewById(R.id.tvInfo)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_zone, p, false))

    override fun getItemCount() = items.length()

    override fun onBindViewHolder(h: VH, pos: Int) {
        val z = items.getJSONObject(pos)
        h.name.text = z.optString("name")
        val t = if (z.isNull("start_time")) "always" else "${z.optString("start_time")} – ${z.optString("end_time")}"
        h.info.text = "Radius ${z.optInt("radius")} m • Alert hours: $t"
        h.itemView.setOnClickListener { onClick(z) }
    }
}
