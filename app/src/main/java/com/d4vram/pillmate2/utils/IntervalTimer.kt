package com.d4vram.pillmate2.utils

/** A logged dose, reduced to what the interval timer needs. */
data class DoseRef(val entryId: String, val atMillis: Long, val quantity: Double)

/**
 * Pure time math for the "remind me N h after my last dose" timer.
 * No Android imports: unit-tested on the JVM.
 */
object IntervalTimer {

    private const val MINUTE_MS = 60_000L

    /** Longest gap to the previous dose still shown in History; longer ones are a different dosing day. */
    const val MAX_SHOWN_GAP_MS = 24 * 60 * MINUTE_MS

    /** Latest dose at/after [startedAt] (null = no lower bound). Back-dated logs are ordered by time, not insertion. */
    fun latestDoseAt(doses: List<DoseRef>, startedAt: Long?): DoseRef? =
        doses.filter { startedAt == null || it.atMillis >= startedAt }.maxByOrNull { it.atMillis }

    fun dueAt(lastDoseMillis: Long, intervalMinutes: Int): Long =
        lastDoseMillis + intervalMinutes * MINUTE_MS

    /** Real gap to the previous dose for each entry, only when that gap is at most [maxGapMillis]. */
    fun gapsSincePrevious(doses: List<DoseRef>, maxGapMillis: Long): Map<String, Long> =
        doses.sortedBy { it.atMillis }
            .zipWithNext { previous, current -> current.entryId to (current.atMillis - previous.atMillis) }
            .filter { (_, gap) -> gap <= maxGapMillis }
            .toMap()

    /** Interval medications pre-fill the last amount taken; everything else keeps 1. */
    fun defaultQuantity(intervalEnabled: Boolean, doses: List<DoseRef>): Double =
        if (intervalEnabled) doses.maxByOrNull { it.atMillis }?.quantity ?: 1.0 else 1.0

    /** Whole minutes, floored: "4 h 23 min", "23 min", "0 min". */
    fun formatDuration(millis: Long): String {
        val totalMinutes = (millis.coerceAtLeast(0L) / MINUTE_MS)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) "$hours h $minutes min" else "$minutes min"
    }
}
