package com.tuxunled.android

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/** v1.0.1: the screen-mode background colour must equal the
 * new state the moment the state changes — no animation in
 * between. These tests pin the derivation (the colour is a
 * pure function of the state it is given, never the previous
 * one); the composition side — no code use of
 * animateColorAsState on this path any more — is pinned by
 * code review. */
class ScreenColorTest {
    private val dark = Color(0xFF121212)

    @Test
    fun screenLightOnIsWhite() {
        assertEquals(Color.White, screenBackgroundColor(true, dark))
    }

    @Test
    fun screenLightOffIsDarkBackground() {
        assertEquals(dark, screenBackgroundColor(false, dark))
    }

    @Test
    fun colorFollowsCurrentStateNotPreviousValue() {
        // On, then off, then on again: each call answers the
        // state it is given, never the one before it.
        assertEquals(Color.White, screenBackgroundColor(true, dark))
        assertEquals(dark, screenBackgroundColor(false, dark))
        assertEquals(Color.White, screenBackgroundColor(true, dark))
    }
}
