package com.d4vram.pillmate2.notifications

import androidx.compose.ui.graphics.Color
import com.d4vram.pillmate2.model.Medication
import com.d4vram.pillmate2.utils.DoseRef
import org.junit.Assert.assertEquals
import org.junit.Test

class IntervalDecisionTest {

    private val hour = 3_600_000L
    private val t = 1_800_000_000_000L
    private val med = Medication(
        id = "m", name = "Syrup", dose = "ml", type = "Jarabe", color = Color.Blue, emoji = "S",
        intervalEnabled = true, intervalMinutes = 240, intervalStartedAt = t - 10 * hour
    )

    private fun dose(id: String, at: Long) = DoseRef(id, at, 1.2)

    @Test
    fun decide_off_cancels() {
        assertEquals(IntervalDecision.Cancel, decideInterval(med.copy(intervalEnabled = false), listOf(dose("a", t)), t))
    }

    @Test
    fun decide_archived_cancels() {
        assertEquals(IntervalDecision.Cancel, decideInterval(med.copy(archived = true), listOf(dose("a", t)), t))
    }

    @Test
    fun decide_noInterval_cancels() {
        assertEquals(IntervalDecision.Cancel, decideInterval(med.copy(intervalMinutes = null), listOf(dose("a", t)), t))
    }

    @Test
    fun decide_noDoseSinceStart_cancels() {
        val started = med.copy(intervalStartedAt = 1_000L)
        assertEquals(IntervalDecision.Cancel, decideInterval(started, listOf(dose("a", 500L)), 2_000L))
    }

    @Test
    fun decide_schedulesFromLatestDose() {
        val decision = decideInterval(med, listOf(dose("a", t - hour), dose("b", t)), t)
        assertEquals(IntervalDecision.ScheduleAt(t + 14_400_000L), decision)
    }

    @Test
    fun decide_dueInPast_firesSoon() {
        val now = t + 5 * hour
        assertEquals(IntervalDecision.ScheduleAt(now + 1_000L), decideInterval(med, listOf(dose("a", t)), now))
    }

    @Test
    fun decide_afterLatestRemoved_fallsBackToPrevious() {
        val t1 = t - hour
        val decision = decideInterval(med, listOf(dose("a", t1)), t)
        assertEquals(IntervalDecision.ScheduleAt(t1 + 4 * hour), decision)
    }

    @Test
    fun decide_intervalChanged_usesSameLastDose() {
        val doses = listOf(dose("a", t))
        val before = decideInterval(med, doses, t) as IntervalDecision.ScheduleAt
        val after = decideInterval(med.copy(intervalMinutes = 360), doses, t) as IntervalDecision.ScheduleAt
        assertEquals(2 * hour, after.triggerAtMillis - before.triggerAtMillis)
    }

    @Test
    fun isDue_onlyWhenTriggerReached() {
        assertEquals(true, isDue(IntervalDecision.ScheduleAt(t + 1_000L), t))
        assertEquals(false, isDue(IntervalDecision.ScheduleAt(t + 2 * hour), t)) // stale alarm after a newer dose
        assertEquals(false, isDue(IntervalDecision.Cancel, t))
    }
}
