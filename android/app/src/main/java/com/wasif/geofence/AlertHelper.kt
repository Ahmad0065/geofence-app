package com.wasif.geofence

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object AlertHelper {
    const val CH_CRIT = "gf_critical"
    const val CH_INFO = "gf_info"
    const val CH_SERVICE = "gf_service"
    private var tts: TextToSpeech? = null
    private var player: MediaPlayer? = null

    fun ensureChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val crit = NotificationChannel(CH_CRIT, "Critical alerts (left boundary, SOS)", NotificationManager.IMPORTANCE_HIGH)
        crit.enableVibration(true)
        crit.setSound(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        )
        nm.createNotificationChannel(crit)
        nm.createNotificationChannel(NotificationChannel(CH_INFO, "General alerts (photos, attendance)", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_SERVICE, "Background service", NotificationManager.IMPORTANCE_LOW))
    }

    private fun canNotify(c: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun notify(c: Context, id: Int, title: String, text: String, phone: String? = null,
               critical: Boolean = false, target: Class<*> = AlertsActivity::class.java) {
        ensureChannels(c)
        if (!canNotify(c)) return
        val open = PendingIntent.getActivity(
            c, id, Intent(c, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = NotificationCompat.Builder(c, if (critical) CH_CRIT else CH_INFO)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (critical) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (critical) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true).setContentIntent(open)
        if (phone != null) {
            val dial = PendingIntent.getActivity(
                c, id + 500000, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            b.addAction(android.R.drawable.sym_action_call, "Call", dial)
        }
        NotificationManagerCompat.from(c).notify(id, b.build())
    }

    /** Notification asking the device to send a verification photo (tapping opens the camera) */
    @SuppressLint("MissingPermission")
    fun photoRequest(c: Context, requestId: Int, reason: String, dueMin: Int) {
        ensureChannels(c)
        if (!canNotify(c)) return
        val i = Intent(c, VerifyActivity::class.java)
            .putExtra(VerifyActivity.TYPE, "request").putExtra(VerifyActivity.REQ, requestId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(c, 7000 + requestId, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val why = when (reason) { "periodic" -> "Routine verification"; "retake" -> "Please retake the photo"; else -> "The admin requested a photo" }
        val n = NotificationCompat.Builder(c, CH_CRIT)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("📷 Send verification photo")
            .setContentText("$why — within $dueMin minutes. Tap to take a selfie.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true).setContentIntent(pi).setFullScreenIntent(pi, true).build()
        NotificationManagerCompat.from(c).notify(7000 + requestId, n)
    }

    /** Out-of-range alarm on the device. Plays res/raw/alert_msg.mp3 if present, otherwise speaks the message. */
    fun alarm(c: Context, message: String) {
        val app = c.applicationContext
        Handler(Looper.getMainLooper()).post {
            notify(app, 100, "⚠ Alert", message, null, true, DeviceActivity::class.java)
            val am = app.getSystemService(AudioManager::class.java)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            val resId = app.resources.getIdentifier("alert_msg", "raw", app.packageName)
            if (resId != 0) {
                player?.release()
                var plays = 0
                val mp = MediaPlayer.create(app, resId, attrs, AudioManager.AUDIO_SESSION_ID_GENERATE)
                if (mp != null) {
                    player = mp
                    mp.setOnCompletionListener {
                        if (++plays < 3) it.start() else { it.release(); player = null }
                    }
                    mp.start()
                }
            } else {
                tts?.shutdown()
                tts = TextToSpeech(app) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        tts?.setAudioAttributes(attrs)
                        repeat(3) { i -> tts?.speak(message, TextToSpeech.QUEUE_ADD, null, "msg$i") }
                    }
                }
            }
        }
    }
}
