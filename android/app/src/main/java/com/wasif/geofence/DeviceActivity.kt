package com.wasif.geofence

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import org.json.JSONObject

class DeviceActivity : BaseActivity() {

    private lateinit var tvState: TextView
    private lateinit var tvDetail: TextView
    private lateinit var tvToday: TextView
    private lateinit var tvQueue: TextView
    private lateinit var tvTrackHint: TextView
    private lateinit var cardStatus: MaterialCardView
    private lateinit var cardRequest: MaterialCardView
    private lateinit var tvRequest: TextView
    private lateinit var swTrack: SwitchMaterial
    private var requestId = 0
    private var bindingSwitch = false
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { updateStatus(); h.postDelayed(this, 3_000) } }
    private val todayTick = object : Runnable { override fun run() { loadToday(); h.postDelayed(this, 20_000) } }

    private val reqFg = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { askBackground() }
    private val reqBg = registerForActivityResult(ActivityResultContracts.RequestPermission()) { startTracking() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_device)
        setupToolbar("GeoFence", false)
        val p = Prefs(this)
        supportActionBar?.subtitle = "${p.name} • Group ${p.group}"

        tvState = findViewById(R.id.tvState)
        tvDetail = findViewById(R.id.tvDetail)
        tvToday = findViewById(R.id.tvToday)
        tvQueue = findViewById(R.id.tvQueue)
        tvTrackHint = findViewById(R.id.tvTrackHint)
        cardStatus = findViewById(R.id.cardStatus)
        cardRequest = findViewById(R.id.cardRequest)
        tvRequest = findViewById(R.id.tvRequest)
        swTrack = findViewById(R.id.swTrack)

        swTrack.setOnCheckedChangeListener { _, on ->
            if (bindingSwitch) return@setOnCheckedChangeListener
            if (on) {
                val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                reqFg.launch(perms.toTypedArray())
            } else {
                p.tracking = false
                stopService(Intent(this, LocationService::class.java))
                updateStatus()
            }
        }

        findViewById<MaterialButton>(R.id.btnCheckin).setOnClickListener { verify("checkin") }
        findViewById<MaterialButton>(R.id.btnCheckout).setOnClickListener { verify("checkout") }
        findViewById<MaterialButton>(R.id.btnLeave).setOnClickListener { verify("leave") }
        findViewById<MaterialButton>(R.id.btnDoRequest).setOnClickListener {
            startActivity(Intent(this, VerifyActivity::class.java).putExtra(VerifyActivity.TYPE, "request").putExtra(VerifyActivity.REQ, requestId))
        }
        findViewById<MaterialButton>(R.id.btnSos).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Send SOS?")
                .setMessage("An emergency alert with your location will be sent to the admin.")
                .setPositiveButton("Yes, send") { _, _ -> sendSos() }
                .setNegativeButton("No", null).show()
        }

        AlertHelper.ensureChannels(this)
        if (p.tracking && has(Manifest.permission.ACCESS_FINE_LOCATION))
            ContextCompat.startForegroundService(this, Intent(this, LocationService::class.java))
        if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS))
            reqFg.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean { menuInflater.inflate(R.menu.menu_device, menu); return true }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_battery -> Power.ask(this)
            R.id.action_logout -> {
                val p = Prefs(this)
                p.tracking = false
                stopService(Intent(this, LocationService::class.java))
                p.clearSession()
                startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onResume() {
        super.onResume()
        h.post(tick); h.post(todayTick)
        if (PhotoQueue.pending(this) > 0) Thread { PhotoQueue.flush(applicationContext) }.start()
    }

    override fun onPause() { super.onPause(); h.removeCallbacks(tick); h.removeCallbacks(todayTick) }

    private fun has(perm: String) = ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED

    private fun verify(type: String) {
        startActivity(Intent(this, VerifyActivity::class.java).putExtra(VerifyActivity.TYPE, type))
    }

    private fun askBackground() {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) {
            if (swTrack.isChecked) { bindingSwitch = true; swTrack.isChecked = false; bindingSwitch = false }
            Util.toast(this, "Location permission is required")
            return
        }
        if (!Prefs(this).tracking && !swTrack.isChecked) return          // only the notification permission was requested
        if (Build.VERSION.SDK_INT >= 29 && !has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            Util.toast(this, "On the next screen choose location 'Allow all the time'")
            reqBg.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else startTracking()
    }

    private fun startTracking() {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) return
        Prefs(this).tracking = true
        ContextCompat.startForegroundService(this, Intent(this, LocationService::class.java))
        if (!Power.exempt(this)) Power.ask(this)
        updateStatus()
    }

    @SuppressLint("MissingPermission")
    private fun sendSos() {
        val body = JSONObject()
        fun go() = Api.call(this, "sos", body) { r ->
            Util.toast(this, if (r?.optBoolean("ok") == true) "SOS sent to the admin" else "SOS was not sent, please try again")
        }
        if (has(Manifest.permission.ACCESS_FINE_LOCATION)) {
            LocationServices.getFusedLocationProviderClient(this).lastLocation
                .addOnSuccessListener { l ->
                    if (l != null) body.put("lat", l.latitude).put("lng", l.longitude)
                    go()
                }
                .addOnFailureListener { go() }
        } else go()
    }

    private fun updateStatus() {
        val p = Prefs(this)
        bindingSwitch = true
        swTrack.isChecked = p.tracking
        bindingSwitch = false
        tvTrackHint.text = if (p.tracking) "Running. Location must be 'Allow all the time' and battery 'Unrestricted'."
                           else "Off — the admin cannot see your location. Turn the switch on to start."
        val s = p.lastStatus
        val (title, color, bg) = when {
            !p.tracking -> Triple("Tracking is off", Color.parseColor("#5F6B7A"), Color.parseColor("#E8ECF1"))
            s.startsWith("✔") -> Triple("You are inside the boundary", Color.parseColor("#2E7D32"), Color.parseColor("#E3F4E6"))
            s.startsWith("⏳") -> Triple("Out with permission", Color.parseColor("#B26A00"), Color.parseColor("#FFF1D6"))
            s.startsWith("⚠") -> Triple("You are outside the boundary", Color.parseColor("#C62828"), Color.parseColor("#FBE4E4"))
            else -> Triple("Waiting for location...", Color.parseColor("#5F6B7A"), Color.parseColor("#E8ECF1"))
        }
        tvState.text = title
        tvState.setTextColor(color)
        cardStatus.setCardBackgroundColor(bg)
        tvDetail.text = if (s.isEmpty()) "No update sent yet" else s
        val q = PhotoQueue.pending(this)
        tvQueue.visibility = if (q > 0) View.VISIBLE else View.GONE
        tvQueue.text = "⏫ $q photo(s) will upload automatically when you are online"
    }

    private fun loadToday() {
        Api.call(this, "my_today") { r ->
            if (r == null || !r.optBoolean("ok")) return@call
            val sb = StringBuilder()
            sb.append("Zone: ").append(if (r.isNull("zone")) "not set yet" else r.getString("zone")).append('\n')
            if (!r.isNull("start")) sb.append("Alert hours: ${r.getString("start")} – ${r.getString("end")}\n")
            val min = r.optInt("minutes", 0)
            val head = when {
                !r.isNull("first_in") -> "arrived ${r.getString("first_in")}"
                min > 0 -> "already inside"
                else -> "not arrived yet"
            }
            sb.append("Today: $head")
            if (min > 0) sb.append(" | inside ${Util.hm(min)}")
            if (!r.isNull("last_out")) sb.append(" | last time outside ${r.getString("last_out")}")
            val pi = if (r.isNull("photo_in")) "-" else r.getString("photo_in")
            val po = if (r.isNull("photo_out")) "-" else r.getString("photo_out")
            sb.append("\n📷 Check-in photo: $pi  |  Check-out photo: $po")
            val leave = r.optInt("leave_left", 0)
            if (leave > 0) sb.append("\n🚪 Permission to be outside: ${leave / 60 + 1} minutes left")
            tvToday.text = sb.toString()

            val reqs = r.optJSONArray("requests")
            if (reqs != null && reqs.length() > 0) {
                val q = reqs.getJSONObject(0)
                requestId = q.optInt("id")
                val left = q.optLong("due_ts") - System.currentTimeMillis() / 1000
                tvRequest.text = if (left > 0) "📷 The admin needs a verification photo — ${left / 60 + 1} minutes left"
                                 else "📷 The verification deadline has passed — send it now"
                cardRequest.visibility = View.VISIBLE
            } else cardRequest.visibility = View.GONE
        }
    }
}
