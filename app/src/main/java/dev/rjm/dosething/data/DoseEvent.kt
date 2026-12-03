package dev.rjm.dosething.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.rjm.dosething.clock.Dose
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance

@Entity(tableName = "dose_event", indices = [Index("at"), Index("substance")])
data class DoseEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val substance: String,
    val route: String,
    val amount: Double,
    val at: Long,
    /** How the dose was logged; autopilot repeats are worth counting. */
    val source: String = DoseSource.CHOSEN.name,
    val note: String? = null,
)

fun DoseEvent.toDose(): Dose = Dose(id = id, amount = amount, route = Route.fromId(route), at = at)

fun DoseEvent.substanceOrNull(): Substance? = Substance.fromId(substance)
