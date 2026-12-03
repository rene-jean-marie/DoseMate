package dev.rjm.dosething.history

import dev.rjm.dosething.data.DoseEvent
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Substance

/**
 * A run of doses with no gap over eight hours. Sessions crossing midnight belong to the day
 * they started, and the rule is the same everywhere the app draws one.
 */
data class Session(
    val key: Long,
    val substance: Substance,
    /** Ascending by time. */
    val doses: List<DoseEvent>,
) {
    val startAt: Long get() = doses.first().at
    val endAt: Long get() = doses.last().at
    val count: Int get() = doses.size
    val total: Double get() = doses.sumOf { it.amount }
    val minutes: Long get() = (endAt - startAt) / 60_000
    val autopilot: Int get() = doses.count { DoseSource.fromId(it.source).isAutopilot }
    val highestPoint: Double get() = doses.maxOf { it.amount }

    /** Highest number of doses in the body at once inside this session. */
    val peakDepth: Int
        get() {
            var depth = 0
            var best = 0
            val edges = doses.flatMap { listOf(it.at to 1, it.at + SESSION_ACTIVE_MS to -1) }
                .sortedWith(compareBy({ it.first }, { it.second }))
            for ((_, delta) in edges) {
                depth += delta
                if (depth > best) best = depth
            }
            return best
        }

    companion object {
        const val SESSION_GAP_MS = 8 * 60 * 60 * 1000L
        const val SESSION_ACTIVE_MS = 3 * 60 * 60 * 1000L

        /** [events] ascending by time. */
        fun group(substance: Substance, events: List<DoseEvent>): List<Session> {
            val sessions = mutableListOf<Session>()
            var current = mutableListOf<DoseEvent>()

            for (event in events) {
                val previous = current.lastOrNull()
                if (previous != null && event.at - previous.at > SESSION_GAP_MS) {
                    sessions += Session(current.first().at, substance, current)
                    current = mutableListOf()
                }
                current += event
            }
            if (current.isNotEmpty()) sessions += Session(current.first().at, substance, current)
            return sessions
        }
    }
}

internal fun DoseEvent.minutesBetween(other: DoseEvent): Long = (at - other.at) / 60_000
