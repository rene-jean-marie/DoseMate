package dev.rjm.dosething.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.rjm.dosething.DoseThingApp
import dev.rjm.dosething.clock.ClockEngine
import dev.rjm.dosething.clock.DoseStatus
import dev.rjm.dosething.data.toDose
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.defaults
import dev.rjm.dosething.model.formatAmount
import dev.rjm.dosething.notify.ClockService
import dev.rjm.dosething.ui.clockTime
import dev.rjm.dosething.ui.untilText
import kotlinx.coroutines.flow.first

/**
 * 4x1 widget: the GBL countdown, tappable to log the last amount again.
 *
 * Kept to GBL on purpose — the widget is for the substance with a closing window.
 */
class DoseWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as? DoseThingApp
        val snapshot = app?.let { load(it) } ?: Snapshot(null, null, DoseStatus.CLEAR, null, null)

        provideContent {
            val statusColor = when (snapshot.status) {
                DoseStatus.CLEAR -> Color(0xFF3DDC84)
                DoseStatus.WAITING -> Color(0xFF4FB3BF)
                DoseStatus.OPEN -> Color(0xFFE9B949)
                DoseStatus.LATE -> Color(0xFFE2654F)
                DoseStatus.STACKED -> Color(0xFF9C7BE0)
            }
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(Color(0xFF16191C))
                    .padding(10.dp)
                    .clickable(actionRunCallback<LogSameAction>()),
            ) {
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    Text(
                        snapshot.headline(),
                        style = TextStyle(
                            color = ColorProvider(Color(0xFFE8ECEE)),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    Text(
                        statusLabel(snapshot.status),
                        style = TextStyle(color = ColorProvider(statusColor), fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
                Text(
                    snapshot.detail(),
                    style = TextStyle(color = ColorProvider(Color(0xFFA9B4BA)), fontSize = 12.sp),
                    maxLines = 1,
                )
            }
        }
    }

    private data class Snapshot(
        val lastAt: Long?,
        val amount: Double?,
        val status: DoseStatus,
        val nextAt: Long?,
        val hardAt: Long?,
    ) {
        fun headline(): String {
            val at = lastAt ?: return "GBL · tap to log"
            val minutes = (System.currentTimeMillis() - at) / 60_000
            if (minutes < 1) return "GBL · just now"
            val hours = minutes / 60
            val rest = minutes % 60
            val amount = amount?.let { Substance.GBL.formatAmount(it) } ?: ""
            return if (hours > 0) "GBL · ${hours}h ${rest}m · $amount" else "GBL · ${minutes}m · $amount"
        }

        fun detail(): String {
            if (lastAt == null) return "tap to log ${Substance.GBL.formatAmount(Substance.GBL.usualDose)}"
            val now = System.currentTimeMillis()
            return when (status) {
                DoseStatus.CLEAR -> "tap to log again"
                DoseStatus.WAITING -> nextAt?.let { "next ${clockTime(it)} · ${untilText(now, it)}" } ?: "waiting"
                DoseStatus.OPEN -> "may go now"
                DoseStatus.LATE -> hardAt?.let { "window closed ${clockTime(it)}" } ?: "past window"
                DoseStatus.STACKED -> nextAt?.let { "still climbing · ${untilText(now, it)}" } ?: "still climbing"
            }
        }
    }

    private suspend fun load(app: DoseThingApp): Snapshot {
        val substance = Substance.GBL
        val profile = app.container.profiles.observe().first()[substance] ?: substance.defaults()
        val recent = app.container.repository.observeAll().first()
        val own = recent.filter { it.substance == substance.name }
        val state = ClockEngine.evaluate(System.currentTimeMillis(), profile, own.map { it.toDose() })
        return Snapshot(own.firstOrNull()?.at, own.firstOrNull()?.amount, state.status, state.nextEligibleAt, state.hardLineAt)
    }

    private fun statusLabel(status: DoseStatus) = when (status) {
        DoseStatus.CLEAR -> "clear"
        DoseStatus.WAITING -> "waiting"
        DoseStatus.OPEN -> "open"
        DoseStatus.LATE -> "past window"
        DoseStatus.STACKED -> "stacked"
    }

    companion object {
        suspend fun refresh(context: Context) {
            DoseWidget().updateAll(context)
        }
    }
}

class DoseWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DoseWidget()
}

/** Widget tap: repeat the last GBL amount, or the usual dose if there is none. */
class LogSameAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as? DoseThingApp ?: return
        val substance = Substance.GBL
        val last = app.container.repository.latestFor(substance)
        app.container.repository.log(substance, last?.amount ?: substance.usualDose, Route.ORAL_DILUTED, source = DoseSource.WIDGET)
        DoseWidget.refresh(context)
        ClockService.nudge(context)
    }
}

@Suppress("unused")
private val unusedWidgetKeys = listOf(stringPreferencesKey("unused"))
