package dev.rjm.dosething.model

/** Where a logged dose came from, so autopilot repeats can be counted. */
enum class DoseSource {
    CHOSEN,
    REPEAT,
    WIDGET,
    NOTIFICATION,
    RESTORED,
    PRESET,
    TILE,
    SHORTCUT,
    NFC,
    SPEECH,
    MEDIA,
    ;

    /** Logged without opening a picker: the amount was decided for you. */
    val isAutopilot: Boolean
        get() = this == REPEAT || this == WIDGET || this == NOTIFICATION ||
            this == TILE || this == SHORTCUT || this == NFC || this == MEDIA

    companion object {
        fun fromId(id: String?): DoseSource = entries.firstOrNull { it.name == id } ?: CHOSEN
    }
}
