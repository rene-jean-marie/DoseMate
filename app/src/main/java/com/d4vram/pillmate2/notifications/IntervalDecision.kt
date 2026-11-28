package com.d4vram.pillmate2.notifications

import com.d4vram.pillmate2.model.Medication
import com.d4vram.pillmate2.utils.DoseRef
import com.d4vram.pillmate2.utils.IntervalTimer

sealed interface IntervalDecision {
    data object Cancel : IntervalDecision
    data class ScheduleAt(val triggerAtMillis: Long) : IntervalDecision
}

/** Delay used when the due time has already passed (boot after due, back-dated dose). */
internal const val PAST_DUE_DELAY_MS = 1_000L

/**
 * Pure decision for one medication's interval alarm.
 * Cancel when the timer is off, archived, has no interval, or no dose was logged since it was switched on.
 * A due time in the past fires almost immediately instead of being skipped.
 */
fun decideInterval(med: Medication, doses: List<DoseRef>, nowMillis: Long): IntervalDecision {
    val minutes = med.intervalMinutes
    if (!med.intervalEnabled || med.archived || minutes == null || minutes <= 0) return IntervalDecision.Cancel
    val last = IntervalTimer.latestDoseAt(doses, med.intervalStartedAt) ?: return IntervalDecision.Cancel
    val due = IntervalTimer.dueAt(last.atMillis, minutes)
    return IntervalDecision.ScheduleAt(if (due <= nowMillis) nowMillis + PAST_DUE_DELAY_MS else due)
}

/** Slack so an alarm delivered a little early still counts as due. */
internal const val DUE_SLACK_MS = 60_000L

/** True when the alarm that just fired is really due; false for a stale alarm (e.g. a newer dose was logged). */
fun isDue(decision: IntervalDecision, nowMillis: Long): Boolean =
    decision is IntervalDecision.ScheduleAt && decision.triggerAtMillis <= nowMillis + DUE_SLACK_MS
