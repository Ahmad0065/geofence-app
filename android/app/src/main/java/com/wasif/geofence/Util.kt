package com.wasif.geofence

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class EvInfo(val label: String, val color: Int, val critical: Boolean)

object Util {
    fun toast(c: Context, m: String) = Toast.makeText(c, m, Toast.LENGTH_LONG).show()

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun ago(s: Long): String = when {
        s < 10 -> "just now"
        s < 60 -> "$s sec ago"
        s < 3600 -> "${s / 60} min ago"
        s < 86400 -> "${s / 3600} h ago"
        else -> "${s / 86400} d ago"
    }

    fun hm(min: Int) = "${min / 60}h ${min % 60}m"

    private val inFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    private val outFmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())

    /** Server UTC time -> phone local time */
    fun localTime(utc: String): String = try {
        synchronized(this) { outFmt.format(inFmt.parse(utc)!!) }
    } catch (_: Exception) { utc }

    fun initial(name: String) = name.trim().firstOrNull()?.uppercase() ?: "?"

    fun eventInfo(type: String): EvInfo = when (type) {
        "exit" -> EvInfo("Left boundary without permission", 0xFFC62828.toInt(), true)
        "exit_ok" -> EvInfo("Left boundary with permission", 0xFFB26A00.toInt(), false)
        "overdue" -> EvInfo("Permitted time outside has ended", 0xFFC62828.toInt(), true)
        "reminder" -> EvInfo("Still outside", 0xFFE65100.toInt(), true)
        "enter" -> EvInfo("Back inside the boundary", 0xFF2E7D32.toInt(), false)
        "sos" -> EvInfo("SOS", 0xFFB71C1C.toInt(), true)
        "offline" -> EvInfo("Went offline", 0xFF5F6B7A.toInt(), false)
        "lowbatt" -> EvInfo("Low battery", 0xFFE65100.toInt(), false)
        "photo" -> EvInfo("Verification photo", 0xFF0B57D0.toInt(), false)
        "leave" -> EvInfo("Permission to go outside (photo)", 0xFF00897B.toInt(), false)
        "verify_miss" -> EvInfo("Verification photo not sent", 0xFF6A1B9A.toInt(), true)
        "no_checkin" -> EvInfo("Check-in photo missing", 0xFF6A1B9A.toInt(), false)
        else -> EvInfo(type, 0xFF5F6B7A.toInt(), false)
    }

    fun photoLabel(type: String) = when (type) {
        "checkin" -> "Check-in"
        "checkout" -> "Check-out"
        "leave" -> "Before going outside"
        "periodic" -> "Verification (periodic)"
        else -> "Verification"
    }

    private val markerCache = HashMap<String, BitmapDrawable>()

    /** Map ka gol marker (rang + pehla harf) */
    fun marker(c: Context, color: Int, letter: String): BitmapDrawable =
        markerCache.getOrPut("$color$letter") {
            val s = dp(c, 38)
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = Color.WHITE
            cv.drawCircle(s / 2f, s / 2f, s / 2f, p)
            p.color = color
            cv.drawCircle(s / 2f, s / 2f, s / 2f - dp(c, 3), p)
            p.color = Color.WHITE
            p.textSize = s * 0.45f
            p.textAlign = Paint.Align.CENTER
            p.isFakeBoldText = true
            cv.drawText(letter, s / 2f, s / 2f - (p.descent() + p.ascent()) / 2f, p)
            BitmapDrawable(c.resources, bmp)
        }
}
