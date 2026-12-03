package dev.rjm.dosething.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [DoseEvent::class], version = 1, exportSchema = true)
abstract class DoseDatabase : RoomDatabase() {

    abstract fun doses(): DoseDao

    companion object {
        fun build(context: Context): DoseDatabase =
            Room.databaseBuilder(context, DoseDatabase::class.java, "dosething.db")
                .build()
    }
}
