package dev.rjm.dosething.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount
import kotlin.math.roundToLong

/** Amount picker: defaults to the usual dose, steps by the substance granularity, never types. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmountSheet(
    substance: Substance,
    initial: Double,
    onDismiss: () -> Unit,
    onLog: (Double) -> Unit,
) {
    var amount by remember { mutableDoubleStateOf(initial) }

    fun nudge(direction: Int) {
        amount = ((amount / substance.step).roundToLong() + direction)
            .coerceAtLeast(1)
            .toDouble() * substance.step
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("${substance.label} amount", style = MaterialTheme.typography.titleMedium)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                FilledTonalIconButton(onClick = { nudge(-1) }) {
                    Text("−", style = MaterialTheme.typography.headlineMedium)
                }
                Text(
                    substance.formatAmount(amount),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                )
                FilledTonalIconButton(onClick = { nudge(1) }) {
                    Text("+", style = MaterialTheme.typography.headlineMedium)
                }
            }

            Text(
                "your usual is ${substance.formatAmount(substance.usualDose)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = { onLog(amount) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                Text("Log ${substance.formatAmount(amount)}")
            }

            Text(
                "tap − / + or log as is",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
