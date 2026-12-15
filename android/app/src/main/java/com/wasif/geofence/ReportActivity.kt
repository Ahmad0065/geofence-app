package com.wasif.geofence

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButtonToggleGroup
import org.json.JSONObject

class ReportActivity : BaseActivity() {

    private lateinit var tvEmpty: TextView
    private lateinit var kind: MaterialButtonToggleGroup
    private lateinit var days: MaterialButtonToggleGroup
    private val adapter = CardAdapter()
    private var shareText = ""

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_report)
        setupToolbar("Attendance & Reports")
        tvEmpty = findViewById(R.id.tvEmpty)
        kind = findViewById(R.id.kindGroup)
        days = findViewById(R.id.daysGroup)
        kind.check(R.id.kAtt)
        days.check(R.id.d7)
        kind.addOnButtonCheckedListener { _, _, c -> if (c) load() }
        days.addOnButtonCheckedListener { _, _, c -> if (c) load() }
        val rv = findViewById<RecyclerView>(R.id.rv)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter
        load()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean { menuInflater.inflate(R.menu.menu_report, menu); return true }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.action_share) {
            if (shareText.isEmpty()) { Util.toast(this, "Wait for the report to load first"); return true }
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText), "Share"))
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun load() {
        val d = when (days.checkedButtonId) { R.id.d1 -> 1; R.id.d31 -> 31; else -> 7 }
        tvEmpty.visibility = View.VISIBLE
        tvEmpty.text = "Loading..."
        if (kind.checkedButtonId == R.id.kAtt) loadAttendance(d) else loadReport(d)
    }

    private fun show(items: List<Pair<String, String>>, empty: String) {
        adapter.items = items
        adapter.notifyDataSetChanged()
        tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        tvEmpty.text = empty
        shareText = items.joinToString("\n\n") { "${it.first}\n${it.second}" }
    }

    private fun loadAttendance(d: Int) {
        Api.call(this, "attendance", JSONObject().put("days", d)) { r ->
            if (r == null || !r.optBoolean("ok")) { show(emptyList(), "Could not load"); return@call }
            val rows = r.getJSONArray("rows")
            val byDate = LinkedHashMap<String, StringBuilder>()
            for (i in 0 until rows.length()) {
                val x = rows.getJSONObject(i)
                val sb = byDate.getOrPut(x.getString("date")) { StringBuilder() }
                val name = x.getString("name")
                if (x.optBoolean("present")) {
                    val inn = if (x.isNull("first_in")) "-" else x.getString("first_in")
                    val out = if (x.isNull("last_out")) "-" else x.getString("last_out")
                    sb.append("✔ $name — in $inn, out $out, time inside ${Util.hm(x.optInt("minutes"))}")
                    val pi = if (x.isNull("photo_in")) null else x.getString("photo_in")
                    val po = if (x.isNull("photo_out")) null else x.getString("photo_out")
                    if (pi != null || po != null) sb.append("\n    📷 photo check-in: ${pi ?: "-"}, check-out: ${po ?: "-"}")
                    sb.append('\n')
                } else sb.append("✘ $name — absent\n")
            }
            show(byDate.map { "📅 ${it.key}" to it.value.toString().trim() }, "No devices registered yet.")
        }
    }

    private fun loadReport(d: Int) {
        Api.call(this, "report", JSONObject().put("days", d)) { r ->
            if (r == null || !r.optBoolean("ok")) { show(emptyList(), "Could not load"); return@call }
            val rows = r.getJSONArray("rows")
            val list = ArrayList<Pair<String, String>>()
            for (i in 0 until rows.length()) {
                val x = rows.getJSONObject(i)
                list.add(
                    "👤 ${x.getString("name")}" to (
                        "Days present: ${x.optInt("days_present")}  •  Time inside: ${Util.hm(x.optInt("minutes_inside"))}\n" +
                        "Exits without permission: ${x.optInt("exits")}  •  With permission: ${x.optInt("permitted_exits")}\n" +
                        "SOS: ${x.optInt("sos")}  •  Offline: ${x.optInt("offline")}  •  Low battery: ${x.optInt("lowbatt")}\n" +
                        "Photos: ${x.optInt("photos")}  •  Verification miss: ${x.optInt("verify_missed")}\n" +
                        "Distance: ${x.optDouble("distance_km")} km")
                )
            }
            show(list, "No devices registered yet.")
        }
    }
}

class CardAdapter : RecyclerView.Adapter<CardAdapter.VH>() {
    var items: List<Pair<String, String>> = emptyList()

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.tvTitle)
        val body: TextView = v.findViewById(R.id.tvBody)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_card, p, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        h.title.text = items[pos].first
        h.body.text = items[pos].second
    }
}
