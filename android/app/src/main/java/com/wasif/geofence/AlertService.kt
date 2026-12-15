package com.wasif.geofence

import android.Manifest
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * Runs on the admin phone:
 *  1) Receives alerts from the server via long-polling (no Firebase needed) and shows notifications
 *  2) If "SMS gateway" is on, sends SMS messages from the server's SMS queue
 */
class AlertService : Service() {

    @Volatile private var running = false
    private var thread: Thread? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        AlertHelper.ensureChannels(this)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, AdminActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, AlertHelper.CH_SERVICE)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("GeoFence alerts are on")
            .setContentText("Monitoring your devices")
            .setContentIntent(open).setOngoing(true).build()
        ServiceCompat.startForeground(this, 2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (!running) {
            running = true
            thread = Thread { loop() }.also { it.start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        thread?.interrupt()
        super.onDestroy()
    }

    private fun loop() {
        while (running) {
            val t0 = System.currentTimeMillis()
            try { pollOnce() } catch (_: InterruptedException) { break } catch (_: Exception) { }
            val spent = System.currentTimeMillis() - t0
            if (spent < 4000) {
                try { Thread.sleep(5000 - spent) } catch (_: InterruptedException) { break }
            }
        }
    }

    private fun smsAllowed() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    private fun pollOnce() {
        val p = Prefs(this)
        if (p.token.isEmpty()) { stopSelf(); return }
        val sms = p.smsGateway && smsAllowed()
        val body = JSONObject().put("since_id", p.lastEventId).put("sms", if (sms) 1 else 0).put("wait", 20)
        val r = Api.callSync(this, "poll", body, 45_000)
        if (r == null) { p.pollOk = false; p.pollError = "Could not reach the server"; return }
        if (!r.optBoolean("ok")) {
            p.pollOk = false
            p.pollError = r.optString("error", "Error")
            if (r.optInt("_http") == 401) stopSelf()
            return
        }
        p.pollOk = true
        p.pollError = ""
        p.lastPoll = System.currentTimeMillis()

        val max = r.optInt("max_id")
        if (p.lastEventId < 0) { p.lastEventId = max; return }   // pehli dafa: purani alerts na dikhayen

        val ev = r.optJSONArray("events") ?: JSONArray()
        for (i in 0 until ev.length()) {
            val e = ev.getJSONObject(i)
            val id = e.getInt("id")
            val info = Util.eventInfo(e.getString("type"))
            val target = if (e.getString("type") == "photo" || e.getString("type") == "leave") PhotosActivity::class.java else AlertsActivity::class.java
            AlertHelper.notify(
                this, 10_000 + id, "${info.label} — ${e.optString("name")}",
                e.optString("msg", info.label),
                if (info.critical) e.optString("phone").ifEmpty { null } else null,
                info.critical, target
            )
            if (id > p.lastEventId) p.lastEventId = id
        }

        val jobs = r.optJSONArray("sms")
        if (jobs != null && jobs.length() > 0) {
            val okIds = JSONArray(); val badIds = JSONArray()
            for (i in 0 until jobs.length()) {
                val j = jobs.getJSONObject(i)
                if (sendSms(j.getString("to_phone"), j.getString("text"))) okIds.put(j.getInt("id")) else badIds.put(j.getInt("id"))
            }
            if (okIds.length() > 0) Api.callSync(this, "sms_ack", JSONObject().put("ids", okIds).put("ok", true))
            if (badIds.length() > 0) Api.callSync(this, "sms_ack", JSONObject().put("ids", badIds).put("ok", false))
        }
    }

    private fun sendSms(to: String, text: String): Boolean = try {
        val sm = if (Build.VERSION.SDK_INT >= 31) getSystemService(SmsManager::class.java)
        else @Suppress("DEPRECATION") SmsManager.getDefault()
        val parts = sm.divideMessage(text)
        if (parts.size > 1) sm.sendMultipartTextMessage(to, null, parts, null, null)
        else sm.sendTextMessage(to, null, text, null, null)
        true
    } catch (_: Exception) {
        false
    }
}
