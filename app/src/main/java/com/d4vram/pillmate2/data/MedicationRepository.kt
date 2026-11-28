package com.d4vram.pillmate2.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.d4vram.pillmate2.data.local.HistoryDao
import com.d4vram.pillmate2.data.local.HistoryEntryEntity
import com.d4vram.pillmate2.data.local.MedicationDao
import com.d4vram.pillmate2.data.local.MedicationEntity
import com.d4vram.pillmate2.data.local.PillMateDatabase
import com.d4vram.pillmate2.data.local.parseTimestampOrNull
import com.d4vram.pillmate2.data.local.toDomain
import com.d4vram.pillmate2.data.local.dosesFor
import com.d4vram.pillmate2.utils.IntervalTimer
import com.d4vram.pillmate2.model.HistoryEntry
import com.d4vram.pillmate2.model.withoutArchived
import com.d4vram.pillmate2.model.Medication
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.d4vram.pillmate2.model.SortMode

class MedicationRepository(
    private val database: PillMateDatabase,
    private val medicationDao: MedicationDao,
    private val historyDao: HistoryDao,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** Called after any change to a medication's doses or timer settings (restarts its interval timer). */
    private val onHistoryChanged: suspend (medicationId: String) -> Unit = {}
) {

    private val historyFlow = historyDao.observeHistory()

    private val medicationsFlow = medicationDao.observeMedications()
        .combine(historyFlow) { medicationEntities, historyEntities ->
            val latestTimestampByMedication = mutableMapOf<String, LocalDateTime>()
            historyEntities.forEach { entry ->
                val timestamp = parseTimestampOrNull(entry.timestampIso) ?: return@forEach
                val key = entry.medicationId.takeIf { it.isNotBlank() } ?: entry.medicationName
                val current = latestTimestampByMedication[key]
                if (current == null || timestamp.isAfter(current)) {
                    latestTimestampByMedication[key] = timestamp
                }
            }

            medicationEntities.map { entity ->
                val lastTakenTimestamp = latestTimestampByMedication[entity.id]
                    ?: latestTimestampByMedication[entity.name]
                entity.toDomain(lastTakenTimestamp)
            }
        }

    fun calculateTakenCount(medicationId: String, medicationName: String, period: com.d4vram.pillmate2.ui.theme.ChipCountPeriod): Int {
        val history = historyEntries.value
        val today = LocalDate.now()

        return when (period) {
            com.d4vram.pillmate2.ui.theme.ChipCountPeriod.Daily -> {
                history
                    .count { (it.medicationId == medicationId || it.medicationName == medicationName) &&
                              it.timestamp.toLocalDate() == today }
            }
            com.d4vram.pillmate2.ui.theme.ChipCountPeriod.Weekly -> {
                history
                    .count {
                        val daysDiff = ChronoUnit.DAYS.between(it.timestamp.toLocalDate(), today)
                        (it.medicationId == medicationId || it.medicationName == medicationName) &&
                        daysDiff in 0..6
                    }
            }
            com.d4vram.pillmate2.ui.theme.ChipCountPeriod.Monthly -> {
                val firstDayOfMonth = today.withDayOfMonth(1)
                history
                    .count {
                        (it.medicationId == medicationId || it.medicationName == medicationName) &&
                        !it.timestamp.toLocalDate().isBefore(firstDayOfMonth)
                    }
            }
            com.d4vram.pillmate2.ui.theme.ChipCountPeriod.Total -> {
                history
                    .count { it.medicationId == medicationId || it.medicationName == medicationName }
            }
            com.d4vram.pillmate2.ui.theme.ChipCountPeriod.Hidden -> 0
        }
    }

    /**
     * Medicamentos más tomados en una ventana reciente, ordenados por número
     * de tomas descendente. Alimenta el panel de toma rápida de la notificación
     * persistente. Lectura síncrona de los StateFlow actuales para poder
     * llamarse desde contexto de fondo (builder de notificación).
     */
    fun topTakenMedications(limit: Int = 5, withinDays: Int = 30): List<Medication> {
        val today = LocalDate.now()
        val countByMedicationId = historyEntries.value
            .filter { ChronoUnit.DAYS.between(it.timestamp.toLocalDate(), today) in 0 until withinDays.toLong() }
            .groupingBy { it.medicationId }
            .eachCount()
        return medications.value
            .filter { (countByMedicationId[it.id] ?: 0) > 0 }
            .sortedByDescending { countByMedicationId[it.id] ?: 0 }
            .take(limit)
    }

    val medications: StateFlow<List<Medication>> = medicationsFlow.stateIn(
        scope,
        SharingStarted.Eagerly,
        emptyList()
    )

    private val historyWithMedicationsFlow = historyFlow
        .combine(medicationDao.observeMedications()) { historyEntities, medicationEntities ->
            val doseFallback = medicationEntities.associateBy { it.name }
            historyEntities.map { it.toDomain(doseFallback) }
        }

    val historyEntries: StateFlow<List<HistoryEntry>> = historyWithMedicationsFlow
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun getHistoryForMedication(medicationId: String): Flow<List<HistoryEntry>> {
        return historyDao.observeHistoryForMedication(medicationId)
            .combine(medicationDao.observeMedications()) { historyEntities, medicationEntities ->
                val doseFallback = medicationEntities.associateBy { it.name }
                historyEntities.map { it.toDomain(doseFallback) }
            }
    }

    val stats: StateFlow<Stats> = combine(historyEntries, medicationsFlow) { history, medications ->
        calculateStats(history.withoutArchived(medications), medications.filterNot { it.archived })
    }.stateIn(scope, SharingStarted.Eagerly, Stats(0, 0, 0))

    init {
        scope.launch {
            if (medicationDao.countMedications() == 0) {
                val sampleMedications = getSampleMedications()
                    .mapIndexed { index, medication -> medication.copy(sortOrder = index) }
                    .map { it.toEntity() }
                val sampleHistory = getSampleHistory().map { it.toEntity() }

                medicationDao.upsertMedications(sampleMedications)
                historyDao.insertAll(sampleHistory)
            }
        }
    }

    data class Stats(
        val takenToday: Int = 0,
        val takenThisWeek: Int = 0,
        val adherencePercentage: Int = 0,
        val dailyAverage: Float = 0f
    )

    /**
     * Registra una toma de medicamento.
     * @param medicationId ID del medicamento
     * @param quantity Cantidad de unidades tomadas
     * @param customTimestamp Timestamp personalizado (null = ahora)
     */
    fun takeMedication(
        medicationId: String,
        quantity: Double = 1.0,
        customTimestamp: LocalDateTime? = null
    ) {
        scope.launch {
            recordMedicationTaken(medicationId, quantity, customTimestamp)
        }
    }

    suspend fun recordMedicationTaken(
        medicationId: String,
        quantity: Double = 1.0,
        customTimestamp: LocalDateTime? = null
    ): String? {
        val entryId = database.withTransaction {
            val medication = medicationDao.getMedicationById(medicationId) ?: return@withTransaction null
            val entryId = UUID.randomUUID().toString()
            require(quantity.isFinite() && quantity > 0.0) { "Quantity must be finite and positive" }
            val safeQuantity = quantity
            val now = (customTimestamp ?: LocalDateTime.now()).withSecond(0).withNano(0)
            val updated = medication.copy(
                takenToday = medication.takenToday + safeQuantity,
                lastTaken = now.toString()
            )
            medicationDao.upsertMedication(updated)

            historyDao.insert(
                HistoryEntryEntity(
                    id = entryId,
                    medicationId = medication.id,
                    medicationName = updated.name,
                    time = formatTime(now),
                    date = formatDate(now),
                    colorArgb = updated.colorArgb,
                    emoji = updated.emoji,
                    quantity = safeQuantity,
                    notes = "",
                    timestampIso = now.toString(),
                    dose = updated.dose
                )
            )
            entryId
        }
        if (entryId != null) onHistoryChanged(medicationId)
        return entryId
    }

    /** Deletes exactly the confirmed entry; retrying an undo is a no-op. */
    suspend fun undoMedicationTaken(entryId: String): Boolean {
        val medicationId = historyDao.getById(entryId)?.medicationId
        val undone = undoInTransaction(entryId)
        if (undone && !medicationId.isNullOrBlank()) onHistoryChanged(medicationId)
        return undone
    }

    private suspend fun undoInTransaction(entryId: String): Boolean = database.withTransaction {
        val entry = historyDao.getById(entryId) ?: return@withTransaction false
        historyDao.deleteById(entryId)
        val medication = medicationDao.getMedicationById(entry.medicationId)
        if (medication != null) {
            val latest = historyDao.getAllHistory()
                .filter {
                    it.medicationId == medication.id ||
                        (it.medicationId.isBlank() && it.medicationName == medication.name)
                }
                .mapNotNull { parseTimestampOrNull(it.timestampIso) }
                .maxOrNull()
            medicationDao.upsertMedication(medication.copy(
                // This legacy field stores cumulative quantity (CSV: totalTaken).
                takenToday = (medication.takenToday - entry.quantity).coerceAtLeast(0.0),
                lastTaken = latest?.toString()
            ))
        }
        true
    }

    fun addMedication(medication: Medication) {
        scope.launch {
            val order = medicationDao.getMaxSortOrder() + 1
            val createdTimestamp = if (medication.createdAt == 0L) {
                System.currentTimeMillis()
            } else {
                medication.createdAt
            }
            medicationDao.upsertMedication(
                medication.copy(
                    sortOrder = order,
                    createdAt = createdTimestamp
                ).toEntity()
            )
        }
    }

    fun updateMedication(medication: Medication) {
        scope.launch {
            val current = medicationDao.getMedicationById(medication.id) ?: return@launch
            val updated = current.copy(
                name = medication.name,
                dose = medication.dose,
                type = medication.type,
                colorArgb = medication.color.toArgb(),
                emoji = medication.emoji,
                dailyGoal = medication.dailyGoal,
                photoPath = medication.photoPath,
                usePhotoInstead = medication.usePhotoInstead,
                parentMedicationId = medication.parentMedicationId,
                intervalEnabled = medication.intervalEnabled,
                intervalMinutes = medication.intervalMinutes,
                alarmMode = medication.alarmMode,
                intervalStartedAt = medication.intervalStartedAt
            )
            medicationDao.upsertMedication(updated)
            onHistoryChanged(medication.id)
        }
    }

    /** Archivar no borra nada: solo oculta el medicamento de las pantallas de toma. */
    suspend fun setArchived(medicationId: String, archived: Boolean) {
        medicationDao.setArchived(medicationId, archived)
        onHistoryChanged(medicationId)
    }

    /** One-tap log with [defaultQuantityFor]; runs on the repository scope so it survives the caller closing. */
    fun takeDefaultAmount(medicationId: String) {
        scope.launch { recordMedicationTaken(medicationId, defaultQuantityFor(medicationId), customTimestamp = null) }
    }

    /** Amount one-tap logging uses: the last amount for interval medications, else 1. */
    suspend fun defaultQuantityFor(medicationId: String): Double {
        val medication = medicationDao.getMedicationById(medicationId)?.toDomain() ?: return 1.0
        return IntervalTimer.defaultQuantity(
            medication.intervalEnabled,
            historyDao.getAllHistory().dosesFor(medication)
        )
    }

    /** On: timer counts from the first dose logged from now. Off: cancels any pending reminder or alarm. */
    suspend fun setIntervalEnabled(medicationId: String, enabled: Boolean) {
        val current = medicationDao.getMedicationById(medicationId) ?: return
        medicationDao.upsertMedication(
            current.copy(
                intervalEnabled = enabled,
                intervalStartedAt = if (enabled) System.currentTimeMillis() else current.intervalStartedAt
            )
        )
        onHistoryChanged(medicationId)
    }

    fun deleteMedication(medicationId: String) {
        scope.launch {
            medicationDao.deleteById(medicationId)
            onHistoryChanged(medicationId)
        }
    }

    fun getMedicationById(medicationId: String): Medication? {
        return medications.value.find { it.id == medicationId }
    }

    fun reorderMedications(fromIndex: Int, toIndex: Int) {
        scope.launch {
            // Los índices vienen de la lista visible, que no incluye archivados.
            val (archived, active) = medications.value.partition { it.archived }
            val current = active.toMutableList()
            if (fromIndex !in current.indices || toIndex !in current.indices) return@launch
            val item = current.removeAt(fromIndex)
            current.add(toIndex, item)

            val reordered = (current + archived).mapIndexed { index, medication ->
                medication.copy(sortOrder = index).toEntity()
            }
            medicationDao.upsertMedications(reordered)
        }
    }

    fun clearAllData() {
        scope.launch {
            medicationDao.clear()
            historyDao.clear()
        }
    }

    fun updateHistoryNotes(entryId: String, notes: String, audioNoteUri: String? = null) {
        scope.launch {
            historyDao.updateNotes(entryId, notes)
            audioNoteUri?.let { uri ->
                historyDao.updateAudioNoteUri(entryId, uri)
            }
        }
    }

    fun deleteHistoryNotes(entryId: String) {
        scope.launch {
            historyDao.updateNotes(entryId, "")
        }
    }

    fun deleteHistoryEntry(entryId: String) {
        scope.launch {
            val medicationId = historyDao.getById(entryId)?.medicationId
            historyDao.deleteById(entryId)
            if (!medicationId.isNullOrBlank()) onHistoryChanged(medicationId)
        }
    }

    /**
     * Guarda un medicamento (nuevo o editado) gestionando la lógica de familias.
     * Si el medicamento que se guarda tiene mayor dosis que su supuesto padre,
     * este se convierte en el nuevo padre y reorganiza la familia.
     */
    fun saveMedicationWithSmartFamilyLogic(
        medication: Medication,
        intendedParentId: String?
    ) {
        scope.launch {
            saveWithFamily(medication, intendedParentId)
            onHistoryChanged(medication.id)
        }
    }

    private suspend fun saveWithFamily(medication: Medication, intendedParentId: String?) {
            // Preparar el medicamento (asignar fecha y orden si es nuevo)
            val medToSave = if (medicationDao.getMedicationById(medication.id) == null) {
                val order = medicationDao.getMaxSortOrder() + 1
                val createdTimestamp = if (medication.createdAt == 0L) System.currentTimeMillis() else medication.createdAt
                medication.copy(sortOrder = order, createdAt = createdTimestamp)
            } else {
                medication
            }

            // Si no hay intención de vincular, guardar normal
            if (intendedParentId == null) {
                // Si tenía padre antes y ahora no (romper vínculo), guardar como independiente
                if (medToSave.parentMedicationId != null) {
                     medicationDao.upsertMedication(medToSave.copy(parentMedicationId = null).toEntity())
                } else {
                     medicationDao.upsertMedication(medToSave.toEntity())
                }
                return
            }

            val intendedParent = medicationDao.getMedicationById(intendedParentId)?.toDomain() ?: return
            
            // Extraer dosis
            val newMedDose = extractNumericDose(medToSave.dose)
            val parentDose = extractNumericDose(intendedParent.dose)

            if (newMedDose > parentDose) {
                // CASO: El nuevo medicamento es el mayor (Nuevo Padre)
                // 1. El nuevo medicamento se guarda sin padre (es la cabeza de familia)
                val newParent = medToSave.copy(parentMedicationId = null)
                medicationDao.upsertMedication(newParent.toEntity())

                // 2. El antiguo padre ahora es hijo del nuevo
                val oldParentAsChild = intendedParent.copy(parentMedicationId = newParent.id)
                medicationDao.upsertMedication(oldParentAsChild.toEntity())

                // 3. Todos los hermanos (hijos del antiguo padre) se mueven al nuevo padre
                val siblings = medicationDao.getAllMedications().filter { it.parentMedicationId == intendedParent.id }
                siblings.forEach { sibling ->
                    // Evitar auto-referencia si estamos editando uno de los hijos
                    if (sibling.id != newParent.id) {
                         medicationDao.upsertMedication(sibling.copy(parentMedicationId = newParent.id))
                    }
                }
            } else {
                // CASO: El nuevo medicamento es menor o igual (Hijo normal)
                // Simplemente guardar apuntando al padre
                val child = medToSave.copy(parentMedicationId = intendedParent.id)
                medicationDao.upsertMedication(child.toEntity())
            }
    }

    private fun extractNumericDose(dose: String): Float {
        val regex = Regex("([0-9]+[.,]?[0-9]*)")
        val match = regex.find(dose)
        return match?.groupValues?.get(1)?.replace(",", ".")?.toFloatOrNull() ?: 0f
    }

    fun updateHistoryTimestamp(entryId: String, newDateTime: LocalDateTime) {
        scope.launch {
            val formattedTime = formatTime(newDateTime)
            val formattedDate = formatDate(newDateTime)
            historyDao.updateTimestamp(
                id = entryId,
                time = formattedTime,
                date = formattedDate,
                timestampIso = newDateTime.toString()
            )
            historyDao.getById(entryId)?.medicationId?.takeIf { it.isNotBlank() }?.let { onHistoryChanged(it) }
        }
    }

    fun getMedicationFamily(medicationId: String): List<Medication> {
        val allMedications = medications.value
        val medication = allMedications.find { it.id == medicationId } ?: return emptyList()
        
        val parentId = medication.parentMedicationId ?: medication.id
        
        return allMedications.filter { it.id == parentId || it.parentMedicationId == parentId }
            .sortedBy { 
                // Intentar ordenar por dosis numérica si es posible
                it.dose.filter { c -> c.isDigit() || c == '.' }.toFloatOrNull() ?: 0f
            }
    }

    suspend fun getMedicationsSnapshot(): List<Medication> {
        return medicationDao.getAllMedications().map { it.toDomain() }
    }

    suspend fun getHistorySnapshot(): List<HistoryEntry> {
        return historyDao.getAllHistory().map { it.toDomain() }
    }

    suspend fun getHistoryBetween(startEpochDay: Long, endEpochDay: Long): List<HistoryEntry> {
        val startIso = LocalDate.ofEpochDay(startEpochDay).atStartOfDay().toString()
        val endIso = LocalDate.ofEpochDay(endEpochDay).atTime(23, 59, 59).toString()
        val doseFallback = medicationDao.getAllMedications().associateBy { it.name }
        return historyDao.getHistoryBetween(startIso, endIso).map { it.toDomain(doseFallback) }
    }

    // Estadísticas, gráficas y exportaciones de informe: sin medicamentos archivados.
    // Los backups y el CSV de datos siguen usando los snapshots completos para poder restaurar todo.
    suspend fun getActiveMedicationsSnapshot(): List<Medication> =
        getMedicationsSnapshot().filterNot { it.archived }

    suspend fun getActiveHistorySnapshot(): List<HistoryEntry> =
        getHistorySnapshot().withoutArchived(getMedicationsSnapshot())

    suspend fun getActiveHistoryBetween(startEpochDay: Long, endEpochDay: Long): List<HistoryEntry> =
        getHistoryBetween(startEpochDay, endEpochDay).withoutArchived(getMedicationsSnapshot())

    suspend fun replaceAllData(
        medications: List<Medication>,
        history: List<HistoryEntry>
    ) {
        database.withTransaction {
            medicationDao.clear()
            historyDao.clear()
            if (medications.isNotEmpty()) {
                val ordered = medications.mapIndexed { index, medication ->
                    medication.copy(sortOrder = index).toEntity()
                }
                medicationDao.upsertMedications(ordered)
            }
            if (history.isNotEmpty()) {
                historyDao.insertAll(history.map { it.toEntity() })
            }
        }
        medications.forEach { onHistoryChanged(it.id) }
    }

    fun applySorting(medications: List<Medication>, sortMode: SortMode): List<Medication> {
        return when (sortMode) {
            SortMode.MANUAL -> {
                medications.sortedBy { it.sortOrder }
            }
            SortMode.LAST_TAKEN -> {
                medications.sortedWith(
                    compareByDescending<Medication> { it.lastTakenTimestamp ?: 0L }
                        .thenBy { it.name }
                )
            }
            SortMode.MOST_USED_WEEK -> {
                val oneWeekAgo = System.currentTimeMillis() - (7 * 24 * 60 * 60 * 1000L)
                val recentHistory = historyEntries.value.filter { entry ->
                    entry.timestamp.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() >= oneWeekAgo
                }
                medications.sortedWith(
                    compareByDescending<Medication> { medication ->
                        recentHistory.count { entry ->
                            entry.medicationId == medication.id || entry.medicationName == medication.name
                        }
                    }.thenBy { it.name }
                )
            }
            SortMode.ALPHABETICAL -> {
                medications.sortedBy { it.name.lowercase() }
            }
            SortMode.CREATION_ORDER -> {
                medications.sortedWith(
                    compareBy<Medication> { it.createdAt }
                        .thenBy { it.name }
                )
            }
        }
    }

    private fun calculateStats(history: List<HistoryEntry>, medications: List<Medication>): Stats {
        val today = LocalDate.now()
        val takenToday = history
            .count { it.timestamp.toLocalDate() == today }

        val takenThisWeek = history
            .count {
                val daysDiff = ChronoUnit.DAYS.between(it.timestamp.toLocalDate(), today)
                daysDiff in 0..6
            }

        // Adherencia removida: esta app es puramente tracking sin metas

        val dailyAverage = (takenThisWeek.toFloat() / 7f).let {
            kotlin.math.round(it * 10) / 10f
        }

        return Stats(
            takenToday = takenToday,
            takenThisWeek = takenThisWeek,
            adherencePercentage = 0, // Campo deprecado, no se usa
            dailyAverage = dailyAverage
        )
    }

    fun getMostTakenMedications(): Flow<List<Pair<Medication, Int>>> {
        return combine(historyEntries, medicationsFlow) { history, medications ->
            val medicationCounts = history
                .groupingBy { it.medicationId }
                .eachCount()
            
            medications
                .map { med -> med to (medicationCounts[med.id] ?: 0) }
                .sortedByDescending { it.second }
                .take(5)
        }
    }

    private fun formatDate(dateTime: LocalDateTime): String {
        val today = LocalDateTime.now()
        val yesterday = today.minusDays(1)

        return when {
            dateTime.toLocalDate() == today.toLocalDate() -> "Hoy"
            dateTime.toLocalDate() == yesterday.toLocalDate() -> "Ayer"
            else -> {
                val formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
                dateTime.format(formatter)
            }
        }
    }

    private fun formatTime(dateTime: LocalDateTime): String {
        val formatter = DateTimeFormatter.ofPattern("HH:mm")
        return dateTime.format(formatter)
    }

    private fun List<String>.toScheduleDaysString(): String =
        joinToString(separator = ",") { it.trim().uppercase() }

    private fun Medication.toEntity(): MedicationEntity = MedicationEntity(
        id = id,
        name = name,
        dose = dose,
        type = type,
        colorArgb = color.toArgb(),
        emoji = emoji,
        takenToday = takenToday,
        dailyGoal = dailyGoal,
        lastTaken = lastTaken,
        sortOrder = sortOrder,
        scheduleTime = scheduleTime,
        scheduleDays = scheduleDays.toScheduleDaysString(),
        reminderEnabled = reminderEnabled,
        createdAt = createdAt,
        photoPath = photoPath,
        usePhotoInstead = usePhotoInstead,
        parentMedicationId = parentMedicationId,
        archived = archived,
        intervalEnabled = intervalEnabled,
        intervalMinutes = intervalMinutes,
        alarmMode = alarmMode,
        intervalStartedAt = intervalStartedAt
    )

    private fun HistoryEntryEntity.toDomain(
        doseFallback: Map<String, MedicationEntity> = emptyMap()
    ): HistoryEntry {
        val parsedTimestamp = runCatching { LocalDateTime.parse(timestampIso) }
            .getOrElse { LocalDateTime.now() }

        return HistoryEntry(
            id = id,
            medicationId = medicationId,
            medicationName = medicationName,
            time = formatTime(parsedTimestamp),
            date = formatDate(parsedTimestamp),
            color = Color(colorArgb),
            emoji = emoji,
            quantity = quantity,
            notes = notes,
            timestamp = parsedTimestamp,
            dose = dose ?: doseFallback[medicationName]?.dose,
            audioNoteUri = audioNoteUri
        )
    }

    private fun HistoryEntry.toEntity(): HistoryEntryEntity = HistoryEntryEntity(
        id = id,
        medicationId = medicationId,
        medicationName = medicationName,
        time = time,
        date = date,
        colorArgb = color.toArgb(),
        emoji = emoji,
        quantity = quantity,
        notes = notes,
        timestampIso = timestamp.toString(),
        dose = dose,
        audioNoteUri = audioNoteUri
    )

    private fun getSampleMedications(): List<Medication> {
        val now = System.currentTimeMillis()
        val dayInMillis = 24 * 60 * 60 * 1000L

        return listOf(
            Medication(id = "1", name = "Omeprazol", dose = "20mg", type = "Cápsula", color = Color(0xFF8B5CF6), emoji = "💊", takenToday = 2.0, dailyGoal = 1, lastTaken = "08:15", sortOrder = 0, scheduleTime = "08:00", scheduleDays = listOf("L", "M", "X", "J", "V"), createdAt = now - (30 * dayInMillis)),
            Medication(id = "2", name = "Aspirina", dose = "100mg", type = "Pastilla", color = Color(0xFFF59E0B), emoji = "💊", takenToday = 0.0, dailyGoal = 2, lastTaken = "Ayer 19:30", sortOrder = 1, scheduleTime = "19:00", scheduleDays = listOf("L", "M", "X", "J", "V"), createdAt = now - (25 * dayInMillis)),
            Medication(id = "3", name = "Vitamina D", dose = "1000 IU", type = "Gota", color = Color(0xFF10B981), emoji = "💧", takenToday = 1.0, dailyGoal = 1, lastTaken = "12:45", sortOrder = 2, scheduleTime = "12:30", scheduleDays = listOf("L", "M", "X", "J", "V", "S"), createdAt = now - (20 * dayInMillis)),
            Medication(id = "4", name = "Melatonina", dose = "3mg", type = "Pastilla", color = Color(0xFF6366F1), emoji = "🌙", takenToday = 0.0, dailyGoal = 1, lastTaken = "Ayer 21:00", sortOrder = 3, scheduleTime = "22:00", scheduleDays = listOf("L", "M", "X", "J", "V", "S", "D"), createdAt = now - (15 * dayInMillis)),
            Medication(id = "5", name = "Ibuprofeno", dose = "400mg", type = "Pastilla", color = Color(0xFFEF4444), emoji = "💊", takenToday = 0.0, dailyGoal = 1, lastTaken = "Hace 3 días", sortOrder = 4, scheduleTime = null, scheduleDays = emptyList(), createdAt = now - (10 * dayInMillis))
        )
    }

    private fun getSampleHistory(): List<HistoryEntry> {
        val now = LocalDateTime.now()
        return listOf(
            HistoryEntry(id = "h1", medicationId = "3", medicationName = "Vitamina D", time = "12:45", date = "Hoy", color = Color(0xFF10B981), emoji = "💧", notes = "Tomado con el almuerzo", timestamp = now.minusHours(2), dose = "1000 IU"),
            HistoryEntry(id = "h2", medicationId = "1", medicationName = "Omeprazol", time = "08:15", date = "Hoy", color = Color(0xFF8B5CF6), emoji = "💊", timestamp = now.minusHours(6), dose = "20mg"),
            HistoryEntry(id = "h3", medicationId = "4", medicationName = "Melatonina", time = "21:00", date = "Ayer", color = Color(0xFF6366F1), emoji = "🌙", notes = "Antes de dormir", timestamp = now.minusDays(1).minusHours(3), dose = "3mg"),
            HistoryEntry(id = "h4", medicationId = "2", medicationName = "Aspirina", time = "19:30", date = "Ayer", color = Color(0xFFF59E0B), emoji = "💊", timestamp = now.minusDays(1).minusHours(5), dose = "100mg"),
            HistoryEntry(id = "h5", medicationId = "3", medicationName = "Vitamina D", time = "12:30", date = "Ayer", color = Color(0xFF10B981), emoji = "💧", timestamp = now.minusDays(1).minusHours(12), dose = "1000 IU"),
            HistoryEntry(id = "h6", medicationId = "1", medicationName = "Omeprazol", time = "08:00", date = "Ayer", color = Color(0xFF8B5CF6), emoji = "💊", timestamp = now.minusDays(1).minusHours(16), dose = "20mg"),
            HistoryEntry(id = "h7", medicationId = "5", medicationName = "Ibuprofeno", time = "22:15", date = "02/03/2025", color = Color(0xFFEF4444), emoji = "💊", timestamp = now.minusDays(2).minusHours(2), dose = "400mg"),
            HistoryEntry(id = "h8", medicationId = "2", medicationName = "Aspirina", time = "18:00", date = "02/03/2025", color = Color(0xFFF59E0B), emoji = "💊", timestamp = now.minusDays(2).minusHours(6), dose = "100mg"),
            HistoryEntry(id = "h9", medicationId = "3", medicationName = "Vitamina D", time = "13:15", date = "01/03/2025", color = Color(0xFF10B981), emoji = "💧", notes = "Con la comida principal", timestamp = now.minusDays(3).minusHours(1), dose = "1000 IU"),
            HistoryEntry(id = "h10", medicationId = "1", medicationName = "Omeprazol", time = "09:00", date = "01/03/2025", color = Color(0xFF8B5CF6), emoji = "💊", timestamp = now.minusDays(3).minusHours(7), dose = "20mg"),
            HistoryEntry(id = "h11", medicationId = "4", medicationName = "Melatonina", time = "21:30", date = "28/02/2025", color = Color(0xFF6366F1), emoji = "🌙", timestamp = now.minusDays(6).minusHours(3), dose = "3mg"),
            HistoryEntry(id = "h12", medicationId = "2", medicationName = "Aspirina", time = "17:45", date = "27/02/2025", color = Color(0xFFF59E0B), emoji = "💊", notes = "Por dolor de cabeza", timestamp = now.minusDays(7).minusHours(5), dose = "100mg"),
            HistoryEntry(id = "h13", medicationId = "3", medicationName = "Vitamina D", time = "12:00", date = "26/02/2025", color = Color(0xFF10B981), emoji = "💧", timestamp = now.minusDays(8).minusHours(0), dose = "1000 IU"),
            HistoryEntry(id = "h14", medicationId = "1", medicationName = "Omeprazol", time = "08:30", date = "25/02/2025", color = Color(0xFF8B5CF6), emoji = "💊", timestamp = now.minusDays(9).minusHours(6), dose = "20mg"),
            HistoryEntry(id = "h15", medicationId = "5", medicationName = "Ibuprofeno", time = "20:00", date = "20/02/2025", color = Color(0xFFEF4444), emoji = "💊", notes = "Dosis de la noche", timestamp = now.minusDays(14).minusHours(4), dose = "400mg"),
            HistoryEntry(id = "h16", medicationId = "2", medicationName = "Aspirina", time = "16:30", date = "15/02/2025", color = Color(0xFFF59E0B), emoji = "💊", timestamp = now.minusDays(19).minusHours(2), dose = "100mg"),
            HistoryEntry(id = "h17", medicationId = "3", medicationName = "Vitamina D", time = "11:45", date = "10/02/2025", color = Color(0xFF10B981), emoji = "💧", notes = "", timestamp = now.minusDays(24).minusHours(1), dose = "1000 IU"),
            HistoryEntry(id = "h18", medicationId = "1", medicationName = "Omeprazol", time = "07:15", date = "05/02/2025", color = Color(0xFF8B5CF6), emoji = "💊", notes = "En ayunas como siempre", timestamp = now.minusDays(29).minusHours(9), dose = "20mg")
        )
    }
}
