package com.wasif.geofence

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object Api {
    private val exec = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())

    private fun url(p: Prefs, action: String): URL {
        val sep = if (p.baseUrl.contains("?")) "&" else "?"
        return URL(p.baseUrl + sep + "action=" + action)
    }

    private fun readAll(c: HttpURLConnection): String {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        return stream?.bufferedReader()?.readText() ?: ""
    }

    /** Call from a background thread. Returns null on a network error. */
    fun callSync(ctx: Context, action: String, body: JSONObject = JSONObject(), readMs: Int = 20000): JSONObject? {
        return try {
            val p = Prefs(ctx)
            body.put("token", p.token)
            val c = url(p, action).openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = readMs
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val txt = readAll(c)
            JSONObject(txt).put("_http", c.responseCode)
        } catch (e: Exception) {
            null
        }
    }

    /** Call from the UI; the callback runs on the main thread. */
    fun call(ctx: Context, action: String, body: JSONObject = JSONObject(), cb: (JSONObject?) -> Unit) {
        val app = ctx.applicationContext
        exec.execute {
            val r = callSync(app, action, body)
            main.post { cb(r) }
        }
    }

    /** Photo upload (multipart). Network error par null. */
    fun upload(ctx: Context, file: File, fields: Map<String, String>): JSONObject? {
        return try {
            val p = Prefs(ctx)
            val boundary = "----gf" + System.currentTimeMillis()
            val c = url(p, "upload_photo").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 20000
            c.readTimeout = 60000
            c.setChunkedStreamingMode(0)
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            DataOutputStream(c.outputStream).use { o ->
                val all = HashMap(fields)
                all["token"] = p.token
                for ((k, v) in all) {
                    o.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n")
                    o.write(v.toByteArray())
                    o.writeBytes("\r\n")
                }
                o.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"p.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n")
                file.inputStream().use { it.copyTo(o) }
                o.writeBytes("\r\n--$boundary--\r\n")
            }
            JSONObject(readAll(c)).put("_http", c.responseCode)
        } catch (e: Exception) {
            null
        }
    }

    /** photo.php link (for Glide) */
    fun photoUrl(ctx: Context, id: Int, thumb: Boolean): String {
        val p = Prefs(ctx)
        val base = p.baseUrl.substringBeforeLast("/")
        return "$base/photo.php?id=$id&t=${if (thumb) "thumb" else "full"}&token=${p.token}"
    }
}
