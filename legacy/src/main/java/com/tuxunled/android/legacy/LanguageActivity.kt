package com.tuxunled.android.legacy

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import com.tuxunled.shared.LANGUAGE_SYSTEM
import com.tuxunled.shared.SUPPORTED_LANGUAGE_CODES
import com.tuxunled.shared.languageNativeName
import com.tuxunled.shared.resolveLanguageCode

/**
 * Language page (v0.8.0): "follow system" plus the twelve
 * languages, each in its own script. Picking one saves it and
 * recreates this activity, so the whole page switches at once
 * — no app restart, and the page stays right here. MainActivity
 * recreates itself on return (its onResume locale check).
 * First launch defaults to "follow system".
 */
class LanguageActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_language)
        setupToolbar(R.string.language_title)
        val rows = findViewById<LinearLayout>(R.id.language_rows)
        val stored = LocaleHelper.storedCode(this)
        val system = LocaleHelper.systemLocale()
        val systemCode = resolveLanguageCode(
            LANGUAGE_SYSTEM, system.language, system.country
        )
        for (code in SUPPORTED_LANGUAGE_CODES) {
            val row = LayoutInflater.from(this)
                .inflate(R.layout.row_language, rows, false)
            val radio = row.findViewById<RadioButton>(R.id.row_radio)
            val title = row.findViewById<TextView>(R.id.row_title)
            val subtitle = row.findViewById<TextView>(R.id.row_subtitle)
            title.text = if (code == LANGUAGE_SYSTEM) {
                getString(R.string.language_follow_system)
            } else {
                languageNativeName(code)
            }
            if (code == LANGUAGE_SYSTEM) {
                subtitle.text = languageNativeName(systemCode)
                subtitle.visibility = View.VISIBLE
            }
            radio.isChecked = stored == code
            row.setOnClickListener {
                if (LocaleHelper.storedCode(this) == code) return@setOnClickListener
                LocaleHelper.saveCode(this, code)
                // Recreate: the new activity wraps its base
                // context in the new language, so every string
                // switches at once.
                recreate()
            }
            rows.addView(row)
        }
    }
}
