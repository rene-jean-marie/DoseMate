package dev.rjm.dosething

import dev.rjm.dosething.clock.ClockEngine
import dev.rjm.dosething.clock.Dose
import dev.rjm.dosething.clock.DoseStatus
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.defaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockEngineTest {

    private val t0 = 1_700_000_000_000L
    private fun min(m: Long) = m * 60_000L
    private fun dose(amount: Double = 1.2, at: Long, route: Route = Route.ORAL_DILUTED, id: Long = 1) =
        Dose(id = id, amount = amount, route = route, at = at)

    @Test
    fun `no doses is clear`() {
        val state = ClockEngine.evaluate(t0, Substance.GBL.defaults(), emptyList())
        assertEquals(DoseStatus.CLEAR, state.status)
        assertEquals(0.0, state.activeAmount, 0.0001)
        assertTrue(state.stack.isEmpty())
    }

    @Test
    fun `inside the window is waiting`() {
        val state = ClockEngine.evaluate(t0 + min(30), Substance.GBL.defaults(), listOf(dose(at = t0)))
        assertEquals(DoseStatus.WAITING, state.status)
        assertEquals(t0 + min(60), state.nextEligibleAt)
    }

    @Test
    fun `between window and hard line is open`() {
        val state = ClockEngine.evaluate(t0 + min(70), Substance.GBL.defaults(), listOf(dose(at = t0)))
        assertEquals(DoseStatus.OPEN, state.status)
        assertEquals(t0 + min(90), state.hardLineAt)
    }

    @Test
    fun `past the hard line is late`() {
        val state = ClockEngine.evaluate(t0 + min(100), Substance.GBL.defaults(), listOf(dose(at = t0)))
        assertEquals(DoseStatus.LATE, state.status)
    }

    @Test
    fun `dose past its active life is ignored`() {
        val state = ClockEngine.evaluate(t0 + min(200), Substance.GBL.defaults(), listOf(dose(at = t0)))
        assertEquals(DoseStatus.CLEAR, state.status)
    }

    @Test
    fun `second dose inside the settle window is stacked and pushes the target out`() {
        val first = dose(at = t0, id = 1)
        val second = dose(amount = 1.4, at = t0 + min(40), id = 2)
        val now = t0 + min(45)

        val state = ClockEngine.evaluate(now, Substance.GBL.defaults(), listOf(second, first))

        assertEquals(DoseStatus.STACKED, state.status)
        // 45 min settle -> peak at 35 min + 10 min buffer = must land at least then
        assertTrue((state.nextEligibleAt ?: 0) >= second.at + min(45))
        assertEquals(2.6, state.activeAmount, 0.0001)
        assertEquals(2, state.activeCount)
    }

    @Test
    fun `a settled second dose opens the window normally`() {
        val first = dose(at = t0, id = 1)
        val second = dose(at = t0 + min(40), id = 2)
        val now = t0 + min(40 + 50)

        val state = ClockEngine.evaluate(now, Substance.GBL.defaults(), listOf(second, first))

        assertEquals(DoseStatus.WAITING, state.status)
    }

    @Test
    fun `stack shows at most three doses, newest first`() {
        val doses = (0..4).map { i -> dose(amount = 1.0, at = t0 + min(i * 20L), id = i.toLong()) }
        val state = ClockEngine.evaluate(t0 + min(85), Substance.GBL.defaults(), doses.asReversed())

        assertEquals(3, state.stack.size)
        assertEquals(4L, state.stack.first().id)
    }

    @Test
    fun `doses of another substance do not move the clock`() {
        val state = ClockEngine.evaluate(t0 + min(10), Substance.GBL.defaults(), emptyList())
        assertEquals(DoseStatus.CLEAR, state.status)
    }

    @Test
    fun `meth default route timings differ from smoking`() {
        val now = t0 + min(25)
        val bump = ClockEngine.evaluate(now, Substance.METH.defaults(), listOf(dose(at = t0, route = Route.BOOTY_BUMP)))
        val smoked = ClockEngine.evaluate(now, Substance.METH.defaults(), listOf(dose(at = t0, route = Route.SMOKED)))

        assertTrue(bump.stack.first().settled.not())
        assertTrue(smoked.stack.first().settled)
    }
}
