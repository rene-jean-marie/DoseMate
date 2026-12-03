package dev.rjm.dosething.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rjm.dosething.model.Profile
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.formatAmount
import kotlin.math.roundToInt

/**
 * The window is the user's own number, so it lives here: amber and red are set independently,
 * in five-minute steps, and the usual dose only changes the default the dial opens at.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    profile: Profile,
    onSave: (Profile) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val substance = profile.substance
    var usual by remember(profile) { mutableDoubleStateOf(profile.usualDose) }
    var min by remember(profile) { mutableIntStateOf(profile.window.min) }
    var max by remember(profile) { mutableIntStateOf(profile.window.max) }
    var route by remember(profile) { mutableStateOf(profile.route) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("${substance.label} settings", style = MaterialTheme.typography.titleMedium)

            Text("usual dose", style = MaterialTheme.typography.labelMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TextButton(onClick = { usual = (usual - substance.step).coerceAtLeast(substance.step) }) {
                    Text("−", style = MaterialTheme.typography.titleLarge)
                }
                Text(
                    substance.formatAmount(usual),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = { usual += substance.step }) {
                    Text("+", style = MaterialTheme.typography.titleLarge)
                }
            }

            Text("window · amber at $min min", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = min.toFloat(),
                onValueChange = { value ->
                    // Drag the amber line and the red one keeps its distance.
                    val width = max - min
                    min = value.roundToInt()
                    max = (min + width).coerceIn(min + 5, 240)
                },
                valueRange = 15f..180f,
                steps = 32,
            )

            Text("hard line · red at $max min", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = max.toFloat(),
                onValueChange = { value -> max = maxOf(value.roundToInt(), min + 5) },
                valueRange = 20f..240f,
                steps = 43,
            )

            if (substance.routes.size > 1) {
                Text("default route", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    substance.routes.forEach { option ->
                        FilterChip(
                            selected = option == route,
                            onClick = { route = option },
                            label = { Text(option.label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(onClick = onReset) { Text("Reset") }
                Button(
                    onClick = {
                        onSave(
                            profile.copy(
                                usualDose = usual,
                                window = dev.rjm.dosething.model.Window(min, max),
                                route = route,
                            ),
                        )
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Save") }
            }

            Text(
                "the clock learns from your history; these are the numbers it starts from",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
