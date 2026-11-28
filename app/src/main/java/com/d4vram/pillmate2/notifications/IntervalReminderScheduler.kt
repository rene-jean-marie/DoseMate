package com.d4vram.pillmate2.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.d4vram.pillmate2.MainActivity
import com.d4vram.pillmate2.data.local.dosesFor
import com.d4vram.pillmate2.data.local.PillMateDatabase
import com.d4vram.pillmate2.data.local.toDomain
import com.d4vram.pillmate2.model.Medication
import com.d4vram.pillmate2.notifications.alarm.AlarmRingService

/**
 * Interval timer: one alarm per medication, due N minutes after its latest logged dose.
 * [refresh] is idempotent — call it after any change to a medication or its history.
 */
object IntervalReminderScheduler {

    private const val TAG = "IntervalScheduler"
    const val REQUEST_CODE_OFFSET = 7_000
    const val SNOOZE_MINUTES = 10

    fun requestCode(medicationId: String): Int = medicationId.hashCode() + REQUEST_CODE_OFFSET

    suspend fun refresh(context: Context, medicationId: String) {
        val appContext = context.applicationContext
        val db = PillMateDatabase.getInstance(appContext)
        val medication = db.medicationDao().getMedicationById(medicationId)?.toDomain()
        if (medication == null) {
            IntervalAlarmState(appContext).clearAll(medicationId)
            cancel(appContext, medicationId)
            return
        }
        val doses = db.historyDao().getAllHistory().dosesFor(medication)
        val now = System.currentTimeMillis()
        val state = IntervalAlarmState(appContext)
        if (!medication.intervalEnabled) state.clearAll(medicationId)
        val decision = decideInterval(
            medication, doses, now, state.lastFiredDueAt(medicationId), state.snoozeUntil(medicationId)
        )
        // Ringing for this medication but no longer due (dose logged elsewhere, timer off, archived) or
        // alarm mode switched off: stop. An already-fired due time keeps ringing until the user answers.
        val stillDue = decision == IntervalDecision.AlreadyFired || isDue(decision, now)
        if (AlarmRingService.ringingMedicationId == medicationId && (!stillDue || !medication.alarmMode)) {
            AlarmRingService.stop(appContext)
        }
        when (decision) {
            IntervalDecision.Cancel -> cancel(appContext, medicationId)
            IntervalDecision.AlreadyFired -> cancelAlarm(appContext, medicationId)
            is IntervalDecision.ScheduleAt -> schedule(appContext, medication, decision.triggerAtMillis)
        }
    }

    suspend fun refreshAll(context: Context) {
        val db = PillMateDatabase.getInstance(context.applicationContext)
        db.medicationDao().getAllMedications().forEach { refresh(context, it.id) }
    }

    /** Rings again in [minutes] regardless of the last dose. */
    fun snooze(context: Context, medicationId: String, alarmMode: Boolean, minutes: Int = SNOOZE_MINUTES) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        IntervalAlarmState(context).setSnooze(medicationId, until)
        setAlarm(context.applicationContext, medicationId, alarmMode, until)
    }

    private fun schedule(context: Context, medication: Medication, triggerAt: Long) {
        setAlarm(context, medication.id, medication.alarmMode, triggerAt)
        Log.d(TAG, "Interval alarm for ${medication.id} at $triggerAt")
    }

    private fun pendingIntent(context: Context, medicationId: String): PendingIntent {
        val intent = Intent(context, IntervalDueReceiver::class.java).apply {
            putExtra(IntervalDueReceiver.EXTRA_MEDICATION_ID, medicationId)
        }
        return PendingIntent.getBroadcast(
            context, requestCode(medicationId), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun setAlarm(context: Context, medicationId: String, alarmMode: Boolean, triggerAt: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val operation = pendingIntent(context, medicationId)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        try {
            when {
                alarmMode -> {
                    // setAlarmClock needs no exact-alarm permission; most reliable, and lets the ringing service start from the background
                    val show = PendingIntent.getActivity(
                        context, requestCode(medicationId),
                        Intent(context, MainActivity::class.java).putExtra("medicationId", medicationId),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, show), operation)
                }
                canExact -> alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
                else -> alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm refused, using inexact: ${e.message}")
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
        }
    }

    /** Removes only the pending alarm; visible notification and ringing are left alone. */
    private fun cancelAlarm(context: Context, medicationId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context, medicationId))
    }

    fun cancel(context: Context, medicationId: String) {
        cancelAlarm(context, medicationId)
        NotificationHelper.cancelIntervalNotification(context, medicationId)
        if (AlarmRingService.ringingMedicationId == medicationId) AlarmRingService.stop(context)
    }
}
