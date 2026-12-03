package dev.rjm.dosething.data

import android.content.SharedPreferences
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class DoseRepository(
    private val dao: DoseDao,
    private val prefs: SharedPreferences,
    private val now: () -> Long = System::currentTimeMillis,
) {

    fun observeAll(): Flow<List<DoseEvent>> = dao.observeSince(0)

    suspend fun log(
        substance: Substance,
        amount: Double,
        route: Route,
        at: Long = now(),
        source: DoseSource = DoseSource.CHOSEN,
    ): Long = dao.insert(
        DoseEvent(
            substance = substance.name,
            route = route.name,
            amount = amount,
            at = at,
            source = source.name,
        ),
    )

    suspend fun latestFor(substance: Substance): DoseEvent? = dao.latestFor(substance.name)

    suspend fun undo(id: Long) = dao.delete(id)

    suspend fun clearAll() {
        dao.deleteAll()
        prefs.edit().putBoolean(KEY_SEEDED, true).apply()
    }

    /** Writes imported rows; returns how many landed. */
    suspend fun importDoses(accepted: List<Pair<Substance, dev.rjm.dosething.data.importer.ImportedDose>>): Int {
        accepted.forEach { (substance, dose) ->
            dao.insert(
                DoseEvent(
                    substance = substance.name,
                    route = substance.defaultRoute.name,
                    amount = dose.amount,
                    at = dose.at,
                    source = dev.rjm.dosething.model.DoseSource.RESTORED.name,
                    note = dose.note.takeIf { it.isNotBlank() },
                ),
            )
        }
        return accepted.size
    }

    suspend fun allForExport(): List<DoseEvent> = dao.observeSince(0).first()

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

    /**
     * Backfills a plausible few weeks so the history and stats screens can be looked at.
     * Fixed seed, so the demo is the same every time.
     */
    suspend fun seedDemo(days: Int = 16) {
        val random = kotlin.random.Random(11)
        val now = now()
        for (day in days downTo 1) {
            if (random.nextInt(10) < 2) continue
            val sessionStart = now - day * DAY_MS + (19 + random.nextInt(4)) * HOUR_MS + random.nextInt(60) * MINUTE_MS
            val count = 2 + random.nextInt(4)
            var at = sessionStart
            repeat(count) {
                val gblAmount = listOf(1.0, 1.2, 1.2, 1.4, 1.6).random(random)
                log(
                    substance = Substance.GBL,
                    amount = gblAmount,
                    route = Route.ORAL_DILUTED,
                    at = at,
                    source = if (random.nextBoolean()) DoseSource.REPEAT else DoseSource.CHOSEN,
                )
                at += (55 + random.nextInt(50)) * MINUTE_MS
            }
            if (random.nextInt(10) < 4) {
                log(
                    substance = Substance.METH,
                    amount = listOf(0.04, 0.05, 0.06).random(random),
                    route = if (random.nextBoolean()) Route.BOOTY_BUMP else Route.SMOKED,
                    at = sessionStart + 30 * MINUTE_MS,
                    source = DoseSource.CHOSEN,
                )
            }
        }
    }

    private companion object {
        const val MINUTE_MS = 60_000L
        const val HOUR_MS = 60 * MINUTE_MS
        const val DAY_MS = 24 * HOUR_MS
        const val KEY_SEEDED = "seeded_v1"
    }
}
