package dev.rjm.dosething.clock

import dev.rjm.dosething.model.Profile
import dev.rjm.dosething.model.Route

/** One logged dose, in the minimal shape the clock needs. */
data class Dose(
    val id: Long,
    val amount: Double,
    val route: Route,
    val at: Long,
)

/** A dose still inside its active window, as shown on the stack row. */
data class StackEntry(
    val id: Long,
    val amount: Double,
    val at: Long,
    val route: Route,
    val elapsedMin: Long,
    val settled: Boolean,
    val peakInMin: Long?,
)

enum class DoseStatus { CLEAR, WAITING, OPEN, LATE, STACKED }

data class ClockState(
    val status: DoseStatus,
    val nextEligibleAt: Long?,
    val hardLineAt: Long?,
    val activeAmount: Double,
    val activeCount: Int,
    val stack: List<StackEntry>,
    val reason: String,
)

private const val MINUTE = 60_000L
private const val STACK_BUFFER_MIN = 10L

/**
 * The whole point of the app: given the logged doses of one substance and the current time,
 * decide whether another dose is due, and how much is already stacked up.
 *
 * Pure and Android-free so it can be tested with plain JUnit.
 */
object ClockEngine {

    fun evaluate(now: Long, profile: Profile, doses: List<Dose>): ClockState {
        val substance = profile.substance
        val active = doses
            .filter { it.at <= now }
            .map { it to RouteTimings.forRoute(substance, it.route) }
            .filter { (dose, timing) -> now < dose.at + timing.activeMin * MINUTE }
            .sortedByDescending { (dose, _) -> dose.at }

        val activeAmount = active.sumOf { (dose, _) -> dose.amount }
        val stack = active.take(3).map { (dose, timing) ->
            StackEntry(
                id = dose.id,
                amount = dose.amount,
                at = dose.at,
                route = dose.route,
                elapsedMin = (now - dose.at) / MINUTE,
                settled = now >= dose.at + timing.settledMin * MINUTE,
                peakInMin = ((dose.at + timing.peakMin * MINUTE) - now).coerceAtLeast(0) / MINUTE,
            )
        }

        if (active.isEmpty()) {
            return ClockState(
                status = DoseStatus.CLEAR,
                nextEligibleAt = null,
                hardLineAt = null,
                activeAmount = 0.0,
                activeCount = 0,
                stack = emptyList(),
                reason = "Nothing active",
            )
        }

        val anchor = active.first()
        val base = anchor.first.at + profile.window.min * MINUTE
        val hardLine = anchor.first.at + profile.window.max * MINUTE
        val unsettled = active.filter { (dose, timing) -> now < dose.at + timing.settledMin * MINUTE }

        val status: DoseStatus
        val next: Long
        val reason: String

        // Stacking wins over everything: an unsettled dose on top of another one means the
        // last dose is still climbing and a third would land on top of it.
        if (active.size >= 2 && unsettled.isNotEmpty()) {
            val pushed = unsettled.maxOf { (dose, timing) ->
                dose.at + (timing.peakMin + STACK_BUFFER_MIN) * MINUTE
            }
            status = DoseStatus.STACKED
            next = maxOf(pushed, base, now)
            reason = if (unsettled.size >= 2) {
                "Two doses still coming up — wait for them to land"
            } else {
                "Last dose still coming up — a third would land on top of it"
            }
        } else if (now < base) {
            status = DoseStatus.WAITING
            next = base
            reason = "${profile.window.min} min after the last dose"
        } else if (now < hardLine) {
            status = DoseStatus.OPEN
            next = now
            reason = "Window is open"
        } else {
            status = DoseStatus.LATE
            next = now
            reason = "Past ${profile.window.max} min — the window has closed"
        }

        return ClockState(
            status = status,
            nextEligibleAt = next,
            hardLineAt = hardLine,
            activeAmount = activeAmount,
            activeCount = active.size,
            stack = stack,
            reason = reason,
        )
    }
}
