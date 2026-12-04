package dev.rjm.dosething.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rjm.dosething.model.Profile
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount
import dev.rjm.dosething.ui.theme.Panel
import kotlin.math.roundToInt

/**
 * The window is the user's own number, so it lives here: amber and red are set independently,
 * in five-minute steps. Presets are kept beside it, because "the amounts I actually take" is the
 * same kind of fact as "my window".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    profile: Profile,
    presets: List<Double>,
    onSave: (Profile) -> Unit,
    onReset: () -> Unit,
    onTogglePreset: (Double) -> Unit,
    tagStatus: String?,
    onWriteTag: () -> Unit,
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
        containerColor = Panel.Panel,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
        dragHandle = { Box(Modifier.padding(vertical = 10.dp).size(38.dp, 1.dp).background(Panel.Hairline)) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "${substance.label.uppercase()} · SETTINGS",
                style = MaterialTheme.typography.labelMedium,
                color = Panel.Dim,
            )

            Text("USUAL DOSE", style = MaterialTheme.typography.labelSmall, color = Panel.Dim)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StepAdjust("−") { usual = (usual - substance.step).coerceAtLeast(substance.step) }
                Text(
                    substance.formatAmount(usual),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                StepAdjust("+") { usual += substance.step }
            }

            PresetsEditor(
                substance = substance,
                presets = presets,
                current = usual,
                onToggle = onTogglePreset,
            )

            Text("WINDOW · AMBER AT $min MIN", style = MaterialTheme.typography.labelSmall, color = Panel.Dim)
            Slider(
                value = min.toFloat(),
                onValueChange = { value ->
                    val width = max - min
                    min = value.roundToInt()
                    max = (min + width).coerceIn(min + 5, 240)
                },
                valueRange = 15f..180f,
                steps = 32,
                colors = SliderDefaults.colors(
                    thumbColor = Panel.Amber,
                    activeTrackColor = Panel.Amber,
                    inactiveTrackColor = Panel.Hairline,
                    activeTickColor = Panel.Ground,
                    inactiveTickColor = Panel.Hairline,
                ),
            )

            Text("HARD LINE · RED AT $max MIN", style = MaterialTheme.typography.labelSmall, color = Panel.Dim)
            Slider(
                value = max.toFloat(),
                onValueChange = { value -> max = maxOf(value.roundToInt(), min + 5) },
                valueRange = 20f..240f,
                steps = 43,
                colors = SliderDefaults.colors(
                    thumbColor = Panel.Red,
                    activeTrackColor = Panel.Red,
                    inactiveTrackColor = Panel.Hairline,
                    activeTickColor = Panel.Ground,
                    inactiveTickColor = Panel.Hairline,
                ),
            )

            if (substance.routes.size > 1) {
                Text("DEFAULT ROUTE", style = MaterialTheme.typography.labelSmall, color = Panel.Dim)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    substance.routes.forEach { option ->
                        Tag(
                            text = option.label,
                            active = option == route,
                            onClick = { route = option },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tag(
                    text = "RESET",
                    active = false,
                    onClick = onReset,
                    modifier = Modifier.heightIn(min = 52.dp),
                )
                Surface(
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
                    color = Panel.Ink,
                    contentColor = Panel.Ground,
                    shape = RoundedCornerShape(3.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                        Text("SAVE", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Text(
                "TAG",
                style = MaterialTheme.typography.labelSmall,
                color = Panel.Dim,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag(
                    text = if (tagStatus == null) "WRITE TAG" else "STOP",
                    active = tagStatus != null,
                    onClick = onWriteTag,
                    modifier = Modifier.heightIn(min = 40.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    tagStatus ?: "one tap logs this amount · needs NFC",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (tagStatus == null) Panel.Dim else Panel.Cyan,
                )
            }

            Text(
                "the clock learns from your history; these are the numbers it starts from",
                style = MaterialTheme.typography.labelSmall,
                color = Panel.Dim,
            )
        }
    }
}

@Composable
private fun PresetsEditor(
    substance: Substance,
    presets: List<Double>,
    current: Double,
    onToggle: (Double) -> Unit,
) {
    val rounded = ((current / substance.step).roundToInt() * substance.step)
    val present = presets.any { kotlin.math.abs(it - rounded) < substance.step / 2 }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("PRESET CHIPS · UP TO 4", style = MaterialTheme.typography.labelSmall, color = Panel.Dim)
        Spacer(Modifier.weight(1f))
        Text(
            if (present) "remove current" else "add current",
            style = MaterialTheme.typography.labelSmall,
            color = if (present) Panel.Red else Panel.Cyan,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        presets.forEach { amount ->
            Tag(
                text = "${substance.formatAmount(amount)} ×",
                active = false,
                onClick = { onToggle(amount) },
                modifier = Modifier.weight(1f),
            )
        }
        Tag(
            text = if (present) "− ${substance.formatAmount(rounded)}" else "+ ${substance.formatAmount(rounded)}",
            active = present,
            onClick = { onToggle(rounded) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StepAdjust(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Panel.Well,
        contentColor = Panel.Ink,
        shape = RoundedCornerShape(3.dp),
        modifier = Modifier.size(46.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun Tag(text: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .heightIn(min = 40.dp)
            .border(1.dp, if (active) Panel.Ink else Panel.Hairline, shape)
            .background(if (active) Panel.Ink else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) Panel.Ground else Panel.Dim,
            maxLines = 1,
        )
    }
}


