package com.d4vram.pillmate2.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntervalTimerTest {

    private fun dose(id: String, at: Long, q: Double = 1.0) = DoseRef(id, at, q)

    @Test
    fun latestDoseAt_usesMaxTimestamp() {
        val doses = listOf(dose("a", 100), dose("b", 300), dose("c", 200))
        assertEquals("b", IntervalTimer.latestDoseAt(doses, startedAt = null)?.entryId)
    }

    @Test
    fun latestDoseAt_ignoresDosesBeforeStart() {
        val doses = listOf(dose("a", 100), dose("b", 200))
        assertNull(IntervalTimer.latestDoseAt(doses, startedAt = 250))
    }

    @Test
    fun dueAt_addsInterval() {
        assertEquals(240 * 60_000L, IntervalTimer.dueAt(0, 240))
    }

    @Test
    fun gapsSincePrevious_exactMinutes() {
        val gaps = IntervalTimer.gapsSincePrevious(
            listOf(dose("first", 0), dose("second", 15_780_000)), maxGapMillis = 24 * 3_600_000L
        )
        assertEquals(15_780_000L, gaps["second"])
        assertTrue("first" !in gaps)
    }

    @Test
    fun gapsSincePrevious_skipsGapsOver24h() {
        val hour = 3_600_000L
        val gaps = IntervalTimer.gapsSincePrevious(
            listOf(dose("a", 0), dose("b", 25 * hour), dose("c", 26 * hour), dose("d", 50 * hour)),
            maxGapMillis = IntervalTimer.MAX_SHOWN_GAP_MS
        )
        assertEquals(mapOf("c" to hour, "d" to 24 * hour), gaps)
    }

    @Test
    fun defaultQuantity_lastAmountWhenInterval() {
        val doses = listOf(dose("a", 100, 1.5), dose("b", 200, 1.2))
        assertEquals(1.2, IntervalTimer.defaultQuantity(intervalEnabled = true, doses), 0.0)
        assertEquals(1.0, IntervalTimer.defaultQuantity(intervalEnabled = false, doses), 0.0)
        assertEquals(1.0, IntervalTimer.defaultQuantity(intervalEnabled = true, emptyList()), 0.0)
    }

    @Test
    fun formatDuration_wholeMinutes() {
        assertEquals("4 h 23 min", IntervalTimer.formatDuration(15_780_000))
        assertEquals("23 min", IntervalTimer.formatDuration(1_380_000))
        assertEquals("0 min", IntervalTimer.formatDuration(59_000))
        assertEquals("1 h 0 min", IntervalTimer.formatDuration(3_600_000))
    }
}
