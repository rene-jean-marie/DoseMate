package dev.rjm.dosething.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import dev.rjm.dosething.log.PendingLog
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount
import dev.rjm.dosething.ui.theme.Panel
import dev.rjm.dosething.ui.theme.tabular

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClockScreen(
    ui: ClockUi,
    onLog: (Substance, Double, DoseSource) -> Unit,
    onDelete: (Substance, Long, Double, Long) -> Unit,
    onUndo: () -> Unit,
    onDismissUndo: () -> Unit,
    onCommitPending: () -> Unit,
    onCancelPending: () -> Unit,
    onRoute: (Substance, Route) -> Unit,
    onOpenSheet: (Sheet) -> Unit,
    onTogglePreset: (Substance, Double) -> Unit,
    onSaveProfile: (dev.rjm.dosething.model.Profile) -> Unit,
    onResetProfile: (Substance) -> Unit,
    onSeedDemo: () -> Unit,
    tagStatus: String?,
    onWriteTag: () -> Unit,
) {
    Scaffold(containerColor = Panel.Ground) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Header(
                    now = ui.now,
                    onLongClick = onSeedDemo,
                    onSpeak = { onOpenSheet(Sheet.Speech()) },
                )

                ui.cards.forEach { card ->
                    SubstancePanel(
                        ui = card,
                        now = ui.now,
                        presets = ui.presets[card.substance].orEmpty(),
                        onLog = { amount -> onLog(card.substance, amount, DoseSource.REPEAT) },
                        onPreset = { amount -> onLog(card.substance, amount, DoseSource.PRESET) },
                        onDelete = onDelete,
                        onRoute = { route -> onRoute(card.substance, route) },
                        onDifferent = { onOpenSheet(Sheet.Amount(card.substance)) },
                        onSettings = { onOpenSheet(Sheet.Settings(card.substance)) },
                    )
                }

                Spacer(Modifier.height(56.dp))
            }

            BottomBars(
                pending = ui.pending,
                undo = ui.undo,
                onCommitPending = onCommitPending,
                onCancelPending = onCancelPending,
                onUndo = onUndo,
                onDismissUndo = onDismissUndo,
                now = ui.now,
            )
        }
    }

    when (val sheet = ui.sheet) {
        is Sheet.Amount -> {
            val card = ui.cards.firstOrNull { it.substance == sheet.substance }
            AmountSheet(
                substance = sheet.substance,
                initial = sheet.seed ?: card?.patterns?.usualDose ?: card?.profile?.usualDose ?: sheet.substance.usualDose,
                onDismiss = { onOpenSheet(Sheet.None) },
                onLog = { amount ->
                    onLog(sheet.substance, amount, DoseSource.CHOSEN)
                    onOpenSheet(Sheet.None)
                },
            )
        }

        is Sheet.Settings -> {
            val card = ui.cards.firstOrNull { it.substance == sheet.substance }
            if (card != null) {
                SettingsSheet(
                    profile = card.profile,
                    presets = ui.presets[sheet.substance].orEmpty(),
                    onSave = onSaveProfile,
                    onReset = { onResetProfile(sheet.substance) },
                    onTogglePreset = { amount -> onTogglePreset(sheet.substance, amount) },
                    tagStatus = tagStatus,
                    onWriteTag = onWriteTag,
                    onDismiss = { onOpenSheet(Sheet.None) },
                )
            }
        }

        is Sheet.Speech -> SpeechSheet(
            initialSubstance = sheet.substance,
            lastAmounts = ui.cards.associate { it.substance to (it.last?.amount ?: it.profile.usualDose) },
            onDismiss = { onOpenSheet(Sheet.None) },
            onLog = { substance, amount, repeat ->
                onLog(substance, amount, if (repeat) DoseSource.REPEAT else DoseSource.SPEECH)
                onOpenSheet(Sheet.None)
            },
        )

        Sheet.None -> Unit
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Header(now: Long, onLongClick: () -> Unit, onSpeak: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "DOSEMATE",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Medium,
                    color = Panel.Ink,
                    modifier = Modifier.combinedClickable(onClick = {}, onLongClick = onLongClick),
                )
                Text(
                    "last dose · window",
                    style = MaterialTheme.typography.labelSmall,
                    color = Panel.Dim,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    clockTime(now),
                    style = MaterialTheme.typography.titleMedium,
                    color = Panel.Dim,
                )
                Spacer(Modifier.height(2.dp))
                MiniAction(label = "◉ SPEAK", onClick = onSpeak)
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Panel.Hairline))
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun SubstancePanel(
    ui: SubstanceUi,
    now: Long,
    presets: List<Double>,
    onLog: (Double) -> Unit,
    onPreset: (Double) -> Unit,
    onDelete: (Substance, Long, Double, Long) -> Unit,
    onRoute: (Route) -> Unit,
    onDifferent: () -> Unit,
    onSettings: () -> Unit,
) {
    val accent = statusColor(ui.state.status)
    val last = ui.last
    val usual = ui.patterns.usualDose ?: ui.profile.usualDose
    val logAmount = last?.amount ?: usual

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Panel.Hairline, RoundedCornerShape(4.dp))
            .background(Panel.Panel, RoundedCornerShape(4.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                ui.substance.label.uppercase(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = Panel.Ink,
            )
            if (ui.substance == Substance.GBL) {
                Spacer(Modifier.width(8.dp))
                Text("dilute it", style = MaterialTheme.typography.labelSmall, color = Panel.Dim)
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(accent),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                statusLabel(ui.state.status).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = accent,
            )
            Spacer(Modifier.width(4.dp))
            MiniAction(label = "⋯", onClick = onSettings, compact = true)
        }

        if (ui.substance.routes.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ui.substance.routes.forEach { route ->
                    OutlineTag(
                        text = route.label,
                        active = route == ui.profile.route,
                        onClick = { onRoute(route) },
                    )
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Dial(
                status = ui.state.status,
                window = ui.profile.window,
                elapsedMin = last?.let { ((now - it.at).coerceAtLeast(0)) / 60_000 },
                nextEligibleAt = ui.state.nextEligibleAt,
                now = now,
                diameter = 186,
            )
        }

        LogButton(
            label = "LOG ${ui.substance.formatAmount(logAmount).uppercase()}",
            onClick = { onLog(logAmount) },
        )

        // Numbers only: the button above names the unit, so five chips fit one row.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.forEach { amount ->
                OutlineTag(
                    text = if (ui.substance.decimals == 1) "%.1f".format(amount) else "%.2f".format(amount),
                    active = false,
                    onClick = { onPreset(amount) },
                    modifier = Modifier.weight(1f),
                )
            }
            OutlineTag(
                text = "⋯",
                active = false,
                onClick = onDifferent,
                modifier = Modifier.weight(0.5f),
            )
        }

        Text(
            if (last != null) {
                "${ui.substance.formatAmount(last.amount)} at ${clockTime(last.at)} · ${ui.profile.route.label}"
            } else {
                "nothing logged"
            },
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = Panel.Ink,
        )
        Text(
            "${ui.profile.window.min}–${ui.profile.window.max} min window" +
                if (ui.state.activeCount > 0) {
                    " · ${ui.substance.formatAmount(ui.state.activeAmount)} active across ${ui.state.activeCount}"
                } else {
                    ""
                },
            style = MaterialTheme.typography.labelSmall,
            color = if (ui.state.activeCount > 0) accent else Panel.Dim,
        )

        Text(
            reasonLine(ui, now),
            style = MaterialTheme.typography.labelSmall,
            color = Panel.Dim,
        )

        if (ui.patterns.learned) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ui.patterns.usualDose?.let {
                    Text(
                        "usual ${ui.substance.formatAmount(it)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Panel.Dim,
                    )
                }
                ui.patterns.usualGapMin?.let { gap ->
                    Text(
                        "every ${durationText(gap)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Panel.Dim,
                    )
                }
                ui.patterns.gapDriftMin?.takeIf { it <= -5 }?.let {
                    Text(
                        "creeping tighter",
                        style = MaterialTheme.typography.labelSmall,
                        color = Panel.Amber,
                    )
                }
                if (ui.patterns.overUsual) {
                    Text(
                        "over usual ${ui.substance.formatAmount(usual)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Panel.Amber,
                    )
                }
            }
        }

        if (ui.state.stack.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ui.state.stack.forEach { entry ->
                    Surface(
                        color = Panel.Well,
                        shape = RoundedCornerShape(3.dp),
                        modifier = Modifier.combinedClickable(
                            onClick = {},
                            onLongClick = { onDelete(ui.substance, entry.id, entry.amount, entry.at) },
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .background(if (entry.settled) Panel.Dim else accent),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "${ui.substance.formatAmount(entry.amount)} · ${compactElapsed(entry.elapsedMin)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Panel.Ink,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (last != null && ui.state.hardLineAt != null) {
            val span = (ui.state.hardLineAt - last.at).coerceAtLeast(1)
            val fraction = ((now - last.at).toFloat() / span).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = accent,
                trackColor = Panel.Hairline,
            )
        }

    }
}

