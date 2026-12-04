package dev.rjm.dosething.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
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
import dev.rjm.dosething.ui.theme.Panel
import kotlin.math.roundToLong

/** Amount picker: opens at the seeded or usual dose, steps by granularity, never types. */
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
        containerColor = Panel.Panel,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
        dragHandle = { Box(Modifier.padding(vertical = 10.dp).size(38.dp, 1.dp).background(Panel.Hairline)) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "${substance.label.uppercase()} · AMOUNT",
                style = MaterialTheme.typography.labelMedium,
                color = Panel.Dim,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                StepButton("−") { nudge(-1) }
                Text(
                    substance.formatAmount(amount),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Medium,
                    color = Panel.Ink,
                    modifier = Modifier.weight(1f),
                )
                StepButton("+") { nudge(1) }
            }

            Text(
                "usual ${substance.formatAmount(substance.usualDose)} · step ${substance.formatAmount(substance.step)}",
                style = MaterialTheme.typography.labelSmall,
                color = Panel.Dim,
            )

            Surface(
                onClick = { onLog(amount) },
                color = Panel.Green,
                contentColor = Panel.Ground,
                shape = RoundedCornerShape(3.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "LOG ${substance.formatAmount(amount).uppercase()}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Panel.Well,
        contentColor = Panel.Ink,
        shape = RoundedCornerShape(3.dp),
        modifier = Modifier.size(54.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

/** Thin hairline divider used between sheet sections. */
@Composable
fun Hairline() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .heightIn(min = 1.dp)
            .size(1.dp, 1.dp)
            .background(Panel.Hairline),
    )
}

@Suppress("unused")
private val unusedBorder = Modifier.border(1.dp, Panel.Hairline)
