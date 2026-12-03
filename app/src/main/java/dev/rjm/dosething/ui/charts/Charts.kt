package dev.rjm.dosething.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.rjm.dosething.data.DoseEvent
import dev.rjm.dosething.history.DepthBucket
import dev.rjm.dosething.history.GapPoint
import dev.rjm.dosething.history.HeatCell
import dev.rjm.dosething.history.SessionStat
import dev.rjm.dosething.history.WeekPoint
import dev.rjm.dosething.model.Substance
import kotlin.math.max

private val MINUTE = 60_000L

@Composable
private fun Caption(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun ChartFrame(height: Int, caption: String, content: @Composable () -> Unit) {
    Column {
        Box(modifier = Modifier.fillMaxWidth().height(height.dp)) { content() }
        Caption(caption)
    }
}

/**
 * Each dose as a bar: solid until it has landed, faded while it is still active, with a tick at
 * its expected peak. The window band for every dose is shaded, so an early dose visually
 * overlaps the previous band.
 */
@Composable
fun LadderChart(
    substance: Substance,
    doses: List<DoseEvent>,
    windowMin: Int,
    windowMax: Int,
    settleMin: (DoseEvent) -> Long,
    activeMin: (DoseEvent) -> Long,
    peakMin: (DoseEvent) -> Long,
    now: Long,
    accent: Color,
) {
    if (doses.isEmpty()) {
        Caption("no doses in this session")
        return
    }
    val from = doses.first().at - 10 * MINUTE
    val tail = doses.maxOf { activeMin(it) } + 30
    val to = max(doses.last().at + tail * MINUTE, now + 15 * MINUTE)
    val span = (to - from).coerceAtLeast(1)
    val bandColor = accent.copy(alpha = 0.10f)
    val settledColor = accent.copy(alpha = 0.85f)
    val activeColor = accent.copy(alpha = 0.32f)
    val nowColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val rowHeight = max(10f, 1f)

    ChartFrame(120, "${windowMin}–${windowMax} min band shaded · tick marks the expected peak") {
        Canvas(modifier = Modifier.fillMaxWidth().height(120.dp)) {
            val rows = doses.size
            val lane = size.height / max(rows, 1)
            fun x(at: Long) = ((at - from).toFloat() / span) * size.width

            doses.forEachIndexed { index, dose ->
                val top = lane * index + lane * 0.15f
                val thickness = (lane * 0.7f).coerceAtMost(rowHeight * 6f)
                val settledEnd = x(dose.at + settleMin(dose) * MINUTE)
                val activeEnd = x(dose.at + activeMin(dose) * MINUTE)
                val peak = x(dose.at + peakMin(dose) * MINUTE)
                val windowStart = x(dose.at + windowMin * MINUTE)
                val windowEnd = x(dose.at + windowMax * MINUTE)

                drawRect(bandColor, Offset(windowStart, top), Size((windowEnd - windowStart).coerceAtLeast(1f), thickness))
                drawRect(settledColor, Offset(x(dose.at), top), Size((settledEnd - x(dose.at)).coerceAtLeast(1f), thickness))
                drawRect(activeColor, Offset(settledEnd, top), Size((activeEnd - settledEnd).coerceAtLeast(1f), thickness))
                drawLine(
                    color = accent,
                    start = Offset(peak, top),
                    end = Offset(peak, top + thickness),
                    strokeWidth = 2f,
                )
            }

            val nowX = x(now)
            drawLine(nowColor, Offset(nowX, 0f), Offset(nowX, size.height), strokeWidth = 2f)
        }
    }
}

/** Summed active amount over the last four hours, decaying as each dose ages out. */
@Composable
fun ActiveCurveChart(
    doses: List<DoseEvent>,
    activeMin: (DoseEvent) -> Long,
    now: Long,
    accent: Color,
) {
    val from = now - 4 * 60 * MINUTE
    ChartFrame(84, "what is still in you, decaying to nothing") {
        Canvas(modifier = Modifier.fillMaxWidth().height(84.dp)) {
            val samples = 96
            val values = FloatArray(samples) { index ->
                val at = from + (index.toLong() * (now - from)) / samples
                doses.sumOf { dose ->
                    val active = activeMin(dose) * MINUTE
                    if (active <= 0 || at <= dose.at) 0.0
                    else ((active - (at - dose.at)).toDouble() / active).coerceIn(0.0, 1.0) * dose.amount
                }.toFloat()
            }
            val peak = values.max().coerceAtLeast(0.001f)
            val path = Path()
            values.forEachIndexed { index, value ->
                val x = size.width * index / (samples - 1)
                val y = size.height - (value / peak) * size.height * 0.92f
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.lineTo(size.width, size.height)
            path.lineTo(0f, size.height)
            path.close()
            drawPath(path, accent.copy(alpha = 0.22f))

            val line = Path()
            values.forEachIndexed { index, value ->
                val x = size.width * index / (samples - 1)
                val y = size.height - (value / peak) * size.height * 0.92f
                if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
            }
            drawPath(line, accent, style = Stroke(width = 2.5f))
        }
    }
}

/** Tonight's gaps against the window band: dots left of the band were early. */
@Composable
fun GapDots(
    gaps: List<GapPoint>,
    windowMin: Int,
    windowMax: Int,
    accent: Color,
    lateColor: Color,
) {
    if (gaps.isEmpty()) {
        Caption("no gaps logged yet")
        return
    }
    val ceiling = max(gaps.maxOf { it.minutes }.toFloat() * 1.15f, windowMax * 1.4f)
    val bandColor = accent.copy(alpha = 0.14f)

    ChartFrame(66, "each dot is a gap · band is ${windowMin}–${windowMax} min") {
        Canvas(modifier = Modifier.fillMaxWidth().height(66.dp)) {
            fun x(minutes: Long) = (minutes.toFloat() / ceiling) * size.width
            drawRect(
                bandColor,
                Offset(x(windowMin.toLong()), 0f),
                Size((x(windowMax.toLong()) - x(windowMin.toLong())).coerceAtLeast(2f), size.height),
            )
            gaps.forEachIndexed { index, gap ->
                val y = size.height * (index + 1) / (gaps.size + 1)
                val color = when {
                    gap.minutes < windowMin -> accent.copy(alpha = 0.9f)
                    gap.minutes > windowMax -> lateColor
                    else -> accent
                }
                drawCircle(color, radius = 5.dp.toPx(), center = Offset(x(gap.minutes), y))
            }
        }
    }
}

/** Doses per session, most sessions on the left. */
@Composable
fun DepthHistogram(buckets: List<DepthBucket>, accent: Color) {
    val peak = buckets.maxOf { it.count }.coerceAtLeast(1)
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().height(90.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            buckets.forEach { bucket ->
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        bucket.count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
                        Canvas(modifier = Modifier.fillMaxWidth().height((bucket.count.toFloat() / peak * 62f).dp)) {
                            drawRect(accent.copy(alpha = if (bucket.count == 0) 0.16f else 0.8f))
                        }
                    }
                    Text(
                        bucket.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Caption("doses per session · how deep a night usually gets")
    }
}

@Composable
fun SessionBars(stats: List<SessionStat>, accent: Color, nightColor: Color, formatTotal: (Double) -> String) {
    if (stats.isEmpty()) {
        Caption("no sessions yet")
        return
    }
    val ordered = stats.reversed()
    val peak = ordered.maxOf { it.total }.coerceAtLeast(0.001)

    ChartFrame(90, "each bar is one session · amber bars ran past 02:00") {
        Canvas(modifier = Modifier.fillMaxWidth().height(90.dp)) {
            val slot = size.width / ordered.size
            ordered.forEachIndexed { index, stat ->
                val h = ((stat.total / peak) * size.height * 0.95f).toFloat()
                drawRect(
                    if (stat.crossedNight) nightColor.copy(alpha = 0.85f) else accent.copy(alpha = 0.75f),
                    Offset(index * slot + slot * 0.15f, size.height - h),
                    Size(slot * 0.7f, h.coerceAtLeast(1f)),
                )
            }
        }
    }
}

@Composable
fun WeeklyGapLine(points: List<WeekPoint>, accent: Color) {
    val filled = points.filter { it.medianGapMin != null }
    if (filled.size < 2) {
        Caption("two weeks of gaps needed before this means anything")
        return
    }
    val maxValue = filled.maxOf { it.medianGapMin!! }.toFloat()
    ChartFrame(80, "median gap per week · falling means you are redosing sooner") {
        Canvas(modifier = Modifier.fillMaxWidth().height(80.dp)) {
            var previous: Offset? = null
            filled.forEachIndexed { index, point ->
                val value = point.medianGapMin ?: return@forEachIndexed
                val x = size.width * (index + 0.5f) / filled.size
                val y = size.height - (value.toFloat() / maxValue) * size.height * 0.9f
                drawCircle(accent, 4.dp.toPx(), Offset(x, y))
                previous?.let { drawLine(accent.copy(alpha = 0.6f), it, Offset(x, y), 2f) }
                previous = Offset(x, y)
            }
        }
    }
}

@Composable
fun DoseHourHeatmap(cells: List<HeatCell>, accent: Color) {
    if (cells.all { it.count == 0 }) {
        Caption("no doses yet")
        return
    }
    val peak = cells.maxOf { it.count }.coerceAtLeast(1)
    Column {
        Row(modifier = Modifier.fillMaxWidth().height(90.dp)) {
        Column(modifier = Modifier.width(18.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { day ->
                Text(
                    day,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(90.dp)) {
            val cellW = size.width / 24f
            val cellH = size.height / 7f
            cells.forEach { cell ->
                drawRect(
                    accent.copy(alpha = 0.06f + 0.8f * cell.count / peak),
                    Offset(cell.hour * cellW, cell.weekday * cellH),
                    Size(cellW * 0.86f, cellH * 0.8f),
                )
            }
        }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(start = 18.dp)) {
            listOf("0", "6", "12", "18").forEach { hour ->
                Text(hour, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
            }
        }
        Caption("when you dose · rows are Mon–Sun, one column per hour")
    }
}

@Composable
fun StartDriftScatter(points: List<dev.rjm.dosething.history.StartPoint>, accent: Color) {
    if (points.size < 2) {
        Caption("needs a couple of sessions")
        return
    }
    ChartFrame(70, "hour each session started · points drifting up means later nights") {
        Canvas(modifier = Modifier.fillMaxWidth().height(70.dp)) {
            points.forEachIndexed { index, point ->
                val x = size.width * index / (points.size - 1).coerceAtLeast(1)
                val y = size.height * (1f - point.hour / 24f)
                drawCircle(accent.copy(alpha = 0.8f), 3.5.dp.toPx(), Offset(x, y))
            }
        }
    }
}

@Composable
fun RecoveryBars(hours: List<Double>, accent: Color) {
    if (hours.size < 2) {
        Caption("needs two sessions")
        return
    }
    val peak = hours.max().coerceAtLeast(0.001)
    ChartFrame(60, "hours between one session ending and the next starting") {
        Canvas(modifier = Modifier.fillMaxWidth().height(60.dp)) {
            val slot = size.width / hours.size
            hours.forEachIndexed { index, value ->
                val h = ((value / peak) * size.height * 0.95f).toFloat()
                drawRect(
                    accent.copy(alpha = 0.7f),
                    Offset(index * slot + slot * 0.2f, size.height - h),
                    Size(slot * 0.6f, h.coerceAtLeast(1f)),
                )
            }
        }
    }
}

@Composable
fun AmountScatter(points: List<Pair<Int, Double>>, accent: Color) {
    if (points.size < 3) {
        Caption("needs a few doses")
        return
    }
    val maxAmount = points.maxOf { it.second }.coerceAtLeast(0.001)
    val maxIndex = points.maxOf { it.first }.coerceAtLeast(1)
    ChartFrame(70, "each dot is a dose · amount against position in its session") {
        Canvas(modifier = Modifier.fillMaxWidth().height(70.dp)) {
            val slot = size.width / (maxIndex + 1).toFloat()
            points.forEach { (index, amount) ->
                // deterministic jitter so doses sharing a position do not stack into a bar
                val jitter = (((index * 31 + (amount * 1000).toInt()) % 7) - 3) * slot * 0.09f
                val x = slot * (index + 0.5f) + jitter
                val y = size.height - (amount / maxAmount).toFloat() * size.height * 0.92f
                drawCircle(accent.copy(alpha = 0.55f), 4.dp.toPx(), Offset(x, y))
            }
        }
    }
}