private fun reasonLine(ui: SubstanceUi, now: Long): String {
    val state = ui.state
    return when (state.status) {
        DoseStatus.CLEAR -> "nothing active"
        DoseStatus.WAITING -> "wait · may go at ${clockTime(state.nextEligibleAt ?: now)} · ${untilText(now, state.nextEligibleAt ?: now)}"
        DoseStatus.OPEN -> "window open until ${clockTime(state.hardLineAt ?: now)}"
        DoseStatus.LATE -> "window closed at ${clockTime(state.hardLineAt ?: now)} · ${state.reason}"
        DoseStatus.STACKED -> state.reason
    }
}

@Composable
private fun LogButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Panel.Green,
        contentColor = Panel.Ground,
        shape = RoundedCornerShape(3.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = MaterialTheme.typography.titleMedium.letterSpacing,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OutlineTag(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .heightIn(min = 38.dp)
            .border(1.dp, if (active) Panel.Ink else Panel.Hairline, shape)
            .background(if (active) Panel.Ink else Color.Transparent, shape)
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) Panel.Ground else Panel.Dim,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiniAction(label: String, onClick: () -> Unit, compact: Boolean = false) {
    Box(
        modifier = Modifier
            .heightIn(min = if (compact) 32.dp else 40.dp)
            .border(1.dp, Panel.Hairline, RoundedCornerShape(3.dp))
            .combinedClickable(onClick = onClick)
            .padding(horizontal = if (compact) 8.dp else 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Panel.Dim)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoxScope.BottomBars(
    pending: PendingLog?,
    undo: dev.rjm.dosething.UndoEntry?,
    onCommitPending: () -> Unit,
    onCancelPending: () -> Unit,
    onUndo: () -> Unit,
    onDismissUndo: () -> Unit,
    now: Long,
) {
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (pending != null) {
            Surface(color = Panel.Well, shape = RoundedCornerShape(3.dp)) {
                Column {
                    LinearProgressIndicator(
                        progress = { pending.fraction },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = Panel.Green,
                        trackColor = Panel.Hairline,
                    )
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "LOGGED ${
                                pending.request.substance.formatAmount(pending.request.amount).uppercase()
                            } — ${pending.secondsLeft}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Panel.Ink,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .combinedClickable(onClick = onCommitPending)
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("LOG NOW", style = MaterialTheme.typography.labelSmall, color = Panel.Dim) }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .combinedClickable(onClick = onCancelPending)
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("UNDO", style = MaterialTheme.typography.labelSmall, color = Panel.Green) }
                    }
                }
            }
        } else if (undo != null) {
            Surface(color = Panel.Well, shape = RoundedCornerShape(3.dp)) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${if (undo.restore) "DELETED" else "LOGGED"} ${
                            undo.event.substance?.let { Substance.fromId(it) }?.formatAmount(undo.event.amount).orEmpty()
                        }",
                        style = MaterialTheme.typography.labelMedium,
                        color = Panel.Ink,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .combinedClickable(onClick = onDismissUndo)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("DISMISS", style = MaterialTheme.typography.labelSmall, color = Panel.Dim) }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .combinedClickable(onClick = onUndo)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("UNDO", style = MaterialTheme.typography.labelSmall, color = Panel.Green) }
                }
            }
        }
    }
}
