package dev.rjm.dosething.clock

import dev.rjm.dosething.model.Substance

/**
 * What the history says about how this substance is actually taken. All of it is arithmetic
 * over the logged doses — no model, no advice.
 */
data class Patterns(
    val usualDose: Double?,
    val usualGapMin: Long?,
    /** Positive when the last week has been tighter than the week before. */
    val gapDriftMin: Long?,
    val overUsual: Boolean,
) {
    val learned: Boolean get() = usualDose != null || usualGapMin != null
}

private const val MIN_DOSES_FOR_USUAL = 5
private const val MIN_GAPS_FOR_GAP = 3
private const val SESSION_GAP_LIMIT_MIN = 8 * 60L

/**
 * Gaps shorter than this are stack pile-ups rather than a rhythm: five doses inside two
 * hours would otherwise read as a "usual" gap of six minutes.
 */
private const val MIN_GAP_MIN = 30L
private const val WEEK_MS = 7 * 24 * 60 * 60 * 1000L
private const val OVER_USUAL_FACTOR = 1.25

object PatternEngine {

    /**
     * [doses] newest first. Returns nulls until there is enough history to be worth showing,
     * so the card never quotes a "usual" off one dose.
     */
    fun derive(substance: Substance, fallbackUsual: Double, doses: List<Dose>, now: Long): Patterns {
        val own = doses.filter { it.at <= now }
        val recentAmounts = own.take(20).map { it.amount }

        val usualDose = if (recentAmounts.size >= MIN_DOSES_FOR_USUAL) median(recentAmounts) else null

        val gaps = own.zipWithNext { newer, older -> (newer.at - older.at) / 60_000L }
            .filter { it in MIN_GAP_MIN..SESSION_GAP_LIMIT_MIN }
            .take(10)
        val usualGap = if (gaps.size >= MIN_GAPS_FOR_GAP) median(gaps.map { it.toDouble() }).toLong() else null

        val drift = drift(own, now)

        val lastAmount = own.firstOrNull()?.amount
        val reference = usualDose ?: fallbackUsual
        val overUsual = lastAmount != null && lastAmount > reference * OVER_USUAL_FACTOR

        return Patterns(usualDose, usualGap, drift, overUsual)
    }

    /** Median gap of the last 7 days minus the 7 days before. Negative means tightening. */
    private fun drift(doses: List<Dose>, now: Long): Long? {
        val thisWeek = doses.filter { it.at >= now - WEEK_MS }
        val lastWeek = doses.filter { it.at in (now - 2 * WEEK_MS)..<now - WEEK_MS }
        val recentGap = medianGap(thisWeek) ?: return null
        val previousGap = medianGap(lastWeek) ?: return null
        return recentGap - previousGap
    }

    private fun medianGap(doses: List<Dose>): Long? {
        if (doses.size < 3) return null
        val gaps = doses.zipWithNext { newer, older -> (newer.at - older.at) / 60_000L }
            .filter { it in MIN_GAP_MIN..SESSION_GAP_LIMIT_MIN }
        if (gaps.size < 2) return null
        return median(gaps.map { it.toDouble() }).toLong()
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[middle - 1] + sorted[middle]) / 2 else sorted[middle]
    }
}
