package dev.rjm.dosething.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rjm.dosething.clock.DoseStatus
import dev.rjm.dosething.clock.RouteTimings
import dev.rjm.dosething.history.Session
import dev.rjm.dosething.history.StatsEngine
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.formatAmount
import dev.rjm.dosething.ui.charts.ActiveCurveChart
import dev.rjm.dosething.ui.charts.GapDots
import dev.rjm.dosething.ui.charts.LadderChart
import dev.rjm.dosething.ui.theme.Panel

private const val MINUTE = 60_000L

/** One session, in full: what overlapped, what is left, and the rows behind it. */
@Composable
fun SessionScreen(
    session: Session,
    profile: dev.rjm.dosething.model.Profile,
    now: Long,
    onBack: () -> Unit,
    onDelete: (Long, Double, Long) -> Unit,
    onShift: (Long, Long) -> Unit,
) {
    val substance = session.substance
    val accent = statusColor(DoseStatus.STACKED)
    val settled: (dev.rjm.dosething.data.DoseEvent) -> Long = {
        RouteTimings.forRoute(substance, dev.rjm.dosething.model.Route.fromId(it.route)).settledMin.toLong()
    }
    val active: (dev.rjm.dosething.data.DoseEvent) -> Long = {
        RouteTimings.forRoute(substance, dev.rjm.dosething.model.Route.fromId(it.route)).activeMin.toLong()
    }
    val peak: (dev.rjm.dosething.data.DoseEvent) -> Long = {
        RouteTimings.forRoute(substance, dev.rjm.dosething.model.Route.fromId(it.route)).peakMin.toLong()
    }
    val lastAt = session.doses.last().at

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        TextButton(onClick = onBack, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Text("← HISTORY", style = MaterialTheme.typography.labelSmall, color = Panel.Dim)
        }
        Text(
            "${dayLabel(session.startAt)} · ${clockTime(session.startAt)}–${clockTime(session.endAt)}",
            style = MaterialTheme.typography.titleLarge,
        )

        // Tonight's tally
        Text(
            "${session.count} dose${if (session.count == 1) "" else "s"} · " +
                "${substance.formatAmount(session.total)} · ${durationText(session.minutes)}",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = accent,
        )
        Text(
            "peak ${session.peakDepth} at once · ${session.autopilot} of ${session.count} logged on autopilot",
            style = MaterialTheme.typography.labelSmall,
            color = Panel.Dim,
        )

        // Clear-by
        val clearAt = lastAt + active(session.doses.last()) * MINUTE
        Text(
            if (clearAt > now) "clear by ${clockTime(clearAt)} · ${untilText(now, clearAt)}"
            else "clear since ${clockTime(clearAt)}",
            style = MaterialTheme.typography.titleSmall,
            color = Panel.Dim,
        )

        Spacer(Modifier.height(16.dp))
        LadderChart(
            substance = substance,
            doses = session.doses,
            windowMin = profile.window.min,
            windowMax = profile.window.max,
            settleMin = settled,
            activeMin = active,
            peakMin = peak,
            now = now,
            accent = accent,
        )

        Spacer(Modifier.height(18.dp))
        ActiveCurveChart(doses = session.doses, activeMin = active, now = now, accent = accent)

        Spacer(Modifier.height(18.dp))
        GapDots(
            gaps = StatsEngine.gapPoints(session),
            windowMin = profile.window.min,
            windowMax = profile.window.max,
            accent = accent,
            lateColor = statusColor(DoseStatus.LATE),
        )

        Spacer(Modifier.height(18.dp))
        val routes = session.doses.groupingBy { it.route }.eachCount()
        Text(
            "routes · " + routes.entries.joinToString(", ") { (route, count) -> "$route $count" },
            style = MaterialTheme.typography.labelSmall,
            color = Panel.Dim,
        )

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Text("doses", style = MaterialTheme.typography.labelMedium)
        session.doses.reversed().forEach { dose ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "${clockTime(dose.at)} · ${substance.formatAmount(dose.amount)} · ${dose.route}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (DoseSource.fromId(dose.source).isAutopilot) {
                        Text(
                            "AUTOPILOT",
                            style = MaterialTheme.typography.labelSmall,
                            color = Panel.Dim,
                        )
                    }
                }
                TextButton(onClick = { onShift(dose.id, dose.at - 5 * MINUTE) }) { Text("−5m") }
                TextButton(onClick = { onShift(dose.id, dose.at + 5 * MINUTE) }) { Text("+5m") }
                TextButton(onClick = { onDelete(dose.id, dose.amount, dose.at) }) { Text("×") }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}
