package com.tuxunled.android.legacy

import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator

/**
 * Press scale for a settings row (v0.8.0): 0.98 while held,
 * spring back on release — the same press language as the
 * power button, just smaller. Returns false from the touch
 * listener so the click (and the ripple) still go through.
 */
fun View.attachPressScale() {
    setOnTouchListener { _, event ->
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                animate()
                    .scaleX(0.98f).scaleY(0.98f)
                    .setDuration(100).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                animate()
                    .scaleX(1f).scaleY(1f)
                    .setDuration(300)
                    .setInterpolator(OvershootInterpolator(2f))
                    .start()
            }
        }
        false
    }
}
