package com.d4vram.pillmate2.notifications.alarm

/** What to do when a RING request arrives while [ringing] may already be ringing. */
sealed interface RingTransition {
    /** Nothing was ringing. */
    data object StartFresh : RingTransition

    /** Same medication again: just refresh. */
    data object Refresh : RingTransition

    /** Another medication was ringing: leave it a due notification, then ring the new one. */
    data class SwitchFrom(val previousId: String) : RingTransition
}

fun ringTransition(ringing: String?, incoming: String): RingTransition = when (ringing) {
    null -> RingTransition.StartFresh
    incoming -> RingTransition.Refresh
    else -> RingTransition.SwitchFrom(ringing)
}
