package dev.rjm.dosething

import dev.rjm.dosething.data.DoseEvent
import dev.rjm.dosething.history.Session
import dev.rjm.dosething.history.StatsEngine
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.defaults
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStatsTest {

    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 3, day, hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun dose(at: Long, amount: Double = 1.2, source: String = "CHOSEN", id: Long = at) =
        DoseEvent(id = id, substance = Substance.GBL.name, route = "ORAL_DILUTED", amount = amount, at = at, source = source)

    @Test
    fun `a gap over eight hours starts a new session`() {
        val sessions = Session.group(Substance.GBL, listOf(dose(at(3, 20)), dose(at(3, 22)), dose(at(4, 19))))
        assertEquals(2, sessions.size)
        assertEquals(2, sessions.first().count)
    }

    @Test
    fun `a session running past midnight stays one session`() {
        val sessions = Session.group(Substance.GBL, listOf(dose(at(3, 23, 30)), dose(at(4, 2, 30))))
        assertEquals(1, sessions.size)
        assertTrue(StatsEngine.nightShiftCrossed(sessions.first()))
    }

    @Test
    fun `peak depth counts doses in the body at once`() {
        val session = Session.group(
            Substance.GBL,
            listOf(dose(at(3, 20, 0)), dose(at(3, 20, 30)), dose(at(3, 23, 30))),
        ).single()
        assertEquals(2, session.peakDepth)
    }

    @Test
    fun `compliance splits early band and late against the window`() {
        val profile = Substance.GBL.defaults()
        val session = Session.group(
            Substance.GBL,
            listOf(dose(at(3, 20, 0)), dose(at(3, 20, 40)), dose(at(3, 22, 10)), dose(at(4, 0, 10))),
        ).single()
        val compliance = StatsEngine.compliance(listOf(session), profile)
        assertEquals(1, compliance.early)
        assertEquals(1, compliance.inBand)
        assertEquals(1, compliance.late)
    }

    @Test
    fun `depth histogram buckets six or more together`() {
        val sessions = listOf(1, 1, 3, 6, 7).map { count ->
            Session(key = 0, substance = Substance.GBL, doses = (0 until count).map { dose(at(3, 20, it * 6)) })
        }
        val buckets = StatsEngine.depthHistogram(sessions)
        assertEquals(2, buckets.first { it.label == "1" }.count)
        assertEquals(1, buckets.first { it.label == "3" }.count)
        assertEquals(2, buckets.first { it.label == "6+" }.count)
    }

    @Test
    fun `autopilot counts repeat widget and notification logs`() {
        val session = Session.group(
            Substance.GBL,
            listOf(dose(at(3, 20), source = "REPEAT"), dose(at(3, 21), source = "WIDGET"), dose(at(3, 22), source = "CHOSEN")),
        ).single()
        assertEquals(2, session.autopilot)
        assertEquals(3, session.count)
    }

    @Test
    fun `recovery is the hours between sessions`() {
        val first = Session.group(Substance.GBL, listOf(dose(at(3, 20)), dose(at(3, 23)))).single()
        val second = Session.group(Substance.GBL, listOf(dose(at(4, 20)))).single()
        assertEquals(listOf(21.0), StatsEngine.recoveryHours(listOf(first, second)))
    }

    @Test
    fun `weekly median gap ignores weeks with a single dose`() {
        val now = at(10, 12)
        val sessions = listOf(
            Session.group(Substance.GBL, listOf(dose(at(9, 20)), dose(at(9, 21, 30)), dose(at(9, 23)))).single(),
            Session.group(Substance.GBL, listOf(dose(at(8, 20)), dose(at(8, 21, 20)), dose(at(8, 22, 40)))).single(),
        )
        val points = StatsEngine.weeklyMedianGap(sessions, now)
        assertEquals(90L, points.last().medianGapMin)
        assertEquals(80L, points[points.size - 2].medianGapMin)
    }

    @Test
    fun `start of week lands on a monday`() {
        val monday = StatsEngine.startOfWeek(at(10, 12))
        assertEquals(java.time.DayOfWeek.MONDAY, java.time.Instant.ofEpochMilli(monday).atZone(ZoneId.systemDefault()).dayOfWeek)
    }
}
