package dev.rjm.dosething.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DoseDao {

    /** Recent history, newest first; enough for every active window. */
    @Query("SELECT * FROM dose_event WHERE at >= :since ORDER BY at DESC")
    fun observeSince(since: Long): Flow<List<DoseEvent>>

    @Query("SELECT COUNT(*) FROM dose_event")
    suspend fun count(): Int

    @Query("SELECT * FROM dose_event ORDER BY at DESC LIMIT 1")
    suspend fun latest(): DoseEvent?

    @Query("SELECT * FROM dose_event WHERE substance = :substance ORDER BY at DESC LIMIT 1")
    suspend fun latestFor(substance: String): DoseEvent?

    @Insert
    suspend fun insert(event: DoseEvent): Long

    @Query("DELETE FROM dose_event WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM dose_event")
    suspend fun deleteAll()

    @Query("UPDATE dose_event SET at = :at WHERE id = :id")
    suspend fun updateTime(id: Long, at: Long)

    @Query("UPDATE dose_event SET amount = :amount WHERE id = :id")
    suspend fun updateAmount(id: Long, amount: Double)
}
