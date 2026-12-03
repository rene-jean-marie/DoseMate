package dev.rjm.dosething.history

import dev.rjm.dosething.data.DoseEvent
import dev.rjm.dosething.model.Profile
import dev.rjm.dosething.model.Substance
import java.time.Instant
import java.time.ZoneId

/** Share of gaps taken before, inside and after the window. */
data class Compliance(val early: Int, val inBand: Int, val late: Int) {
    val total: Int get() = early + inBand + late
}

data class SessionStat(
    val key: Long,
    val startAt: Long,
    val doses: Int,
    val total: Double,
    val minutes: Long,
    val crossedNight: Boolean,
)

data class DepthBucket(val doses: Int, val label: String, val count: Int)

data class WeekPoint(val weekStart: Long, val medianGapMin: Long?)

data class HeatCell(val weekday: Int, val hour: Int, val count: Int)

data class StartPoint(val at: Long, val hour: Int)

data class GapPoint(val index: Int, val minutes: Long)

/**
 * Everything the history screens show, derived with arithmetic only. Sessions are the unit:
 * a single evening is the thing being described, not a dose in isolation.
 */
object StatsEngine {

    const val WEEKS_SHOWN = 8
    private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
    private const val NIGHT_START_HOUR = 2
    private const val NIGHT_END_HOUR = 5

    private fun hourOf(at: Long): Int =
        Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).hour

    private fun weekdayOf(at: Long): Int =
        Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).dayOfWeek.value - 1

    fun nightShiftCrossed(session: Session): Boolean =
        session.doses.any { hourOf(it.at) in NIGHT_START_HOUR until NIGHT_END_HOUR }

    fun compliance(sessions: List<Session>, profile: Profile): Compliance {
        var early = 0
        var inBand = 0
        var late = 0
        for (session in sessions) {
            session.doses.zipWithNext { older, newer ->
                val gap = (newer.at - older.at) / 60_000
                when {
                    gap < profile.window.min -> early++
                    gap > profile.window.max -> late++
                    else -> inBand++
                }
            }
        }
        return Compliance(early, inBand, late)
    }

    /** Newest first, matching how the list is read. */
    fun sessionStats(sessions: List<Session>, limit: Int = 60): List<SessionStat> =
        sessions.takeLast(limit).reversed().map { session ->
            SessionStat(
                key = session.key,
                startAt = session.startAt,
                doses = session.count,
                total = session.total,
                minutes = session.minutes,
                crossedNight = nightShiftCrossed(session),
            )
        }

    fun depthHistogram(sessions: List<Session>): List<DepthBucket> {
        val buckets = (1..5).map { it }
        val counts = buckets.associateWith { depth ->
            sessions.count { session -> session.count == depth }
        }
        val sixPlus = sessions.count { it.count >= 6 }
        return buckets.map { DepthBucket(it, it.toString(), counts[it] ?: 0) } +
            DepthBucket(6, "6+", sixPlus)
    }

    fun weeklyMedianGap(sessions: List<Session>, now: Long): List<WeekPoint> {
        val currentWeek = startOfWeek(now)
        return (WEEKS_SHOWN - 1 downTo 0).map { weeksAgo ->
            val start = currentWeek - weeksAgo * WEEK_MS
            val end = start + WEEK_MS
            val gaps = sessions
                .filter { it.startAt in start until end }
                .flatMap { session ->
                    session.doses.zipWithNext { older, newer -> (newer.at - older.at) / 60_000 }
                }
                .filter { it in 1..(Session.SESSION_GAP_MS / 60_000) }
            WeekPoint(start, median(gaps))
        }
    }

    fun hourHeatmap(sessions: List<Session>): List<HeatCell> {
        val counts = IntArray(7 * 24)
        sessions.flatMap { it.doses }.forEach { dose ->
            counts[weekdayOf(dose.at) * 24 + hourOf(dose.at)]++
        }
        return (0 until 7).flatMap { weekday ->
            (0 until 24).map { hour ->
                HeatCell(weekday, hour, counts[weekday * 24 + hour])
            }
        }
    }

    fun startDrift(sessions: List<Session>): List<StartPoint> =
        sessions.map { StartPoint(it.startAt, hourOf(it.startAt)) }

    /** Hours from one session ending to the next starting. */
    fun recoveryHours(sessions: List<Session>): List<Double> =
        sessions.zipWithNext { earlier, later ->
            (later.startAt - earlier.endAt).toDouble() / 3_600_000
        }.filter { it > 0 }

    fun gapPoints(session: Session): List<GapPoint> =
        session.doses.zipWithNext { older, newer -> (newer.at - older.at) / 60_000 }
            .mapIndexed { index, minutes -> GapPoint(index, minutes) }

    /** Dose amount by position in its session, for spotting the one that got away. */
    fun amountScatter(sessions: List<Session>): List<Pair<Int, Double>> =
        sessions.flatMap { session ->
            session.doses.mapIndexed { index, dose -> index to dose.amount }
        }

    fun nightSessions(sessions: List<Session>): Int = sessions.count { nightShiftCrossed(it) }

    internal fun startOfWeek(at: Long): Long {
        val zoned = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        val monday = zoned.toLocalDate()
            .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        return monday.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun median(values: List<Long>): Long? {
        if (values.size < 2) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[middle - 1] + sorted[middle]) / 2 else sorted[middle]
    }
}

fun List<DoseEvent>.ascending(): List<DoseEvent> = sortedBy { it.at }

fun Substance.toSessions(events: List<DoseEvent>): List<Session> =
    Session.group(this, events.filter { it.substance == name }.ascending())
