package com.d4vram.pillmate2.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.d4vram.pillmate2.model.Medication
import com.d4vram.pillmate2.utils.DoseRef
import java.time.ZoneId

@Entity(tableName = "history")
data class HistoryEntryEntity(
    @PrimaryKey val id: String,
    val medicationId: String,
    val medicationName: String,
    val time: String,
    val date: String,
    val colorArgb: Int,
    val emoji: String,
    val quantity: Double,
    val notes: String,
    val timestampIso: String,
    val dose: String?,
    val audioNoteUri: String? = null  // Ruta al archivo de audio encriptado
)

/** Doses of [medication] (by id, or legacy rows matched by name) for the interval timer. */
internal fun List<HistoryEntryEntity>.dosesFor(medication: Medication): List<DoseRef> =
    filter { it.medicationId == medication.id || (it.medicationId.isBlank() && it.medicationName == medication.name) }
        .mapNotNull { entry ->
            parseTimestampOrNull(entry.timestampIso)?.let { at ->
                DoseRef(entry.id, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), entry.quantity)
            }
        }
