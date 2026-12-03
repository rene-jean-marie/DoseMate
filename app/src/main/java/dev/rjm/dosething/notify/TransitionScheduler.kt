package dev.rjm.dosething.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import dev.rjm.dosething.clock.DoseStatus

/**
 * Exact alarm at the next moment the picture changes: window opening, window closing, or a
 * stacked dose landing. The service re-renders and reschedules when it fires.
 */
object TransitionScheduler {

    private const val REQUEST_CODE = 42
    private const val MIN_LEAD_MS = 5_000L

    data class Transition(val at: Long, val status: DoseStatus)

    fun schedule(context: Context, now: Long, transitions: List<Transition>) {
        val next = transitions
            .map { it.at }
            .filter { it > now + MIN_LEAD_MS }
            .minOrNull()
            ?: return cancel(context)

        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pending(context)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarm.canScheduleExactAlarms()
        if (canExact) {
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
        } else {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
        }
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pending(context))
    }

    private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, TransitionReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
