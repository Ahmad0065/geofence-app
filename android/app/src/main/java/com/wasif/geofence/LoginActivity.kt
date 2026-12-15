package com.wasif.geofence

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONObject

class LoginActivity : AppCompatActivity() {

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val p = Prefs(this)
        if (p.token.isNotEmpty()) { goNext(p.role); return }
        setContentView(R.layout.activity_login)

        val etServer = findViewById<EditText>(R.id.etServer)
        val etName = findViewById<EditText>(R.id.etName)
        val etPhone = findViewById<EditText>(R.id.etPhone)
        val etPass = findViewById<EditText>(R.id.etPassword)
        val etGroup = findViewById<EditText>(R.id.etGroup)
        val tilGroup = findViewById<TextInputLayout>(R.id.tilGroup)
        val group = findViewById<MaterialButtonToggleGroup>(R.id.roleGroup)
        etServer.setText(p.baseUrl)
        group.check(R.id.btnRoleDevice)

        fun isAdmin() = group.checkedButtonId == R.id.btnRoleAdmin
        group.addOnButtonCheckedListener { _, _, _ ->
            tilGroup.hint = if (isAdmin()) "Group Code (empty = new admin, code = co-admin)" else "Admin's Group Code (required)"
        }

        fun fixUrl(): String {
            var u = etServer.text.toString().trim()
            if (u.isNotEmpty() && !u.startsWith("http")) u = "https://$u"
            if (u.isNotEmpty() && !u.endsWith(".php")) u = u.trimEnd('/') + "/api.php"
            etServer.setText(u)
            return u
        }

        fun submit(action: String) {
            val url = fixUrl()
            if (url.isEmpty()) { Util.toast(this, "Enter the server URL"); return }
            p.baseUrl = url
            val body = JSONObject()
                .put("phone", etPhone.text.toString()).put("password", etPass.text.toString())
                .put("name", etName.text.toString()).put("role", if (isAdmin()) "admin" else "device")
                .put("group_code", etGroup.text.toString())
            Api.call(this, action, body) { r ->
                if (r == null) { Util.toast(this, "Could not reach the server. Check the URL and your internet connection."); return@call }
                if (!r.optBoolean("ok")) { Util.toast(this, r.optString("error", "Error")); return@call }
                p.token = r.getString("token"); p.role = r.getString("role")
                p.name = r.optString("name"); p.phone = r.optString("phone")
                p.group = r.optString("group_code")
                p.lastEventId = -1
                goNext(p.role)
            }
        }
        findViewById<MaterialButton>(R.id.btnLogin).setOnClickListener { submit("login") }
        findViewById<MaterialButton>(R.id.btnRegister).setOnClickListener { submit("register") }
        findViewById<MaterialButton>(R.id.btnPing).setOnClickListener {
            val url = fixUrl()
            if (url.isEmpty()) { Util.toast(this, "Enter the server URL"); return@setOnClickListener }
            p.baseUrl = url
            Api.call(this, "ping") { r ->
                Util.toast(this, if (r?.optBoolean("ok") == true) "✔ Server is working (v${r.optString("version")})"
                                 else "✘ Could not reach the server. Check the URL.")
            }
        }
    }

    private fun goNext(role: String) {
        startActivity(Intent(this, if (role == "admin") AdminActivity::class.java else DeviceActivity::class.java))
        finish()
    }
}
