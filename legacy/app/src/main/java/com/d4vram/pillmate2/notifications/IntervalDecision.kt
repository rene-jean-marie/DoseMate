package com.d4vram.pillmate2.notifications

import com.d4vram.pillmate2.model.Medication
import com.d4vram.pillmate2.utils.DoseRef
import com.d4vram.pillmate2.utils.IntervalTimer

sealed interface IntervalDecision {
    data object Cancel : IntervalDecision
    /** Past-due time already delivered (and answered): nothing to schedule, but do not touch visible alerts. */
    data object AlreadyFired : IntervalDecision
    data class ScheduleAt(val triggerAtMillis: Long) : IntervalDecision
}

/** Delay used when the due time has already passed (boot after due, back-dated dose). */
internal const val PAST_DUE_DELAY_MS = 1_000L

/**
 * Pure decision for one medication's interval alarm.
 * Cancel when the timer is off, archived, has no interval, or no dose was logged since it was switched on.
 * A due time in the past fires almost immediately instead of being skipped, unless that due time
 * already fired ([lastFiredDueAt]); a pending snooze ([snoozeUntil]) wins over a past-due time.
 */
fun decideInterval(
    med: Medication,
    doses: List<DoseRef>,
    nowMillis: Long,
    lastFiredDueAt: Long? = null,
    snoozeUntil: Long? = null
): IntervalDecision {
    val minutes = med.intervalMinutes
    if (!med.intervalEnabled || med.archived || minutes == null || minutes <= 0) return IntervalDecision.Cancel
    val last = IntervalTimer.latestDoseAt(doses, med.intervalStartedAt) ?: return IntervalDecision.Cancel
    val due = IntervalTimer.dueAt(last.atMillis, minutes)
    if (due <= nowMillis) {
        // A snooze belongs to a due time that has passed; a newer dose (future due) makes it obsolete.
        if (snoozeUntil != null) {
            return IntervalDecision.ScheduleAt(if (snoozeUntil > nowMillis) snoozeUntil else nowMillis + PAST_DUE_DELAY_MS)
        }
        if (lastFiredDueAt != null && lastFiredDueAt >= due) return IntervalDecision.AlreadyFired
    }
    return IntervalDecision.ScheduleAt(if (due <= nowMillis) nowMillis + PAST_DUE_DELAY_MS else due)
}

/** Slack so an alarm delivered a little early still counts as due. */
internal const val DUE_SLACK_MS = 60_000L

/** True when the alarm that just fired is really due; false for a stale alarm (e.g. a newer dose was logged). */
fun isDue(decision: IntervalDecision, nowMillis: Long): Boolean =
    decision is IntervalDecision.ScheduleAt && decision.triggerAtMillis <= nowMillis + DUE_SLACK_MS
