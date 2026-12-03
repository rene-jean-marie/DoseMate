package dev.rjm.dosething.data

import android.content.SharedPreferences
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import kotlinx.coroutines.flow.Flow

class DoseRepository(
    private val dao: DoseDao,
    private val prefs: SharedPreferences,
    private val now: () -> Long = System::currentTimeMillis,
) {

    fun observeAll(): Flow<List<DoseEvent>> = dao.observeSince(0)

    suspend fun log(substance: Substance, amount: Double, route: Route, at: Long = now()): Long =
        dao.insert(
            DoseEvent(substance = substance.name, route = route.name, amount = amount, at = at),
        )

    suspend fun latestFor(substance: Substance): DoseEvent? = dao.latestFor(substance.name)

    suspend fun undo(id: Long) = dao.delete(id)

    suspend fun shiftTime(id: Long, at: Long) = dao.updateTime(id, at)

    /** First launch only: one GBL dose 95 minutes ago, so the clock has something to show. */
    suspend fun seedFirstRun() {
        if (prefs.getBoolean(KEY_SEEDED, false)) return
        prefs.edit().putBoolean(KEY_SEEDED, true).apply()
        if (dao.count() > 0) return
        log(
            substance = Substance.GBL,
            amount = 1.2,
            route = Route.ORAL_DILUTED,
            at = now() - 95 * 60_000L,
        )
    }

    private companion object {
        const val KEY_SEEDED = "seeded_v1"
    }
}
