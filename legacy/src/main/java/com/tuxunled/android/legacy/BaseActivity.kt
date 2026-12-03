package com.tuxunled.android.legacy

import android.content.Context
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar

/**
 * Base activity (v0.8.0): every screen wraps its base context
 * with the stored app language, so resources load in the right
 * language from the first frame.
 */
abstract class BaseActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    /** Toolbar with a back arrow (v0.8.0): the title plus the
     * up-arrow baked in ic_arrow_back, so it stays visible on
     * the dark bar whatever the system theme is (the default
     * AppCompat arrow follows the system theme and can go dark
     * on dark). Handles the up press too. */
    protected fun setupToolbar(titleRes: Int) {
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            setHomeAsUpIndicator(R.drawable.ic_arrow_back)
            title = getString(titleRes)
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
