package com.wasif.geofence

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.button.MaterialButtonToggleGroup
import org.json.JSONArray
import org.json.JSONObject

class PhotosActivity : BaseActivity() {

    private lateinit var tvEmpty: TextView
    private lateinit var group: MaterialButtonToggleGroup
    private val adapter = PhotoAdapter { p ->
        startActivity(Intent(this, PhotoViewActivity::class.java).putExtra(PhotoViewActivity.DATA, p.toString()))
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_photos)
        setupToolbar("Verification photos")
        tvEmpty = findViewById(R.id.tvEmpty)
        group = findViewById(R.id.filterGroup)
        group.check(R.id.fAll)
        group.addOnButtonCheckedListener { _, _, checked -> if (checked) load() }
        val rv = findViewById<RecyclerView>(R.id.rv)
        rv.layoutManager = GridLayoutManager(this, 2)
        rv.adapter = adapter
    }

    override fun onResume() { super.onResume(); load() }

    private fun load() {
        val body = JSONObject()
        when (group.checkedButtonId) {
            R.id.fPending -> body.put("status", "pending")
            R.id.fRejected -> body.put("status", "rejected")
        }
        Api.call(this, "photos", body) { r ->
            if (r == null || !r.optBoolean("ok")) { tvEmpty.visibility = View.VISIBLE; tvEmpty.text = "Could not load. Check your internet connection."; return@call }
            val a = r.getJSONArray("photos")
            adapter.items = a
            adapter.notifyDataSetChanged()
            tvEmpty.visibility = if (a.length() == 0) View.VISIBLE else View.GONE
            tvEmpty.text = "No photos yet. Tap a device and choose '📷 Request verification photo', or the device will send check-in/out photos itself."
        }
    }
}

class PhotoAdapter(private val onClick: (JSONObject) -> Unit) : RecyclerView.Adapter<PhotoAdapter.VH>() {
    var items = JSONArray()

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val img: ImageView = v.findViewById(R.id.img)
        val name: TextView = v.findViewById(R.id.tvName)
        val type: TextView = v.findViewById(R.id.tvType)
        val time: TextView = v.findViewById(R.id.tvTime)
        val status: TextView = v.findViewById(R.id.tvStatus)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_photo, p, false))

    override fun getItemCount() = items.length()

    override fun onBindViewHolder(h: VH, pos: Int) {
        val p = items.getJSONObject(pos)
        Glide.with(h.img).load(Api.photoUrl(h.img.context, p.getInt("id"), true)).centerCrop().into(h.img)
        h.name.text = p.optString("name")
        h.type.text = Util.photoLabel(p.optString("type"))
        h.time.text = Util.localTime(p.optString("created_at"))
        val (txt, fg, bg) = when (p.optString("status")) {
            "ok" -> Triple("✔ Verified", Color.parseColor("#2E7D32"), Color.parseColor("#E3F4E6"))
            "rejected" -> Triple("✘ Rejected", Color.parseColor("#C62828"), Color.parseColor("#FBE4E4"))
            else -> Triple("Pending review", Color.parseColor("#B26A00"), Color.parseColor("#FFF1D6"))
        }
        h.status.text = if (p.optInt("late") == 1) "$txt • late" else txt
        h.status.setTextColor(fg)
        h.status.backgroundTintList = ColorStateList.valueOf(bg)
        h.itemView.setOnClickListener { onClick(p) }
    }
}
