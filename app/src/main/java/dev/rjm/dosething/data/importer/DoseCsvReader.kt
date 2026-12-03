package dev.rjm.dosething.data.importer

import dev.rjm.dosething.model.Substance
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One row read out of a file, already normalised. */
data class ImportedDose(
    val name: String,
    val amount: Double,
    val at: Long,
    val note: String,
)

data class ParsedImport(
    val doses: List<ImportedDose>,
    val names: List<String>,
    val skippedRows: Int,
    val source: Format,
) {
    val range: Pair<Long, Long>? = doses.minOfOrNull { it.at }?.let { first ->
        first to (doses.maxOfOrNull { it.at } ?: first)
    }

    enum class Format { LEGACY_PILLMATE, DOSEMATE }
}

/**
 * Reads either an old PillMate `[HISTORY]` section or this app's own export. Columns are
 * resolved by header name where possible, so a reordered file still reads correctly; rows
 * without a usable time or amount are counted and dropped rather than guessed at.
 */
object DoseCsvReader {

    private val legacyRequired = setOf("medicationname", "quantity", "timestampiso")
    private val nativeRequired = setOf("substance", "amount", "at")

    fun parse(text: String): Result<ParsedImport> {
        val lines = text.lineSequence().filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) return failure("the file is empty")

        val sectionStart = lines.indexOfFirst { it.trim().equals("[HISTORY]", ignoreCase = true) }
        val headerIndex = sectionStart + 1
        if (headerIndex >= lines.size) return failure("no [HISTORY] section found")

        val header = splitCsvLine(lines[headerIndex]).map { it.trim().lowercase() }
        val format = when {
            header.containsAll(legacyRequired) -> ParsedImport.Format.LEGACY_PILLMATE
            header.containsAll(nativeRequired) -> ParsedImport.Format.DOSEMATE
            else -> return failure("unrecognised columns: ${header.joinToString(",")}")
        }

        fun column(name: String): Int = header.indexOf(name)

        val nameIndex = when (format) {
            ParsedImport.Format.LEGACY_PILLMATE -> column("medicationname")
            ParsedImport.Format.DOSEMATE -> -1
        }
        val amountIndex = when (format) {
            ParsedImport.Format.LEGACY_PILLMATE -> column("quantity")
            ParsedImport.Format.DOSEMATE -> column("amount")
        }
        val atIndex = when (format) {
            ParsedImport.Format.LEGACY_PILLMATE -> column("timestampiso")
            ParsedImport.Format.DOSEMATE -> column("at")
        }
        val noteIndex = column("notes").takeIf { it >= 0 } ?: column("note")
        val substanceIndex = column("substance")

        var skipped = 0
        val doses = mutableListOf<ImportedDose>()

        for (line in lines.drop(headerIndex + 1)) {
            val tokens = splitCsvLine(line)
            val name = when (format) {
                ParsedImport.Format.LEGACY_PILLMATE -> tokens.getOrNull(nameIndex).orEmpty()
                ParsedImport.Format.DOSEMATE ->
                    Substance.fromId(tokens.getOrNull(substanceIndex))?.label
                        ?: tokens.getOrNull(substanceIndex).orEmpty()
            }
            val amount = tokens.getOrNull(amountIndex)?.trim()?.toDoubleOrNull()
            val at = tokens.getOrNull(atIndex)?.let(::parseTime)
            if (name.isBlank() || amount == null || amount <= 0 || at == null) {
                skipped++
                continue
            }
            doses += ImportedDose(
                name = name.trim(),
                amount = amount,
                at = at,
                note = tokens.getOrNull(noteIndex)?.trim().orEmpty(),
            )
        }

        if (doses.isEmpty()) return failure("no usable rows")
        return Result.success(
            ParsedImport(
                doses = doses.sortedBy { it.at },
                names = doses.map { it.name }.distinct().sorted(),
                skippedRows = skipped,
                source = format,
            ),
        )
    }

    /** ISO with or without an offset; a bare local time is read in the device zone. */
    private fun parseTime(raw: String): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        return runCatching { Instant.parse(text).toEpochMilli() }
            .recoverCatching { java.time.OffsetDateTime.parse(text).toInstant().toEpochMilli() }
            .recoverCatching {
                LocalDateTime.parse(text, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }
            .getOrNull()
    }

    private fun failure(message: String): Result<ParsedImport> =
        Result.failure(IllegalArgumentException(message))

    /** Minimal CSV splitter: quotes, doubled quotes, commas inside quotes. */
    internal fun splitCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        while (index < line.length) {
            val char = line[index]
            when {
                quoted && char == '"' && line.getOrNull(index + 1) == '"' -> {
                    field.append('"')
                    index++
                }
                char == '"' -> quoted = !quoted
                char == ',' && !quoted -> {
                    out += field.toString()
                    field.setLength(0)
                }
                else -> field.append(char)
            }
            index++
        }
        out += field.toString()
        return out
    }
}
