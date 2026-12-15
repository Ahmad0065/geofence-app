package com.wasif.geofence

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import com.bumptech.glide.Glide
import com.google.android.material.button.MaterialButton
import org.json.JSONObject

class PhotoViewActivity : BaseActivity() {
    companion object { const val DATA = "data" }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_photo_view)
        val p = JSONObject(intent.getStringExtra(DATA) ?: "{}")
        setupToolbar(p.optString("name"))
        val id = p.optInt("id")
        Glide.with(this).load(Api.photoUrl(this, id, false)).into(findViewById<ImageView>(R.id.img))

        val status = when (p.optString("status")) { "ok" -> "✔ Verified"; "rejected" -> "✘ Rejected"; else -> "Pending review" }
        val sb = StringBuilder()
        sb.append("${Util.photoLabel(p.optString("type"))}\n")
        sb.append("Received by server: ${Util.localTime(p.optString("created_at"))}\n")
        if (!p.isNull("taken_at")) sb.append("Taken on phone: ${Util.localTime(p.optString("taken_at"))}\n")
        if (p.optInt("late") == 1) sb.append("⚠ Late upload (sent a while after it was taken)\n")
        sb.append("Status: $status")
        if (!p.isNull("note") && p.optString("note").isNotEmpty()) sb.append("\nNote: ${p.optString("note")}")
        findViewById<TextView>(R.id.tvInfo).text = sb.toString()

        fun review(st: String) {
            Api.call(this, "photo_review", JSONObject().put("id", id).put("status", st)) { r ->
                if (r?.optBoolean("ok") == true) {
                    Util.toast(this, if (st == "ok") "Marked as verified" else "Rejected; the device was asked to retake the photo")
                    finish()
                } else Util.toast(this, r?.optString("error") ?: "Could not reach the server")
            }
        }
        findViewById<MaterialButton>(R.id.btnOk).setOnClickListener { review("ok") }
        findViewById<MaterialButton>(R.id.btnReject).setOnClickListener { review("rejected") }
        findViewById<MaterialButton>(R.id.btnMap).setOnClickListener {
            if (p.isNull("lat") || p.isNull("lng")) { Util.toast(this, "No location available"); return@setOnClickListener }
            val lat = p.getDouble("lat"); val lng = p.getDouble("lng")
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng"))) }
            catch (_: Exception) { Util.toast(this, "No map app found") }
        }
    }
}
