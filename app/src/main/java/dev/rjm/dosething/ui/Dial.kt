package dev.rjm.dosething.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rjm.dosething.clock.DoseStatus
import dev.rjm.dosething.model.Window
import dev.rjm.dosething.ui.theme.Panel
import kotlin.math.cos
import kotlin.math.sin

private const val START_ANGLE = 150f
private const val SWEEP = 240f
private const val SPAN_HEADROOM = 1.3f

/**
 * The dial: 240dp, a 240° sweep, elapsed minutes drawn against the window band.
 *
 * The band is the amber-to-red stretch of the window, drawn in the track so the arc visibly
 * enters and leaves it. The centre is the elapsed time; the line under it is when you may go
 * again. Everything is monospace and tabular, so the numbers hold still.
 */
@Composable
fun Dial(
    status: DoseStatus,
    window: Window,
    elapsedMin: Long?,
    nextEligibleAt: Long?,
    now: Long,
    modifier: Modifier = Modifier,
    diameter: Int = 240,
) {
    val accent = statusColor(status)
    val span = (window.max * SPAN_HEADROOM).coerceAtLeast(1f)
    val elapsedFraction = ((elapsedMin ?: 0L).toFloat() / span).coerceIn(0f, 1f)
    val minFraction = (window.min / span).coerceIn(0f, 1f)
    val maxFraction = (window.max / span).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .size(diameter.dp)
            .clip(RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke * 2f
            val topLeft = Offset(inset, inset)
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)

            // Track.
            drawArc(
                color = Panel.Hairline,
                startAngle = START_ANGLE,
                sweepAngle = SWEEP,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Butt),
            )

            // Window band: where another dose is due, and where the window closes.
            drawArc(
                color = Panel.Amber.copy(alpha = 0.45f),
                startAngle = START_ANGLE + SWEEP * minFraction,
                sweepAngle = SWEEP * (maxFraction - minFraction),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke * 1.5f, cap = StrokeCap.Butt),
            )

            // Elapsed.
            if (elapsedFraction > 0f) {
                drawArc(
                    color = accent,
                    startAngle = START_ANGLE,
                    sweepAngle = SWEEP * elapsedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }

            // Minute ticks around the outer edge.
            val radius = (size.minDimension / 2) - stroke * 3.2f
            val centre = Offset(size.width / 2, size.height / 2)
            repeat(13) { index ->
                val angle = Math.toRadians((START_ANGLE + SWEEP * index / 12f).toDouble())
                val long = index % 3 == 0
                val inner = radius - if (long) stroke * 0.9f else stroke * 0.45f
                drawLine(
                    color = if (long) Panel.Dim.copy(alpha = 0.55f) else Panel.Hairline,
                    start = Offset(centre.x + radius * cos(angle).toFloat(), centre.y + radius * sin(angle).toFloat()),
                    end = Offset(centre.x + inner * cos(angle).toFloat(), centre.y + inner * sin(angle).toFloat()),
                    strokeWidth = if (long) 1.5f.dp.toPx() else 1.dp.toPx(),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                when {
                    elapsedMin == null -> "—"
                    elapsedMin < 1 -> "0m"
                    else -> compactElapsed(elapsedMin)
                },
                style = MaterialTheme.typography.displayMedium,
                color = Panel.Ink,
                fontWeight = FontWeight.Medium,
            )
            Text(
                if (elapsedMin == null) "nothing logged" else "elapsed",
                style = MaterialTheme.typography.labelSmall,
                color = Panel.Dim,
            )
            // The status word and the clock time repeat in the panel header and the line under
            // the dial; the centre keeps only the countdown, so 186dp does not crowd.
            if (nextEligibleAt != null && status != DoseStatus.CLEAR) {
                Text(
                    when (status) {
                        DoseStatus.OPEN -> "may go"
                        DoseStatus.LATE -> "closed"
                        else -> untilText(now, nextEligibleAt)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = accent,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
