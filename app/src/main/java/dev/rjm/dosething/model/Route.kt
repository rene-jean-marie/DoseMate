package dev.rjm.dosething.model

/** Administration route. Affects onset, peak and how long a dose stays active. */
enum class Route(val label: String) {
    ORAL_DILUTED("oral, diluted"),
    SMOKED("smoked"),
    BOOTY_BUMP("booty bump"),
    ;

    companion object {
        fun fromId(id: String?): Route = entries.firstOrNull { it.name == id } ?: ORAL_DILUTED
    }
}
