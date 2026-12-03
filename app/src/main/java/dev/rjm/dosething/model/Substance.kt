package dev.rjm.dosething.model

/**
 * The two substances the clock knows about. Everything time-related is per substance and
 * overridable later; defaults below are the user's own working numbers.
 */
enum class Substance(
    val label: String,
    val unitLabel: String,
    val decimals: Int,
    val step: Double,
    val usualDose: Double,
    val windowMin: Int,
    val windowMax: Int,
    val defaultRoute: Route,
    val routes: List<Route>,
    val advisoryWindow: Boolean,
) {
    GBL(
        label = "GBL",
        unitLabel = "ml",
        decimals = 1,
        step = 0.1,
        usualDose = 1.2,
        windowMin = 60,
        windowMax = 90,
        defaultRoute = Route.ORAL_DILUTED,
        routes = listOf(Route.ORAL_DILUTED),
        advisoryWindow = false,
    ),
    METH(
        label = "Meth",
        unitLabel = "g",
        decimals = 2,
        step = 0.02,
        usualDose = 0.05,
        windowMin = 180,
        windowMax = 240,
        defaultRoute = Route.BOOTY_BUMP,
        routes = listOf(Route.BOOTY_BUMP, Route.SMOKED),
        advisoryWindow = true,
    ),
    ;

    /** GBL comes first: it is the substance with a closing window. */
    companion object {
        fun fromId(id: String?): Substance? = entries.firstOrNull { it.name == id }
        fun ordered(): List<Substance> = listOf(GBL, METH)
    }
}

/** Renders an amount in the substance's own unit. */
fun Substance.formatAmount(amount: Double): String =
    String.format("%.${decimals}f %s", amount, unitLabel)
