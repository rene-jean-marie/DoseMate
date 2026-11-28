package com.d4vram.pillmate2.data

import android.content.Context
import com.d4vram.pillmate2.data.local.PillMateDatabase
import com.d4vram.pillmate2.notifications.IntervalReminderScheduler

/** The one way to build a repository: every dose change restarts that medication's interval timer. */
fun createMedicationRepository(context: Context): MedicationRepository {
    val appContext = context.applicationContext
    val database = PillMateDatabase.getInstance(appContext)
    return MedicationRepository(
        database = database,
        medicationDao = database.medicationDao(),
        historyDao = database.historyDao(),
        onHistoryChanged = { medicationId -> IntervalReminderScheduler.refresh(appContext, medicationId) }
    )
}
