package com.d4vram.pillmate2.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.d4vram.pillmate2.MainActivity
import com.d4vram.pillmate2.data.local.HistoryEntryEntity
import com.d4vram.pillmate2.data.local.PillMateDatabase
import com.d4vram.pillmate2.data.local.parseTimestampOrNull
import com.d4vram.pillmate2.data.local.toDomain
import com.d4vram.pillmate2.model.Medication
import com.d4vram.pillmate2.utils.DoseRef
import java.time.ZoneId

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
            cancel(appContext, medicationId)
            return
        }
        val doses = dosesFor(medication, db.historyDao().getAllHistory())
        when (val decision = decideInterval(medication, doses, System.currentTimeMillis())) {
            IntervalDecision.Cancel -> cancel(appContext, medicationId)
            is IntervalDecision.ScheduleAt -> schedule(appContext, medication, decision.triggerAtMillis)
        }
    }

    suspend fun refreshAll(context: Context) {
        val db = PillMateDatabase.getInstance(context.applicationContext)
        db.medicationDao().getAllMedications().forEach { refresh(context, it.id) }
    }

    /** Rings again in [minutes] regardless of the last dose. */
    fun snooze(context: Context, medicationId: String, alarmMode: Boolean, minutes: Int = SNOOZE_MINUTES) {
        setAlarm(context.applicationContext, medicationId, alarmMode, System.currentTimeMillis() + minutes * 60_000L)
    }

    /** Doses of this medication (by id, or legacy rows matched by name). */
    internal fun dosesFor(medication: Medication, history: List<HistoryEntryEntity>): List<DoseRef> =
        history
            .filter { it.medicationId == medication.id || (it.medicationId.isBlank() && it.medicationName == medication.name) }
            .mapNotNull { entry ->
                parseTimestampOrNull(entry.timestampIso)?.let { at ->
                    DoseRef(entry.id, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), entry.quantity)
                }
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
                alarmMode && canExact -> {
                    // setAlarmClock: most reliable, and lets the ringing service start from the background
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

    fun cancel(context: Context, medicationId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context, medicationId))
        NotificationHelper.cancelIntervalNotification(context, medicationId)
    }
}
