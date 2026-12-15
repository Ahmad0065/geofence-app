package com.wasif.geofence

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * A photo is first saved on the phone, then uploaded. If there is no internet,
 * it is uploaded automatically later (on the next location service cycle).
 */
object PhotoQueue {
    private fun dir(c: Context) = File(c.filesDir, "photoq").apply { mkdirs() }

    fun enqueue(c: Context, jpeg: ByteArray, meta: JSONObject) {
        val id = System.currentTimeMillis().toString()
        File(dir(c), "$id.jpg").writeBytes(jpeg)
        File(dir(c), "$id.json").writeText(meta.toString())
    }

    fun pending(c: Context): Int = dir(c).listFiles { f -> f.name.endsWith(".json") }?.size ?: 0

    /** Number of photos uploaded */
    @Synchronized
    fun flush(c: Context): Int {
        var sent = 0
        val metas = dir(c).listFiles { f -> f.name.endsWith(".json") }?.sortedBy { it.name } ?: return 0
        for (mf in metas) {
            val jf = File(mf.parentFile, mf.name.removeSuffix(".json") + ".jpg")
            if (!jf.exists()) { mf.delete(); continue }
            val meta = try { JSONObject(mf.readText()) } catch (_: Exception) { mf.delete(); jf.delete(); continue }
            val fields = HashMap<String, String>()
            for (k in meta.keys()) fields[k] = meta.optString(k)
            val r = Api.upload(c, jf, fields) ?: break              // no internet: try again later
            if (r.optBoolean("ok")) {
                mf.delete(); jf.delete(); sent++
            } else {
                val http = r.optInt("_http")
                if (http >= 500 || http == 401) break               // server/login problem: retry later
                mf.delete(); jf.delete()                            // the photo itself is invalid: drop it
            }
        }
        return sent
    }
}
