package com.tuxunled.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins the SOS ...---... cycle (shared, v0.5.0). */
class SosTimingTest {

    @Test
    fun cycleHasEighteenSteps() {
        assertEquals(18, sosCycle().size)
    }

    @Test
    fun cycleStartsLitAndEndsDark() {
        val cycle = sosCycle()
        assertTrue(cycle.first().on)
        assertEquals(200L, cycle.first().durationMs)
        assertTrue(!cycle.last().on)
        assertEquals(1000L, cycle.last().durationMs)
    }

    @Test
    fun shortFlashesAre200AndLongFlashesAre600() {
        val onSteps = sosCycle().filter { it.on }
        assertEquals(9, onSteps.size)
        // Three short (S), three long (O), three short (S).
        val durations = onSteps.map { it.durationMs }
        assertEquals(
            listOf(200L, 200L, 200L, 600L, 600L, 600L, 200L, 200L, 200L),
            durations
        )
    }

    @Test
    fun letterGapsAre600AndInnerGapsAre200() {
        val cycle = sosCycle()
        // After the third short (index 4) and the third long
        // (index 10) come the 600ms gaps between letters.
        assertEquals(600L, cycle[5].durationMs)
        assertEquals(600L, cycle[11].durationMs)
        assertTrue(!cycle[5].on && !cycle[11].on)
        // Every other gap is 200ms.
        for (i in cycle.indices) {
            if (!cycle[i].on && i != 5 && i != 11 && i != 17) {
                assertEquals(200L, cycle[i].durationMs)
            }
        }
    }

    @Test
    fun totalLitTimeIsThreeSeconds() {
        val lit = sosCycle().filter { it.on }.sumOf { it.durationMs }
        assertEquals(3000L, lit)
    }

    @Test
    fun cycleLasts6200Milliseconds() {
        assertEquals(6200L, sosCycle().sumOf { it.durationMs })
    }

    @Test
    fun allDurationsArePositive() {
        assertTrue(sosCycle().all { it.durationMs > 0 })
    }
}
