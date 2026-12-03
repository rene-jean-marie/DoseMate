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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rjm.dosething.ImportState
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount

/**
 * Crossover screen. Nothing is written until the numbers and the mapping have been seen, and
 * an unmapped name is skipped rather than guessed at.
 */
@Composable
fun ImportScreen(
    state: ImportState,
    doseCount: Int,
    onPickFile: () -> Unit,
    onMap: (String, Substance?) -> Unit,
    onCommit: () -> Unit,
    onExport: () -> Unit,
    onReset: () -> Unit,
    onClearAll: (Boolean) -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text("Import and export", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "read an old PillMate CSV or one of this app's own exports",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(16.dp))
        Button(onClick = onPickFile, modifier = Modifier.fillMaxWidth()) { Text("Choose CSV file") }
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Export everything to CSV") }
        Spacer(Modifier.height(18.dp))

        when (state) {
            ImportState.Idle -> Text(
                "nothing chosen yet",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            is ImportState.Failed -> Text(
                state.message,
                style = MaterialTheme.typography.bodyMedium,
                color = statusColor(dev.rjm.dosething.clock.DoseStatus.LATE),
            )

            is ImportState.Done -> {
                Text(
                    "imported ${state.imported} dose${if (state.imported == 1) "" else "s"}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = statusColor(dev.rjm.dosething.clock.DoseStatus.CLEAR),
                )
                if (state.skipped > 0) {
                    Text(
                        "${state.skipped} skipped",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "imports are additive · importing the same file twice doubles it",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onReset) { Text("Import another file") }
            }

            is ImportState.Review -> {
                val parsed = state.parsed
                val accepted = state.mapping.countFor(parsed.doses)
                Text(
                    "${parsed.doses.size} rows · ${parsed.names.size} names",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                parsed.range?.let { (from, to) ->
                    Text(
                        "${clockTime(from)} ${dayLabel(from)} → ${clockTime(to)} ${dayLabel(to)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (parsed.skippedRows > 0) {
                    Text(
                        "${parsed.skippedRows} unreadable rows skipped",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor(dev.rjm.dosething.clock.DoseStatus.OPEN),
                    )
                }

                Spacer(Modifier.height(14.dp))
                Text("which substance is each name?", style = MaterialTheme.typography.labelMedium)

                parsed.names.forEach { name ->
                    val chosen = state.mapping.byName[name]
                    val count = parsed.doses.count { it.name == name }
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(
                            "$name · $count row${if (count == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Substance.ordered().forEach { substance ->
                                FilterChip(
                                    selected = chosen == substance,
                                    onClick = { onMap(name, substance) },
                                    label = { Text(substance.label, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                            AssistChip(
                                onClick = { onMap(name, null) },
                                label = { Text("skip", style = MaterialTheme.typography.labelSmall) },
                                enabled = true,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onCommit,
                    enabled = accepted > 0,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (accepted > 0) "Import $accepted doses" else "Map something first")
                }
                Text(
                    "amounts are kept as they are · routes fall back to each substance's default",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(28.dp))
        HorizontalDivider()
        Spacer(Modifier.height(14.dp))
        Text("Clear", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "$doseCount dose${if (doseCount == 1) "" else "s"} in the database",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { confirming = true },
            enabled = doseCount > 0,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Delete all doses")
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Delete all $doseCount doses?") },
            text = {
                Text(
                    "Sessions, patterns and stats are derived from the doses, so they go too. " +
                        "Your window and usual dose stay. Export first if you want a copy.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onClearAll(false)
                }) { Text("Delete doses") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        confirming = false
                        onClearAll(true)
                    }) { Text("Delete and reset settings") }
                    TextButton(onClick = { confirming = false }) { Text("Cancel") }
                }
            },
        )
    }
}

@Suppress("unused")
private fun sampleLine(substance: Substance) = substance.formatAmount(substance.usualDose)
