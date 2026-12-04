package dev.rjm.dosething.ui

import androidx.compose.ui.graphics.Color
import dev.rjm.dosething.clock.DoseStatus
import dev.rjm.dosething.ui.theme.Panel

/** The dial ring and every status word share one colour per state. */
fun statusColor(status: DoseStatus): Color = when (status) {
    DoseStatus.CLEAR -> Panel.Green
    DoseStatus.WAITING -> Panel.Cyan
    DoseStatus.OPEN -> Panel.Amber
    DoseStatus.LATE -> Panel.Red
    DoseStatus.STACKED -> Panel.Violet
}

fun statusLabel(status: DoseStatus): String = when (status) {
    DoseStatus.CLEAR -> "clear"
    DoseStatus.WAITING -> "waiting"
    DoseStatus.OPEN -> "open"
    DoseStatus.LATE -> "past window"
    DoseStatus.STACKED -> "stacked"
}
