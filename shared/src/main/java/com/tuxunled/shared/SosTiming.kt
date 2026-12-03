package com.tuxunled.shared

/**
 * One step of the SOS signal: the flash is [on] for
 * [durationMs] milliseconds, then the next step follows.
 */
data class SosStep(val on: Boolean, val durationMs: Long)

/**
 * The international SOS signal ...---... (three short, three
 * long, three short), as one looped cycle of steps.
 *
 * Timing is fixed: short flash 200ms, long flash 600ms,
 * gap inside a letter 200ms, gap between letters 600ms,
 * 1000ms dark at the end of a cycle before it loops.
 *
 * Pure function, pinned by unit tests in SosTimingTest.
 * Shared by the modern and legacy modules (v0.5.0): one copy,
 * one test, instead of the same numbers pasted in both.
 */
fun sosCycle(): List<SosStep> = listOf(
    // S: ... (three short)
    SosStep(true, 200), SosStep(false, 200),
    SosStep(true, 200), SosStep(false, 200),
    SosStep(true, 200), SosStep(false, 600),
    // O: --- (three long)
    SosStep(true, 600), SosStep(false, 200),
    SosStep(true, 600), SosStep(false, 200),
    SosStep(true, 600), SosStep(false, 600),
    // S: ... (three short)
    SosStep(true, 200), SosStep(false, 200),
    SosStep(true, 200), SosStep(false, 200),
    SosStep(true, 200), SosStep(false, 1000),
)
