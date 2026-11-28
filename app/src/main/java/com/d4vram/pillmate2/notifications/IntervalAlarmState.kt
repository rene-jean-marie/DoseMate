package com.d4vram.pillmate2.notifications

import android.content.Context

/**
 * Per-medication memory of what the interval alarm already did, so a refresh (edit, boot, clock change)
 * never rings again for a due time the user already answered. Plain SharedPreferences, no DB migration.
 */
class IntervalAlarmState(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastFiredDueAt(medicationId: String): Long? = get(FIRED + medicationId)

    fun snoozeUntil(medicationId: String): Long? = get(SNOOZE + medicationId)

    fun recordFired(medicationId: String, dueAt: Long) {
        prefs.edit().putLong(FIRED + medicationId, dueAt).remove(SNOOZE + medicationId).apply()
    }

    fun setSnooze(medicationId: String, untilMillis: Long) {
        prefs.edit().putLong(SNOOZE + medicationId, untilMillis).apply()
    }

    fun clearSnooze(medicationId: String) {
        prefs.edit().remove(SNOOZE + medicationId).apply()
    }

    fun clearAll(medicationId: String) {
        prefs.edit().remove(FIRED + medicationId).remove(SNOOZE + medicationId).apply()
    }

    private fun get(key: String): Long? = if (prefs.contains(key)) prefs.getLong(key, 0L) else null

    private companion object {
        const val PREFS = "interval_alarm_state"
        const val FIRED = "fired_"
        const val SNOOZE = "snooze_"
    }
}
