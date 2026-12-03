package dev.rjm.dosething.data.exporter

import dev.rjm.dosething.data.DoseEvent
import java.time.Instant

/**
 * This app's own export. The header is the one the importer understands, so an export can be
 * read straight back in.
 */
object DoseCsvWriter {

    fun write(events: List<DoseEvent>): String = buildString {
        appendLine("substance,route,amount,at,source,note")
        events.sortedBy { it.at }.forEach { event ->
            appendLine(
                listOf(
                    event.substance,
                    event.route,
                    event.amount.toString(),
                    Instant.ofEpochMilli(event.at).toString(),
                    event.source,
                    event.note.orEmpty(),
                ).joinToString(",") { csvEscape(it) },
            )
        }
    }

    private fun csvEscape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
}
