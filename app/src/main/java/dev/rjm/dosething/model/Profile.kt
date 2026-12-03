package dev.rjm.dosething.model

import dev.rjm.dosething.data.SubstanceProfileEntity

/** The window in which another dose is due. */
data class Window(val min: Int, val max: Int) {
    init {
        require(max >= min) { "window max must not be before min" }
    }
}

/**
 * A substance's own, editable numbers. Starts from [Substance.defaults] and is then the user's.
 */
data class Profile(
    val substance: Substance,
    val usualDose: Double,
    val window: Window,
    val route: Route,
) {
    fun toEntity(): SubstanceProfileEntity = SubstanceProfileEntity(
        substance = substance.name,
        usualDose = usualDose,
        windowMin = window.min,
        windowMax = window.max,
        route = route.name,
    )

    companion object {
        fun fromEntity(entity: SubstanceProfileEntity): Profile? {
            val substance = Substance.fromId(entity.substance) ?: return null
            return Profile(
                substance = substance,
                usualDose = entity.usualDose,
                window = Window(entity.windowMin, entity.windowMax),
                route = Route.fromId(entity.route),
            )
        }
    }
}

fun Substance.defaults(): Profile = Profile(
    substance = this,
    usualDose = usualDose,
    window = Window(windowMin, windowMax),
    route = defaultRoute,
)
