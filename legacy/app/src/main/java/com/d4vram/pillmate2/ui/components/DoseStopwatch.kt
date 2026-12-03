package com.d4vram.pillmate2.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.d4vram.pillmate2.R
import com.d4vram.pillmate2.model.HistoryEntry
import com.d4vram.pillmate2.model.Medication
import com.d4vram.pillmate2.utils.DoseRef
import com.d4vram.pillmate2.utils.IntervalTimer
import java.time.ZoneId
import kotlinx.coroutines.delay

/** Doses of one medication as [DoseRef]s, for the interval timer math. */
internal fun List<HistoryEntry>.doseRefs(medicationId: String): List<DoseRef> =
    filter { it.medicationId == medicationId }.map { it.toDoseRef() }

internal fun HistoryEntry.toDoseRef() = DoseRef(
    entryId = id,
    atMillis = timestamp.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
    quantity = quantity
)

/** Pre-fill amount for the dose dialogs: last amount for interval medications, 1 otherwise. */
internal fun List<HistoryEntry>.defaultQuantityFor(medication: Medication): Double =
    IntervalTimer.defaultQuantity(medication.intervalEnabled, doseRefs(medication.id))

/**
 * Time since the last dose, ticking every second. Shows " · <x> over" once the interval is exceeded.
 * Uses neutral colours: being over the interval is information, not an error.
 */
@Composable
fun DoseStopwatch(lastDoseMillis: Long?, intervalMinutes: Int, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    if (lastDoseMillis == null) {
        Text(
            text = stringResource(R.string.interval_waiting_first_dose),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = modifier
        )
        return
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lastDoseMillis) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val elapsed = (now - lastDoseMillis).coerceAtLeast(0L)
    val intervalMillis = intervalMinutes * 60_000L
    val over = elapsed - intervalMillis
    Row(modifier = modifier) {
        Text(
            text = buildString {
                append(IntervalTimer.formatDuration(elapsed))
                if (over > 0) append(" · ").append(stringResource(R.string.interval_over, IntervalTimer.formatDuration(over)))
            },
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

/** Stopwatch for [medication], or nothing when its interval timer is off. */
@Composable
internal fun MedicationStopwatch(medication: Medication, history: List<HistoryEntry>, modifier: Modifier = Modifier) {
    val minutes = medication.intervalMinutes
    if (!medication.intervalEnabled || minutes == null) return
    val last = remember(medication.id, medication.intervalStartedAt, history) {
        IntervalTimer.latestDoseAt(history.doseRefs(medication.id), medication.intervalStartedAt)?.atMillis
    }
    DoseStopwatch(last, minutes, modifier)
}

/**
 * Exact gap to the previous dose for each history entry of medications that use the interval timer,
 * shown when that gap is at most [IntervalTimer.MAX_SHOWN_GAP_MS]. Computed from the full history so
 * filtered lists keep true gaps.
 */
internal fun gapsByEntry(history: List<HistoryEntry>, medications: List<Medication>): Map<String, Long> {
    val withInterval = medications.filter { it.intervalMinutes != null }.map { it.id }.toSet()
    if (withInterval.isEmpty()) return emptyMap()
    return history.filter { it.medicationId in withInterval }
        .groupBy { it.medicationId }
        .flatMap { (_, entries) ->
            IntervalTimer.gapsSincePrevious(entries.map { it.toDoseRef() }, IntervalTimer.MAX_SHOWN_GAP_MS).entries
        }
        .associate { it.key to it.value }
}
