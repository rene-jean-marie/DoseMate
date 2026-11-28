package com.d4vram.pillmate2.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.d4vram.pillmate2.data.local.PillMateDatabase
import com.d4vram.pillmate2.data.local.dosesFor
import com.d4vram.pillmate2.data.local.toDomain
import com.d4vram.pillmate2.notifications.alarm.AlarmRingService
import com.d4vram.pillmate2.utils.IntervalTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Fires when an interval timer is due: notification, or the ringing alarm in alarm mode. */
class IntervalDueReceiver : BroadcastReceiver() {

    companion object {
        const val EXTRA_MEDICATION_ID = "medication_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val medicationId = intent.getStringExtra(EXTRA_MEDICATION_ID) ?: return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = PillMateDatabase.getInstance(appContext)
                val medication = db.medicationDao().getMedicationById(medicationId)?.toDomain() ?: return@launch
                val doses = db.historyDao().getAllHistory().dosesFor(medication)
                val now = System.currentTimeMillis()
                val state = IntervalAlarmState(appContext)
                val decision = decideInterval(
                    medication, doses, now, state.lastFiredDueAt(medicationId), state.snoozeUntil(medicationId)
                )
                if (!isDue(decision, now)) {
                    // Stale alarm (newer dose, timer off): put the right one back in place.
                    IntervalReminderScheduler.refresh(appContext, medicationId)
                    return@launch
                }
                val last = IntervalTimer.latestDoseAt(doses, medication.intervalStartedAt) ?: return@launch
                state.recordFired(medicationId, IntervalTimer.dueAt(last.atMillis, medication.intervalMinutes ?: 0))
                if (medication.alarmMode && NotificationHelper.canUseFullScreenIntent(appContext)) {
                    val started = runCatching { AlarmRingService.start(appContext, medicationId) }.isSuccess
                    // Background start can be refused (e.g. inexact fallback fire): fall back to a notification.
                    if (started) return@launch
                }
                NotificationHelper.showIntervalDueNotification(
                    context = appContext,
                    medication = medication,
                    elapsedMillis = now - last.atMillis,
                    defaultQuantity = IntervalTimer.defaultQuantity(true, doses),
                    insistent = medication.alarmMode
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
