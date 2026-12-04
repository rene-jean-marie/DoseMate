package dev.rjm.dosething.log

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dev.rjm.dosething.MainActivity
import dev.rjm.dosething.R
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount
import kotlinx.coroutines.launch


/**
 * The undo half of a fired log. Five seconds, public on the lock screen, one Undo action.
 *
 * One notification at a time on purpose: a second log replaces the first, and its undo goes with
 * it, because there is only ever one "last dose" worth taking back.
 */
object UndoNotice {

    private const val CHANNEL_ID = "log_undo"
    const val NOTIFICATION_ID = 2

    data class Entry(val id: Long, val request: LogRequest)

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Log undo",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Five seconds to take back a logged dose"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun post(context: Context, entry: Entry) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(context)

        val label = entry.request.substance.formatAmount(entry.request.amount)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_clock)
            .setContentTitle("Logged $label")
            .setContentText("Tap Undo to take it back")
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setTimeoutAfter(LogFunnel.WINDOW_MS)
            .addAction(0, "Undo", undoIntent(context, entry))
            .setContentIntent(openIntent(context))

        manager.notify(NOTIFICATION_ID, builder.build())
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    private fun undoIntent(context: Context, entry: Entry): PendingIntent {
        val intent = Intent(context, UndoActionReceiver::class.java).apply {
            action = UndoActionReceiver.ACTION_UNDO
            putExtra(UndoActionReceiver.EXTRA_ID, entry.id)
            putExtra(UndoActionReceiver.EXTRA_SUBSTANCE, entry.request.substance.name)
            putExtra(UndoActionReceiver.EXTRA_AMOUNT, entry.request.amount)
        }
        return PendingIntent.getBroadcast(
            context,
            entry.request.substance.ordinal + 20,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            21,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** Undo a fired log: delete the row, confirm on the device. */
class UndoActionReceiver : android.content.BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        val app = context.applicationContext as? dev.rjm.dosething.DoseThingApp ?: return
        if (id <= 0) return
        val pending = goAsync()
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
        ).launch {
            try {
                app.container.repository.undo(id)
                UndoNotice.cancel(context)
                LogFunnel.undoFeedback(context)
                dev.rjm.dosething.notify.ClockService.nudge(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_UNDO = "dev.rjm.dosething.UNDO"
        const val EXTRA_ID = "dose_id"
        const val EXTRA_SUBSTANCE = "substance"
        const val EXTRA_AMOUNT = "amount"
    }
}

/** Unused extras kept for the undo label; the row is the source of truth. */
@Suppress("unused")
private fun Intent.substanceOrNull(): Substance? = Substance.fromId(getStringExtra(UndoActionReceiver.EXTRA_SUBSTANCE))
