package dev.rjm.dosething.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "substance_profile")
data class SubstanceProfileEntity(
    @PrimaryKey val substance: String,
    val usualDose: Double,
    val windowMin: Int,
    val windowMax: Int,
    val route: String,
)
