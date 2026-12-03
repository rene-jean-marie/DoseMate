package dev.rjm.dosething.data

import dev.rjm.dosething.model.Profile
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.defaults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ProfileRepository(private val dao: ProfileDao) {

    fun observe(): Flow<Map<Substance, Profile>> = dao.observeAll().map { rows ->
        rows.mapNotNull(Profile::fromEntity).associateBy { it.substance }
    }

    /** One row per substance, seeded from the built-in defaults. */
    suspend fun ensureSeeded() {
        if (dao.count() > 0) return
        Substance.ordered().forEach { dao.upsert(it.defaults().toEntity()) }
    }

    suspend fun save(profile: Profile) = dao.upsert(profile.toEntity())

    suspend fun reset(substance: Substance) = dao.upsert(substance.defaults().toEntity())

    suspend fun resetAll() {
        Substance.ordered().forEach { dao.upsert(it.defaults().toEntity()) }
    }
}
