package dev.rjm.dosething.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rjm.dosething.ClockUi
import dev.rjm.dosething.Sheet
import dev.rjm.dosething.SubstanceUi
import dev.rjm.dosething.clock.DoseStatus
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClockScreen(
    ui: ClockUi,
    onLog: (Substance, Double, dev.rjm.dosething.model.DoseSource) -> Unit,
    onDelete: (Substance, Long, Double, Long) -> Unit,
    onUndo: () -> Unit,
    onDismissUndo: () -> Unit,
    onRoute: (Substance, Route) -> Unit,
    onOpenSheet: (Sheet) -> Unit,
    onSaveProfile: (dev.rjm.dosething.model.Profile) -> Unit,
    onResetProfile: (Substance) -> Unit,
    onSeedDemo: () -> Unit,
) {
    Scaffold { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    "DoseMate",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.combinedClickable(onClick = {}, onLongClick = onSeedDemo),
                )
                Text(
                    "last dose · how long ago · when you may go again",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ui.cards.forEach { card ->
                    SubstanceCard(
                        ui = card,
                        now = ui.now,
                        onLog = { amount -> onLog(card.substance, amount, dev.rjm.dosething.model.DoseSource.REPEAT) },
                        onDelete = onDelete,
                        onRoute = { route -> onRoute(card.substance, route) },
                        onDifferent = { onOpenSheet(Sheet.Amount(card.substance)) },
                        onSettings = { onOpenSheet(Sheet.Settings(card.substance)) },
                    )
                }

                Spacer(Modifier.height(48.dp))
            }

            ui.undo?.let { entry ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${if (entry.restore) "Deleted" else "Logged"} ${Substance.fromId(entry.event.substance)?.formatAmount(entry.event.amount) ?: ""}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismissUndo) { Text("Dismiss") }
                        TextButton(onClick = onUndo) { Text("Undo") }
                    }
                }
            }
        }
    }

    when (val sheet = ui.sheet) {
        is Sheet.Amount -> {
            val card = ui.cards.firstOrNull { it.substance == sheet.substance }
            AmountSheet(
                substance = sheet.substance,
                initial = card?.patterns?.usualDose ?: card?.profile?.usualDose ?: sheet.substance.usualDose,
                onDismiss = { onOpenSheet(Sheet.None) },
                onLog = { amount ->
                    onLog(sheet.substance, amount, dev.rjm.dosething.model.DoseSource.CHOSEN)
                    onOpenSheet(Sheet.None)
                },
            )
        }

        is Sheet.Settings -> {
            val card = ui.cards.firstOrNull { it.substance == sheet.substance }
            if (card != null) {
                SettingsSheet(
                    profile = card.profile,
                    onSave = onSaveProfile,
                    onReset = { onResetProfile(sheet.substance) },
                    onDismiss = { onOpenSheet(Sheet.None) },
                )
            }
        }

        Sheet.None -> Unit
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun SubstanceCard(
    ui: SubstanceUi,
    now: Long,
    onLog: (Double) -> Unit,
    onDelete: (Substance, Long, Double, Long) -> Unit,
    onRoute: (Route) -> Unit,
    onDifferent: () -> Unit,
    onSettings: () -> Unit,
) {
    val accent = statusColor(ui.state.status)
    val last = ui.last
    val usual = ui.patterns.usualDose ?: ui.profile.usualDose

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(accent, RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        ui.substance.label,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(10.dp))
                    if (ui.substance == Substance.GBL) {
                        Text(
                            "dilute it",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        statusLabel(ui.state.status),
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(onClick = onSettings, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)) {
                        Text("⋯", style = MaterialTheme.typography.titleMedium)
                    }
                }

                if (ui.substance.routes.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ui.substance.routes.forEach { route ->
                            FilterChip(
                                selected = route == ui.profile.route,
                                onClick = { onRoute(route) },
                                label = { Text(route.label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }

                Text(
                    if (last != null) elapsedText(now, last.at) else "nothing logged",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )

                if (last != null) {
                    Text(
                        "${ui.substance.formatAmount(last.amount)} at ${clockTime(last.at)} · ${ui.profile.route.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (ui.patterns.learned) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ui.patterns.usualDose?.let {
                            Text(
                                "usual ${ui.substance.formatAmount(it)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ui.patterns.usualGapMin?.let { gap ->
                            Text(
                                "· every ${durationText(gap)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ui.patterns.gapDriftMin?.takeIf { it <= -5 }?.let {
                            Text(
                                "· creeping tighter",
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor(DoseStatus.OPEN),
                            )
                        }
                    }
                }

                if (ui.patterns.overUsual && last != null) {
                    Text(
                        "more than your usual ${ui.substance.formatAmount(usual)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor(DoseStatus.OPEN),
                        fontWeight = FontWeight.Bold,
                    )
                }

                CountdownLine(ui = ui, now = now, accent = accent)

                if (last != null && ui.state.hardLineAt != null) {
                    val span = (ui.state.hardLineAt - last.at).coerceAtLeast(1)
                    val fraction = ((now - last.at).toFloat() / span).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = accent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }

                if (ui.state.activeCount > 0) {
                    Text(
                        "${ui.substance.formatAmount(ui.state.activeAmount)} still active · ${ui.state.activeCount} dose${if (ui.state.activeCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = accent,
                    )
                }

                if (ui.state.stack.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ui.state.stack.forEach { entry ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.combinedClickable(
                                    onClick = {},
                                    onLongClick = { onDelete(ui.substance, entry.id, entry.amount, entry.at) },
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(
                                                if (entry.settled) MaterialTheme.colorScheme.onSurfaceVariant else accent,
                                                RoundedCornerShape(3.dp),
                                            ),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "${ui.substance.formatAmount(entry.amount)} · ${compactElapsed(entry.elapsedMin)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onLog(last?.amount ?: usual) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Same again", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onDifferent,
                        modifier = Modifier.weight(0.8f),
                    ) {
                        Text("Other…", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun CountdownLine(ui: SubstanceUi, now: Long, accent: Color) {
    val state = ui.state
    val text = when (state.status) {
        DoseStatus.CLEAR -> "no active dose"
        DoseStatus.WAITING -> "next in ${untilText(now, state.nextEligibleAt ?: now)} · ${clockTime(state.nextEligibleAt ?: now)}"
        DoseStatus.OPEN -> "may go now · window until ${clockTime(state.hardLineAt ?: now)}"
        DoseStatus.LATE -> "window closed at ${clockTime(state.hardLineAt ?: now)}"
        DoseStatus.STACKED -> "wait for it to land · earliest ${clockTime(state.nextEligibleAt ?: now)}"
    }
    Column {
        Text(text, style = MaterialTheme.typography.titleSmall, color = accent)
        Text(
            state.reason,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
