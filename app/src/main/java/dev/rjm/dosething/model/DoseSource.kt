package dev.rjm.dosething.model

/** Where a logged dose came from, so autopilot repeats can be counted. */
enum class DoseSource {
    CHOSEN,
    REPEAT,
    WIDGET,
    NOTIFICATION,
    RESTORED,
    ;

    val isAutopilot: Boolean get() = this == REPEAT || this == WIDGET || this == NOTIFICATION

    companion object {
        fun fromId(id: String?): DoseSource = entries.firstOrNull { it.name == id } ?: CHOSEN
    }
}
