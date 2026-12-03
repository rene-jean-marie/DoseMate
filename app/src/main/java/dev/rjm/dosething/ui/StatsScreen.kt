package dev.rjm.dosething.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rjm.dosething.ClockUi
import dev.rjm.dosething.SubstanceUi
import dev.rjm.dosething.clock.DoseStatus
import dev.rjm.dosething.history.StatsEngine
import dev.rjm.dosething.model.formatAmount
import dev.rjm.dosething.ui.charts.AmountScatter
import dev.rjm.dosething.ui.charts.DepthHistogram
import dev.rjm.dosething.ui.charts.DoseHourHeatmap
import dev.rjm.dosething.ui.charts.RecoveryBars
import dev.rjm.dosething.ui.charts.SessionBars
import dev.rjm.dosething.ui.charts.StartDriftScatter
import dev.rjm.dosething.ui.charts.WeeklyGapLine

/** Across sessions: whether the shape of the habit is changing. */
@Composable
fun StatsScreen(ui: ClockUi) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text("Stats", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "distributions, not averages · sessions are the unit",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        ui.cards.forEach { card ->
            val stats = ui.stats[card.substance] ?: return@forEach
            Spacer(Modifier.height(18.dp))
            HorizontalDivider()
            Text(
                card.substance.label,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 8.dp),
            )

            if (stats.sessions.isEmpty()) {
                Text(
                    "no sessions yet",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@forEach
            }

            ComplianceLine(card, stats)
            Spacer(Modifier.height(14.dp))
            DepthHistogram(stats.depth, statusColor(DoseStatus.STACKED))
            Spacer(Modifier.height(18.dp))
            SessionBars(
                stats = stats.sessions,
                accent = MaterialTheme.colorScheme.primary,
                nightColor = statusColor(DoseStatus.OPEN),
                formatTotal = { card.substance.formatAmount(it) },
            )
            Spacer(Modifier.height(18.dp))
            WeeklyGapLine(StatsEngine.weeklyMedianGap(ui.sessions[card.substance].orEmpty(), ui.now), MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(18.dp))
            DoseHourHeatmap(StatsEngine.hourHeatmap(ui.sessions[card.substance].orEmpty()), MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(18.dp))
            StartDriftScatter(StatsEngine.startDrift(ui.sessions[card.substance].orEmpty()), MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(18.dp))
            AmountScatter(stats.amounts, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(18.dp))
            RecoveryBars(stats.recovery, MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun ComplianceLine(card: SubstanceUi, stats: dev.rjm.dosething.StatsUi) {
    val total = stats.compliance.total
    if (total == 0) {
        Text(
            "no gaps yet",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val early = stats.compliance.early * 100 / total
    val inBand = stats.compliance.inBand * 100 / total
    val late = stats.compliance.late * 100 / total
    Text(
        "$inBand% inside the ${card.profile.window.min}–${card.profile.window.max} min window · " +
            "$early% early · $late% late",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        if (stats.nightSessions > 0) "${stats.nightSessions} session${if (stats.nightSessions == 1) "" else "s"} ran past 02:00"
        else "none past 02:00",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
