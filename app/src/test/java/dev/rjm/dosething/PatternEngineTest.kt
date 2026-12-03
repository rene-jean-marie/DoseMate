package dev.rjm.dosething

import dev.rjm.dosething.clock.Dose
import dev.rjm.dosething.clock.PatternEngine
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternEngineTest {

    private val now = 1_700_000_000_000L
    private fun min(m: Long) = m * 60_000L
    private fun dose(amount: Double, minutesAgo: Long, id: Long = minutesAgo) =
        Dose(id = id, amount = amount, route = Route.ORAL_DILUTED, at = now - min(minutesAgo))

    @Test
    fun `no usual dose before five samples`() {
        val doses = (1..4).map { dose(1.2, it * 100L) }
        assertNull(PatternEngine.derive(Substance.GBL, 1.2, doses, now).usualDose)
    }

    @Test
    fun `usual dose is the median of recent amounts`() {
        val amounts = listOf(1.0, 1.6, 1.2, 1.4, 1.2, 1.2)
        val doses = amounts.mapIndexed { i, amount -> dose(amount, (i + 1) * 100L) }
        assertEquals(1.2, PatternEngine.derive(Substance.GBL, 1.2, doses, now).usualDose!!, 0.001)
    }

    @Test
    fun `a single big dose is not over usual`() {
        val doses = (1..6).map { dose(1.2, it * 100L) }
        assertFalse(PatternEngine.derive(Substance.GBL, 1.2, doses, now).overUsual)
    }

    @Test
    fun `a dose well above usual is flagged`() {
        val doses = listOf(dose(2.5, 10L)) + (1..6).map { dose(1.2, it * 100L) }
        assertTrue(PatternEngine.derive(Substance.GBL, 1.2, doses, now).overUsual)
    }

    @Test
    fun `over usual falls back to the profile default before any history`() {
        val patterns = PatternEngine.derive(Substance.GBL, 1.2, listOf(dose(2.0, 5L)), now)
        assertTrue(patterns.overUsual)
        assertNull(patterns.usualDose)
    }

    @Test
    fun `usual gap is the median of session gaps`() {
        val doses = (0..4).map { dose(1.2, 90L * it + 10L) }
        val gap = PatternEngine.derive(Substance.GBL, 1.2, doses, now).usualGapMin
        assertEquals(90L, gap)
    }

    @Test
    fun `doses minutes apart do not become the usual gap`() {
        val base = (0..4).map { dose(1.0, 20L + it * 2L, id = 100L + it) }
        assertNull(PatternEngine.derive(Substance.GBL, 1.2, base, now).usualGapMin)
    }

    @Test
    fun `gaps longer than a session are ignored`() {
        val doses = listOf(dose(1.2, 10L), dose(1.2, 10L + 12 * 60), dose(1.2, 10L + 24 * 60))
        assertNull(PatternEngine.derive(Substance.GBL, 1.2, doses, now).usualGapMin)
    }

    @Test
    fun `tightening from eighty minutes to sixty five reads as negative drift`() {
        val week = 7L * 24L * 60L
        val lastWeek = (0..3).map { dose(1.2, week + it * 80L) }
        val thisWeek = (0..3).map { dose(1.2, it * 65L) }
        val drift = PatternEngine.derive(Substance.GBL, 1.2, thisWeek + lastWeek, now).gapDriftMin
        assertEquals(-15L, drift)
    }
}
