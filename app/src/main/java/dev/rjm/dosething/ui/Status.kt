package dev.rjm.dosething.ui

import androidx.compose.ui.graphics.Color
import dev.rjm.dosething.clock.DoseStatus

fun statusColor(status: DoseStatus): Color = when (status) {
    DoseStatus.CLEAR -> Color(0xFF3DDC84)
    DoseStatus.WAITING -> Color(0xFF4FB3BF)
    DoseStatus.OPEN -> Color(0xFFE9B949)
    DoseStatus.LATE -> Color(0xFFE2654F)
    DoseStatus.STACKED -> Color(0xFF9C7BE0)
}

fun statusLabel(status: DoseStatus): String = when (status) {
    DoseStatus.CLEAR -> "clear"
    DoseStatus.WAITING -> "waiting"
    DoseStatus.OPEN -> "open"
    DoseStatus.LATE -> "past window"
    DoseStatus.STACKED -> "stacked"
}
