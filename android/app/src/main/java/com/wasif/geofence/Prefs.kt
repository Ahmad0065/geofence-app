package com.wasif.geofence

import android.content.Context

class Prefs(c: Context) {
    private val sp = c.getSharedPreferences("geo", Context.MODE_PRIVATE)

    private fun s(k: String) = sp.getString(k, "") ?: ""
    private fun s(k: String, v: String) = sp.edit().putString(k, v).apply()

    var baseUrl: String get() = s("baseUrl"); set(v) = s("baseUrl", v)
    var token: String get() = s("token"); set(v) = s("token", v)
    var role: String get() = s("role"); set(v) = s("role", v)
    var name: String get() = s("name"); set(v) = s("name", v)
    var phone: String get() = s("phone"); set(v) = s("phone", v)
    var group: String get() = s("group"); set(v) = s("group", v)
    var fenceKey: String get() = s("fenceKey"); set(v) = s("fenceKey", v)
    var lastStatus: String get() = s("lastStatus"); set(v) = s("lastStatus", v)
    var pollError: String get() = s("pollError"); set(v) = s("pollError", v)

    var alertsOn: Boolean
        get() = sp.getBoolean("alertsOn", true)
        set(v) = sp.edit().putBoolean("alertsOn", v).apply()

    var smsGateway: Boolean
        get() = sp.getBoolean("smsGateway", false)
        set(v) = sp.edit().putBoolean("smsGateway", v).apply()

    var tracking: Boolean
        get() = sp.getBoolean("tracking", false)
        set(v) = sp.edit().putBoolean("tracking", v).apply()

    var pollOk: Boolean
        get() = sp.getBoolean("pollOk", false)
        set(v) = sp.edit().putBoolean("pollOk", v).apply()

    var lastEventId: Int
        get() = sp.getInt("lastEventId", -1)
        set(v) = sp.edit().putInt("lastEventId", v).apply()

    var lastPoll: Long
        get() = sp.getLong("lastPoll", 0L)
        set(v) = sp.edit().putLong("lastPoll", v).apply()

    fun clearSession() {
        val url = baseUrl
        sp.edit().clear().apply()
        baseUrl = url
    }
}
