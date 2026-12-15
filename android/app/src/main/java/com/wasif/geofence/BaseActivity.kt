package com.wasif.geofence

import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar

open class BaseActivity : AppCompatActivity() {
    protected fun setupToolbar(title: String, back: Boolean = true) {
        val tb = findViewById<MaterialToolbar>(R.id.toolbar)
        setSupportActionBar(tb)
        supportActionBar?.title = title
        if (back) supportActionBar?.setDisplayHomeAsUpEnabled(true)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
