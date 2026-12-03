package com.tuxunled.android.legacy

import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Settings page (v0.8.0): just three capsule rows — overheat
 * stop, language, about — and the version pinned to the very
 * bottom, in the secondary colour so it sits quietly with the
 * background instead of shouting.
 */
class SettingsActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        setupToolbar(R.string.settings_title)
        val rows = findViewById<LinearLayout>(R.id.settings_rows)
        addCapsule(rows, R.drawable.ic_thermostat, R.string.settings_overheat) {
            startActivity(Intent(this, OverheatActivity::class.java))
        }
        addCapsule(rows, R.drawable.ic_language, R.string.settings_language) {
            startActivity(Intent(this, LanguageActivity::class.java))
        }
        addCapsule(rows, R.drawable.ic_info, R.string.settings_about) {
            startActivity(Intent(this, AboutActivity::class.java))
        }
        findViewById<TextView>(R.id.version_text).text =
            getString(R.string.settings_version, BuildConfig.VERSION_NAME)
    }

    private fun addCapsule(
        parent: LinearLayout,
        iconRes: Int,
        titleRes: Int,
        onClick: () -> Unit
    ) {
        val row = layoutInflater.inflate(R.layout.row_capsule, parent, false)
        row.findViewById<ImageView>(R.id.row_icon).setImageResource(iconRes)
        row.findViewById<TextView>(R.id.row_title).setText(titleRes)
        row.attachPressScale()
        row.setOnClickListener { onClick() }
        parent.addView(row)
        // 8dp gap between capsules, like the 8dp spacing system.
        val params = row.layoutParams as LinearLayout.LayoutParams
        params.bottomMargin = (8 * resources.displayMetrics.density).toInt()
        row.layoutParams = params
    }
}
