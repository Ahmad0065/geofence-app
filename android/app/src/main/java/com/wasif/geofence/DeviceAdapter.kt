package com.wasif.geofence

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject

class St(val label: String, val fg: Int, val bg: Int)

class DeviceAdapter(
    private val onLocate: (JSONObject) -> Unit,
    private val onPhoto: (JSONObject) -> Unit,
    private val onMenu: (JSONObject) -> Unit
) : ListAdapter<JSONObject, DeviceAdapter.VH>(Diff) {

    object Diff : DiffUtil.ItemCallback<JSONObject>() {
        override fun areItemsTheSame(a: JSONObject, b: JSONObject) = a.optInt("id") == b.optInt("id")
        override fun areContentsTheSame(a: JSONObject, b: JSONObject) = a.toString() == b.toString()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val avatar: TextView = v.findViewById(R.id.tvAvatar)
        val name: TextView = v.findViewById(R.id.tvName)
        val status: TextView = v.findViewById(R.id.tvStatus)
        val meta: TextView = v.findViewById(R.id.tvMeta)
        val locate: ImageButton = v.findViewById(R.id.btnLocate)
        val photo: ImageButton = v.findViewById(R.id.btnPhoto)
        val more: ImageButton = v.findViewById(R.id.btnMore)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_device, p, false))

    override fun onBindViewHolder(h: VH, pos: Int) {
        val d = getItem(pos)
        val st = state(d)
        h.avatar.text = Util.initial(d.optString("name"))
        h.avatar.backgroundTintList = ColorStateList.valueOf(st.fg)
        h.name.text = d.optString("name")
        h.status.text = st.label
        h.status.setTextColor(st.fg)
        h.status.backgroundTintList = ColorStateList.valueOf(st.bg)

        val parts = ArrayList<String>()
        parts.add(if (d.isNull("zone_name")) "zone: default" else d.optString("zone_name"))
        if (!d.isNull("battery")) parts.add("🔋${d.optInt("battery")}%")
        parts.add(if (d.isNull("age_sec")) "never" else Util.ago(d.optLong("age_sec")))
        if (!d.isNull("sched_start")) parts.add("⏰ ${d.optString("sched_start")}-${d.optString("sched_end")}")
        if (d.optInt("leave_left", 0) > 0) parts.add("permission ${d.optInt("leave_left") / 60 + 1} min left")
        if (d.optInt("pending_req", 0) > 0) parts.add("📷 photo pending")
        if (d.optInt("verify_every", 0) > 0) parts.add("🔁 verify ${d.optInt("verify_every")}m")
        h.meta.text = parts.joinToString(" • ")

        h.itemView.setOnClickListener { onMenu(d) }
        h.locate.setOnClickListener { onLocate(d) }
        h.photo.setOnClickListener { onPhoto(d) }
        h.more.setOnClickListener { onMenu(d) }
    }

    companion object {
        private val GREEN = Color.parseColor("#2E7D32"); private val GREEN_BG = Color.parseColor("#E3F4E6")
        private val RED = Color.parseColor("#C62828"); private val RED_BG = Color.parseColor("#FBE4E4")
        private val AMBER = Color.parseColor("#B26A00"); private val AMBER_BG = Color.parseColor("#FFF1D6")
        private val GREY = Color.parseColor("#5F6B7A"); private val GREY_BG = Color.parseColor("#E8ECF1")

        fun state(d: JSONObject): St {
            val age = if (d.isNull("age_sec")) -1L else d.optLong("age_sec")
            return when {
                age < 0 -> St("Not connected yet", GREY, GREY_BG)
                age > 600 -> St("Offline", GREY, GREY_BG)
                d.isNull("inside") -> St("No zone set", GREY, GREY_BG)
                d.optInt("inside") == 1 -> St("● Inside boundary", GREEN, GREEN_BG)
                d.optInt("leave_left", 0) > 0 -> St("⏳ Out with permission", AMBER, AMBER_BG)
                else -> St("⚠ Outside boundary", RED, RED_BG)
            }
        }
    }
}
