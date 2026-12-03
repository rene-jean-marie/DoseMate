package dev.rjm.dosething.data

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import android.content.Context

@Database(
    entities = [DoseEvent::class, SubstanceProfileEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class DoseDatabase : RoomDatabase() {

    abstract fun doses(): DoseDao
    abstract fun profiles(): ProfileDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `substance_profile` (" +
                        "`substance` TEXT NOT NULL, `usualDose` REAL NOT NULL, " +
                        "`windowMin` INTEGER NOT NULL, `windowMax` INTEGER NOT NULL, " +
                        "`route` TEXT NOT NULL, PRIMARY KEY(`substance`))",
                )
            }
        }

        fun build(context: Context): DoseDatabase =
            Room.databaseBuilder(context, DoseDatabase::class.java, "dosething.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
