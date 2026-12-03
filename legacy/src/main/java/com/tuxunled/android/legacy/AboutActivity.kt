package com.tuxunled.android.legacy

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

/** The public repo, shown on the About page (tap to copy). */
private const val REPO_URL = "https://github.com/liyuzhou79-star/TuxunLED"

/**
 * About page (v0.8.0): the real app icon (the bitmap
 * foreground), the version, the developer LZQ, the repo address
 * (tap to copy), the GPLv3 licence, and one plain line saying
 * what the app is.
 */
class AboutActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_about)
        setupToolbar(R.string.about_title)
        // Entrance: the icon springs in from 0.8, the View form
        // of the modern module's spring (400 / 0.25).
        val icon = findViewById<ImageView>(R.id.about_icon)
        icon.scaleX = 0.8f
        icon.scaleY = 0.8f
        icon.animate()
            .scaleX(1f).scaleY(1f)
            .setDuration(300)
            .setInterpolator(OvershootInterpolator(1.5f))
            .start()
        findViewById<TextView>(R.id.about_version_text).text =
            getString(R.string.settings_version, BuildConfig.VERSION_NAME)
        val rows = findViewById<LinearLayout>(R.id.about_rows)
        addInfo(rows, R.drawable.ic_person, R.string.about_developer, "LZQ", null)
        addDivider(rows)
        addInfo(rows, R.drawable.ic_link, R.string.about_repo, REPO_URL) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE)
                as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("repo", REPO_URL))
            Toast.makeText(this, R.string.about_copied, Toast.LENGTH_SHORT)
                .show()
        }
        addDivider(rows)
        addInfo(
            rows, R.drawable.ic_description, R.string.about_license,
            "GPLv3", null
        )
        addDivider(rows)
        addInfo(
            rows, R.drawable.ic_info, R.string.about_intro,
            getString(R.string.about_intro_text), null
        )
    }

    private fun addInfo(
        parent: LinearLayout,
        iconRes: Int,
        titleRes: Int,
        value: String,
        onClick: (() -> Unit)?
    ) {
        val row = layoutInflater.inflate(R.layout.row_info, parent, false)
        row.findViewById<ImageView>(R.id.row_icon).setImageResource(iconRes)
        row.findViewById<TextView>(R.id.row_title).setText(titleRes)
        row.findViewById<TextView>(R.id.row_value).text = value
        if (onClick != null) {
            row.findViewById<View>(R.id.row_chevron).visibility =
                View.VISIBLE
            row.isClickable = true
            row.attachPressScale()
            row.setOnClickListener { onClick() }
        }
        parent.addView(row)
    }

    private fun addDivider(parent: LinearLayout) {
        val divider = View(this)
        divider.setBackgroundColor(
            ContextCompat.getColor(this, R.color.text_secondary)
        )
        divider.alpha = 0.2f
        val density = resources.displayMetrics.density
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            density.toInt()
        )
        params.marginStart = (16 * density).toInt()
        params.marginEnd = (16 * density).toInt()
        divider.layoutParams = params
        parent.addView(divider)
    }
}
