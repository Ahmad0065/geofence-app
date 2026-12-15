package com.wasif.geofence

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import org.json.JSONObject

class SettingsActivity : BaseActivity() {

    private lateinit var swAlerts: SwitchMaterial
    private lateinit var swSms: SwitchMaterial
    private lateinit var tvAlertStatus: TextView
    private lateinit var tvSmsStatus: TextView
    private lateinit var tvBattery: TextView
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { refreshStatus(); h.postDelayed(this, 2_000) } }

    private val reqSms = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) { Prefs(this).smsGateway = false; swSms.isChecked = false; Util.toast(this, "SMS permission was not granted") }
        refreshStatus()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_settings)
        setupToolbar("Settings")
        val p = Prefs(this)
        findViewById<TextView>(R.id.tvAccount).text = "${p.name}\n📞 ${p.phone}\nGroup Code: ${p.group}"
        findViewById<TextView>(R.id.tvServer).text = "Server: ${p.baseUrl}\nVersion 2.0"
        swAlerts = findViewById(R.id.swAlerts)
        swSms = findViewById(R.id.swSms)
        tvAlertStatus = findViewById(R.id.tvAlertStatus)
        tvSmsStatus = findViewById(R.id.tvSmsStatus)
        tvBattery = findViewById(R.id.tvBattery)
        swAlerts.isChecked = p.alertsOn
        swSms.isChecked = p.smsGateway

        swAlerts.setOnCheckedChangeListener { _, on ->
            p.alertsOn = on
            if (on) ContextCompat.startForegroundService(this, Intent(this, AlertService::class.java))
            else stopService(Intent(this, AlertService::class.java))
            refreshStatus()
        }
        swSms.setOnCheckedChangeListener { _, on ->
            p.smsGateway = on
            if (on && ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED)
                reqSms.launch(Manifest.permission.SEND_SMS)
            refreshStatus()
        }

        findViewById<MaterialButton>(R.id.btnShareCode).setOnClickListener {
            startActivity(Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                    Intent.EXTRA_TEXT, "Register in the GeoFence app. Group Code: ${p.group}"), "Share"))
        }
        findViewById<MaterialButton>(R.id.btnReport).setOnClickListener { startActivity(Intent(this, ReportActivity::class.java)) }
        findViewById<MaterialButton>(R.id.btnAdmins).setOnClickListener { showAdmins() }
        findViewById<MaterialButton>(R.id.btnBattery).setOnClickListener { Power.ask(this) }
        findViewById<MaterialButton>(R.id.btnTestNotif).setOnClickListener {
            AlertHelper.notify(this, 9999, "Test alert", "If you can see this notification, alerts are working ✔", null, true)
        }
        findViewById<MaterialButton>(R.id.btnTestSms).setOnClickListener {
            val phone = findViewById<TextInputEditText>(R.id.etTestPhone).text.toString().trim()
            if (phone.length < 7) { Util.toast(this, "Enter a phone number for the test"); return@setOnClickListener }
            Api.call(this, "test_sms", JSONObject().put("phone", phone)) { r ->
                Util.toast(this, if (r?.optBoolean("ok") == true)
                    "Queued. The SMS should arrive within 10-20 seconds (SMS gateway must be on and the SIM needs balance)."
                else (r?.optString("error") ?: "Could not reach the server"))
            }
        }
        findViewById<MaterialButton>(R.id.btnLogout).setOnClickListener {
            stopService(Intent(this, AlertService::class.java))
            p.clearSession()
            startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
    }

    override fun onResume() { super.onResume(); h.post(tick) }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }

    private fun refreshStatus() {
        val p = Prefs(this)
        tvAlertStatus.text = when {
            !p.alertsOn -> "✘ Off — you will not receive alerts"
            p.pollOk -> "✔ Connected to the server • last check ${Util.ago((System.currentTimeMillis() - p.lastPoll) / 1000)}"
            p.pollError.isNotEmpty() -> "✘ ${p.pollError}"
            else -> "Connecting..."
        }
        val smsPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        tvSmsStatus.text = when {
            !p.smsGateway -> "Off — no SMS will be sent. Turn on to SMS devices when they leave the boundary."
            !smsPerm -> "✘ SMS permission not granted"
            !p.alertsOn -> "✘ Turn on 'Alerts service' first"
            else -> "✔ Active — SMS messages to devices are sent from this phone (SIM)"
        }
        tvBattery.text = if (Power.exempt(this)) "✔ Battery optimization is off (good)" else "⚠ Battery optimization is on — alerts may be delayed"
    }

    private fun showAdmins() {
        Api.call(this, "admins") { r ->
            if (r == null || !r.optBoolean("ok")) { Util.toast(this, "Could not load"); return@call }
            val a = r.getJSONArray("admins")
            val canManage = r.optBoolean("can_manage")
            val names = ArrayList<String>()
            for (i in 0 until a.length()) {
                val x = a.getJSONObject(i)
                names.add("${x.getString("name")} (${if (x.optInt("is_owner") == 1) "main admin" else "co-admin"}) — ${x.getString("phone")}")
            }
            MaterialAlertDialogBuilder(this).setTitle("Admins • Group ${r.optString("group_code")}")
                .setItems(names.toTypedArray()) { _, w ->
                    val x = a.getJSONObject(w)
                    if (canManage && x.optInt("is_owner") != 1) {
                        MaterialAlertDialogBuilder(this).setTitle("Remove ${x.getString("name")}?")
                            .setPositiveButton("Remove") { _, _ ->
                                Api.call(this, "remove_admin", JSONObject().put("id", x.getInt("id"))) { rr ->
                                    Util.toast(this, if (rr?.optBoolean("ok") == true) "Removed" else (rr?.optString("error") ?: "Error"))
                                }
                            }.setNegativeButton("Cancel", null).show()
                    }
                }
                .setPositiveButton("OK", null).show()
        }
    }
}
