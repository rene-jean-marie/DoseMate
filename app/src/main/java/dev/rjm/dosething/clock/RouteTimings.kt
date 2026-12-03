package dev.rjm.dosething.clock

import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance

/**
 * Absorption shape of one substance by one route, in minutes.
 *
 * [settledMin] is when the dose has landed; before that, adding another dose is stacking.
 * [activeMin] is how long the dose still counts towards the active total.
 */
data class Timing(
    val onsetMin: Int,
    val peakMin: Int,
    val settledMin: Int,
    val activeMin: Int,
)

object RouteTimings {
    fun forRoute(substance: Substance, route: Route): Timing = when (substance to route) {
        Substance.GBL to Route.ORAL_DILUTED -> Timing(onsetMin = 12, peakMin = 35, settledMin = 45, activeMin = 180)
        Substance.METH to Route.SMOKED -> Timing(onsetMin = 2, peakMin = 10, settledMin = 20, activeMin = 480)
        Substance.METH to Route.BOOTY_BUMP -> Timing(onsetMin = 8, peakMin = 20, settledMin = 30, activeMin = 600)
        else -> Timing(onsetMin = 10, peakMin = 30, settledMin = 40, activeMin = 240)
    }
}
