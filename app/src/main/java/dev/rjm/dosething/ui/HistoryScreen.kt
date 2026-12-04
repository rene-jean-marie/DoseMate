package dev.rjm.dosething.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.rjm.dosething.ClockUi
import dev.rjm.dosething.Sheet
import dev.rjm.dosething.history.Session
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount
import dev.rjm.dosething.ui.theme.Panel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dateFormat = DateTimeFormatter.ofPattern("EEE d MMM")

fun dayLabel(at: Long): String =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(dateFormat)

/** Sessions, newest first, one substance at a time. */
@Composable
fun HistoryScreen(
    ui: ClockUi,
    onOpen: (Substance, Long) -> Unit,
    onSeedDemo: () -> Unit,
    onImport: () -> Unit,
) {
    val substance = when (val nav = ui.nav) {
        is dev.rjm.dosething.Nav.History -> dev.rjm.dosething.Nav.History
        else -> null
    }
    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        item {
            Spacer(Modifier.height(12.dp))
            Text("HISTORY", style = MaterialTheme.typography.headlineMedium)
            Text(
                "one block per session · tap to open",
                style = MaterialTheme.typography.labelSmall,
                color = Panel.Dim,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ui.sessions.values.sumOf { it.size } <= 1) {
                    TextButton(onClick = onSeedDemo) { Text("load demo history") }
                }
                TextButton(onClick = onImport) { Text("import / export") }
            }
            Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(1.dp).background(Panel.Hairline))
            Spacer(Modifier.height(6.dp))
        }
        Substance.ordered().forEach { each ->
            val sessions = ui.sessions[each].orEmpty().reversed()
            item(key = "header-${each.name}") { SectionHeader(each, sessions.size) }
            items(sessions, key = { "${each.name}-${it.key}" }) { session ->
                SessionRow(session) { onOpen(each, session.key) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    substance?.let { }
}

@Composable
private fun SectionHeader(substance: Substance, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(substance.label.uppercase(), style = MaterialTheme.typography.labelMedium, color = Panel.Ink)
        Spacer(Modifier.weight(1f))
        Text(
            "$count SESSION${if (count == 1) "" else "S"}",
            style = MaterialTheme.typography.labelSmall,
            color = Panel.Dim,
        )
    }
}

@Composable
private fun SessionRow(session: Session, onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .border(1.dp, Panel.Hairline, RoundedCornerShape(3.dp))
            .background(Panel.Panel, RoundedCornerShape(3.dp))
            .clickable(onClick = onOpen)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${dayLabel(session.startAt)} · ${clockTime(session.startAt)}–${clockTime(session.endAt)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "${session.count} dose${if (session.count == 1) "" else "s"} · " +
                        session.substance.formatAmount(session.total) +
                        if (session.minutes > 0) " over ${durationText(session.minutes)}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = Panel.Dim,
                )
            }
            if (session.peakDepth > 1) {
                Text(
                    "PEAK ${session.peakDepth}",
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor(dev.rjm.dosething.clock.DoseStatus.STACKED),
                )
            }
        }
    }
}

@Suppress("unused")
private val dummySheet = Sheet.None
