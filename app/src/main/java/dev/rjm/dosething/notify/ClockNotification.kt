package dev.rjm.dosething.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dev.rjm.dosething.MainActivity
import dev.rjm.dosething.R
import dev.rjm.dosething.clock.ClockState
import dev.rjm.dosething.clock.DoseStatus
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount
import dev.rjm.dosething.ui.clockTime

/**
 * The always-on countdown notification. One notification, both substances, one-tap log per
 * substance, and an explicit amount action that opens the sheet pre-filled at the last amount.
 *
 * The whole thing is `VISIBILITY_PUBLIC` so its actions stay usable from the lock screen: the
 * content tap opens the app, and the last action is a full-width "Log last" for the substance
 * with the freshest dose.
 */
object ClockNotification {

    private const val CHANNEL_ID = "clock2"
    const val NOTIFICATION_ID = 1

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        // Default importance so it sits in the main list rather than the collapsed silent
        // section; silent so the 15s refresh never makes a noise.
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Dose clock",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Last dose and time until the next one is fine"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun build(
        context: Context,
        rows: List<Row>,
        openSubstance: Substance? = null,
        lastAny: Pair<Substance, Double?>? = null,
    ): Notification {
        val oldest = rows.mapNotNull { it.lastAt }.minOrNull()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_clock)
            .setContentIntent(openIntent(context, openSubstance))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(oldest != null && rows.any { it.status != DoseStatus.CLEAR })

        if (oldest != null && rows.any { it.status != DoseStatus.CLEAR }) {
            builder.setWhen(oldest).setUsesChronometer(true).setChronometerCountDown(false)
        }

        // Three actions is what stays reachable on a lock screen: one "Again" per substance,
        // then a single amount sheet for the freshest dose.
        rows.forEach { row ->
            if (row.lastAt != null) {
                val amount = row.lastAmount ?: row.substance.usualDose
                builder.addAction(
                    0,
                    "Again ${row.substance.formatAmount(amount)}",
                    logIntent(context, row.substance, amount, ACTION_AGAIN, row.substance.ordinal),
                )
            }
        }

        lastAny?.let { (substance, amount) ->
            builder.addAction(
                0,
                "Amount…",
                amountIntent(context, substance, amount ?: substance.usualDose),
            )
        }

        val title = rows.joinToString(" · ") { "${it.substance.label} ${it.headline}" }
        val body = rows.joinToString("\n") { "${it.substance.label}: ${it.detail}" }

        return builder
            .setContentTitle(title)
            .setContentText(rows.firstOrNull()?.detail ?: "Nothing active")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .build()
    }

    data class Row(
        val substance: Substance,
        val status: DoseStatus,
        val headline: String,
        val detail: String,
        val lastAt: Long?,
        val lastAmount: Double?,
    )

    fun row(substance: Substance, state: ClockState, lastAt: Long?, lastAmount: Double?): Row {
        val headline = when (lastAt) {
            null -> "clear"
            else -> when (state.status) {
                DoseStatus.CLEAR -> "clear"
                DoseStatus.WAITING, DoseStatus.OPEN, DoseStatus.LATE -> "since " + clockTime(lastAt)
                DoseStatus.STACKED -> "stacked"
            }
        }
        val detail = when (state.status) {
            DoseStatus.CLEAR -> "nothing active"
            DoseStatus.WAITING -> "next ${state.nextEligibleAt?.let(::clockTime) ?: ""}"
            DoseStatus.OPEN -> "may go now"
            DoseStatus.LATE -> "window closed ${state.hardLineAt?.let(::clockTime) ?: ""}"
            DoseStatus.STACKED -> "wait · earliest ${state.nextEligibleAt?.let(::clockTime) ?: ""}"
        }
        return Row(substance, state.status, headline, detail.trim(), lastAt, lastAmount)
    }

    private fun openIntent(context: Context, substance: Substance?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            substance?.let { putExtra(MainActivity.EXTRA_OPEN_SUBSTANCE, it.name) }
        }
        return PendingIntent.getActivity(
            context,
            substance?.ordinal ?: 0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** "Amount…": open the app on that substance's sheet, already at the last amount. */
    private fun amountIntent(context: Context, substance: Substance, amount: Double): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            action = MainActivity.ACTION_LOG
            putExtra(MainActivity.EXTRA_OPEN_SUBSTANCE, substance.name)
            putExtra(MainActivity.EXTRA_AMOUNT_SEED, amount)
        }
        return PendingIntent.getActivity(
            context,
            AMOUNT_REQUEST_BASE + substance.ordinal,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun logIntent(
        context: Context,
        substance: Substance,
        amount: Double,
        action: String,
        request: Int,
    ): PendingIntent {
        val intent = Intent(context, LogActionReceiver::class.java).apply {
            this.action = LogActionReceiver.ACTION_LOG
            putExtra(LogActionReceiver.EXTRA_SUBSTANCE, substance.name)
            putExtra(LogActionReceiver.EXTRA_AMOUNT, amount)
            putExtra(LogActionReceiver.EXTRA_ACTION, action)
        }
        return PendingIntent.getBroadcast(
            context,
            request,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private const val AMOUNT_REQUEST_BASE = 10
    private const val ACTION_AGAIN = "again"
}
