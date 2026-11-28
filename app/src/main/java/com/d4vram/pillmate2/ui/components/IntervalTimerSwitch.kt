package com.d4vram.pillmate2.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.draw.scale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.d4vram.pillmate2.R
import com.d4vram.pillmate2.data.MedicationRepository
import com.d4vram.pillmate2.model.Medication
import kotlinx.coroutines.launch

/**
 * Compact on/off switch for a medication's interval reminder timer.
 * Renders nothing for medications that have no interval configured.
 */
@Composable
fun IntervalTimerSwitch(
    medication: Medication,
    repository: MedicationRepository,
    modifier: Modifier = Modifier
) {
    if (medication.intervalMinutes == null) return
    val scope = rememberCoroutineScope()
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.interval_switch_label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(4.dp))
        Switch(
            checked = medication.intervalEnabled,
            onCheckedChange = { on -> scope.launch { repository.setIntervalEnabled(medication.id, on) } },
            modifier = Modifier.scale(0.75f)
        )
    }
}
