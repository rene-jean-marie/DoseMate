package dev.rjm.dosething.log

import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import kotlin.math.ceil

/**
 * One log, before it is written. Every surface builds one of these and hands it to [LogFunnel],
 * so amounts, routes and sources are decided in exactly one place.
 */
data class LogRequest(
    val substance: Substance,
    val amount: Double,
    val route: Route,
    val source: DoseSource,
)

/**
 * An armed, not-yet-written log. In-app logs sit here for [LogFunnel.WINDOW_MS] first, so a
 * mistap costs one tap to cancel instead of a deletion.
 */
data class PendingLog(
    val request: LogRequest,
    val deadlineAt: Long,
    val remainingMs: Long = LogFunnel.WINDOW_MS,
) {
    /** Whole seconds still on the bar, 5…1. */
    val secondsLeft: Int get() = ceil(remainingMs / 1000.0).toInt().coerceIn(1, 5)

    /** 0…1 for the draining bar. */
    val fraction: Float get() = (remainingMs.toFloat() / LogFunnel.WINDOW_MS).coerceIn(0f, 1f)

    val expired: Boolean get() = remainingMs <= 0

    /** Re-ages the log against a fresh uptime reading. */
    fun drain(now: Long): PendingLog = copy(remainingMs = (deadlineAt - now).coerceAtLeast(0))
}
