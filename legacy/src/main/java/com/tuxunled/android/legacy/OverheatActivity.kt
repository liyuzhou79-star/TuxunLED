package com.tuxunled.android.legacy

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.RadioButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import com.tuxunled.shared.OVERHEAT_DEFAULT_THRESHOLD_C
import com.tuxunled.shared.OVERHEAT_MAX_THRESHOLD_C
import com.tuxunled.shared.OVERHEAT_MIN_THRESHOLD_C

/**
 * Overheat stop page (v0.8.0): a battery-temperature threshold
 * slider (40-50°C, default 45°C) and what happens when it is
 * reached — remind, or turn the light off (the default). The
 * "severe" system thermal status always triggers too; that rule
 * is fixed and the page says so in plain words. The legacy
 * track has no thermal-status API (it starts at API 29), so it
 * watches the battery temperature only.
 */
class OverheatActivity : BaseActivity() {
    private lateinit var haptics: Haptics

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_overheat)
        setupToolbar(R.string.overheat_title)
        haptics = Haptics(this)
        val prefs = getSharedPreferences("tuxunled_prefs", MODE_PRIVATE)
        // Master switch (v0.9.0): off means no overheat
        // monitoring at all — the options below go grey and
        // cannot be tapped until it is back on.
        val optionsContainer = findViewById<View>(R.id.options_container)
        fun applyMasterState(enabled: Boolean) {
            optionsContainer.alpha = if (enabled) 1f else 0.5f
            fun setEnabledRecursive(view: View, on: Boolean) {
                view.isEnabled = on
                if (view is ViewGroup) {
                    for (i in 0 until view.childCount) {
                        setEnabledRecursive(view.getChildAt(i), on)
                    }
                }
            }
            setEnabledRecursive(optionsContainer, enabled)
        }
        val masterSwitch = findViewById<SwitchCompat>(R.id.master_switch)
        val masterOn = prefs.getBoolean("overheat_enabled", true)
        masterSwitch.isChecked = masterOn
        applyMasterState(masterOn)
        masterSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("overheat_enabled", checked).apply()
            applyMasterState(checked)
            haptics.light()
        }
        val valueText = findViewById<TextView>(R.id.threshold_value_text)
        val seekBar = findViewById<SeekBar>(R.id.threshold_seekbar)
        // The SeekBar runs 0-10 and maps to 40-50°C (SeekBar
        // has no min on API 21-25, so the offset is done here).
        var threshold = prefs.getInt(
            "overheat_threshold_c", OVERHEAT_DEFAULT_THRESHOLD_C
        ).coerceIn(OVERHEAT_MIN_THRESHOLD_C, OVERHEAT_MAX_THRESHOLD_C)
        seekBar.progress = threshold - OVERHEAT_MIN_THRESHOLD_C
        fun showValue() {
            valueText.text = getString(
                R.string.overheat_threshold_value, threshold
            )
        }
        showValue()
        seekBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar, progress: Int, fromUser: Boolean
                ) {
                    if (!fromUser) return
                    threshold = OVERHEAT_MIN_THRESHOLD_C + progress
                    showValue()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    // Thumb held: grow slightly, 150ms.
                    seekBar.animate()
                        .scaleX(1.05f).scaleY(1.1f)
                        .setDuration(150).start()
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    seekBar.animate()
                        .scaleX(1f).scaleY(1f)
                        .setDuration(200).start()
                    prefs.edit()
                        .putInt("overheat_threshold_c", threshold).apply()
                    haptics.light()
                }
            }
        )
        val remindRadio = findViewById<RadioButton>(R.id.action_remind_radio)
        val closeRadio = findViewById<RadioButton>(R.id.action_close_radio)
        fun showAction() {
            val close =
                prefs.getString("overheat_action", "close") != "remind"
            remindRadio.isChecked = !close
            closeRadio.isChecked = close
        }
        showAction()
        fun pick(action: String) {
            prefs.edit().putString("overheat_action", action).apply()
            haptics.light()
            showAction()
        }
        findViewById<View>(R.id.action_remind_row).setOnClickListener {
            pick("remind")
        }
        findViewById<View>(R.id.action_close_row).setOnClickListener {
            pick("close")
        }
    }
}
