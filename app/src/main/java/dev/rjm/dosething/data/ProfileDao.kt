package dev.rjm.dosething.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {

    @Query("SELECT * FROM substance_profile")
    fun observeAll(): Flow<List<SubstanceProfileEntity>>

    @Query("SELECT COUNT(*) FROM substance_profile")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(profile: SubstanceProfileEntity)
}
