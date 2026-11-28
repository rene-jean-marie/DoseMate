package com.d4vram.pillmate2.model

import androidx.compose.ui.graphics.Color

/**
 * 📊 Modelo de datos para un medicamento
 * Representa cada pastilla con su información y estado
 */
data class Medication(
    val id: String,
    val name: String,
    val dose: String,
    val type: String,
    val color: Color,
    val emoji: String,
    val takenToday: Double = 0.0,
    val dailyGoal: Int = 1,
    val lastTaken: String? = null,
    val sortOrder: Int = 0, // Orden manual en la cuadrícula
    val scheduleTime: String? = null,
    val scheduleDays: List<String> = emptyList(),
    val reminderEnabled: Boolean = false, // Activar notificaciones para este medicamento
    val createdAt: Long = 0L, // Timestamp de creación en millis
    val photoPath: String? = null, // 📸 Ruta de la foto del medicamento (opcional)
    val usePhotoInstead: Boolean = false, // 🖼️ Usar foto en lugar de emoji+color
    val lastTakenTimestamp: Long? = null, // 🕒 Timestamp real de la última toma (para ordenar)
    val parentMedicationId: String? = null, // 🔗 ID del medicamento "padre" para agrupar en estadísticas
    val archived: Boolean = false, // 📦 Archivado: fuera de Inicio, widget y recordatorios; historial intacto
    val intervalEnabled: Boolean = false, // ⏱️ "Remind me N h after my last dose" timer is on
    val intervalMinutes: Int? = null, // ⏱️ Wait after each dose
    val alarmMode: Boolean = false, // ⏰ Alarm rings until answered
    val intervalStartedAt: Long? = null // ⏱️ When (epoch ms) the timer was switched on
)
