package com.wasif.geofence

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject

class AlertsActivity : BaseActivity() {

    private lateinit var tvEmpty: TextView
    private val adapter = EventAdapter { e -> openMap(e) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_alerts)
        setupToolbar("Alerts")
        tvEmpty = findViewById(R.id.tvEmpty)
        val rv = findViewById<RecyclerView>(R.id.rv)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        Api.call(this, "events") { r ->
            if (r == null || !r.optBoolean("ok")) { tvEmpty.text = "Could not load. Check your internet connection."; return@call }
            val a = r.getJSONArray("events")
            if (a.length() == 0) { tvEmpty.text = "No alerts yet"; adapter.items = JSONArray(); adapter.notifyDataSetChanged(); return@call }
            tvEmpty.visibility = View.GONE
            adapter.items = a
            adapter.notifyDataSetChanged()
        }
    }

    private fun openMap(e: JSONObject) {
        if (e.isNull("lat") || e.isNull("lng")) { Util.toast(this, "No location for this alert"); return }
        val lat = e.getDouble("lat"); val lng = e.getDouble("lng")
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng"))) }
        catch (_: Exception) { Util.toast(this, "No map app found") }
    }
}

class EventAdapter(private val onClick: (JSONObject) -> Unit) : RecyclerView.Adapter<EventAdapter.VH>() {
    var items = JSONArray()

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val bar: View = v.findViewById(R.id.bar)
        val title: TextView = v.findViewById(R.id.tvTitle)
        val msg: TextView = v.findViewById(R.id.tvMsg)
        val time: TextView = v.findViewById(R.id.tvTime)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_event, p, false))

    override fun getItemCount() = items.length()

    override fun onBindViewHolder(h: VH, pos: Int) {
        val e = items.getJSONObject(pos)
        val info = Util.eventInfo(e.optString("type"))
        h.bar.setBackgroundColor(info.color)
        h.title.text = "${info.label} — ${e.optString("name")}"
        h.title.setTextColor(info.color)
        h.msg.text = if (e.isNull("msg")) info.label else e.optString("msg")
        h.time.text = Util.localTime(e.optString("created_at"))
        h.itemView.setOnClickListener { onClick(e) }
    }
}
