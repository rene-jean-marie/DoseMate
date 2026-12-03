package dev.rjm.dosething

import dev.rjm.dosething.data.exporter.DoseCsvWriter
import dev.rjm.dosething.data.importer.DoseCsvReader
import dev.rjm.dosething.data.DoseEvent
import dev.rjm.dosething.data.importer.ImportMapping
import dev.rjm.dosething.model.Substance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DoseCsvTest {

    private val legacy = javaClass.classLoader!!.getResource("legacy-export.csv")!!.readText()

    @Test
    fun `legacy history rows are read with names amounts and times`() {
        val parsed = DoseCsvReader.parse(legacy).getOrThrow()
        assertEquals(28, parsed.doses.size)
        assertTrue(parsed.names.contains("G"))
        assertTrue(parsed.names.contains("Omeprazol"))
        assertEquals(parsed.doses.sortedBy { it.at }, parsed.doses)
    }

    @Test
    fun `a name that says nothing is left unmapped`() {
        val mapping = ImportMapping.guess(listOf("G", "GBL", "Meth", "Omeprazol", "Vitamina D"))
        assertEquals(Substance.GBL, mapping.byName["G"])
        assertEquals(Substance.GBL, mapping.byName["GBL"])
        assertEquals(Substance.METH, mapping.byName["Meth"])
        assertEquals(listOf("Omeprazol", "Vitamina D"), mapping.unmapped)
    }

    @Test
    fun `only mapped rows are accepted`() {
        val parsed = DoseCsvReader.parse(legacy).getOrThrow()
        val mapping = ImportMapping.guess(parsed.names)
        val accepted = mapping.accepted(parsed.doses)
        assertEquals(11, accepted.size)
        assertTrue(accepted.all { (substance, _) -> substance == Substance.GBL })
    }

    @Test
    fun `notes survive the import`() {
        val parsed = DoseCsvReader.parse(legacy).getOrThrow()
        assertTrue(parsed.doses.any { it.note.isNotBlank() })
    }

    @Test
    fun `an export reads back in`() {
        val events = listOf(
            DoseEvent(id = 1, substance = "GBL", route = "ORAL_DILUTED", amount = 1.2, at = 1_700_000_000_000, source = "CHOSEN", note = "diluted, with food"),
            DoseEvent(id = 2, substance = "METH", route = "SMOKED", amount = 0.05, at = 1_700_000_100_000, source = "WIDGET"),
        )
        val parsed = DoseCsvReader.parse(DoseCsvWriter.write(events)).getOrThrow()
        assertEquals(ParsedFormat.DOSEMATE, ParsedFormat.valueOf(parsed.source.name))
        assertEquals(2, parsed.doses.size)
        assertEquals(1.2, parsed.doses.first().amount, 0.0001)
        assertEquals("diluted, with food", parsed.doses.first().note)
    }

    @Test
    fun `quoted commas and doubled quotes split correctly`() {
        val tokens = DoseCsvReader.splitCsvLine("a,\"b,c\",\"say \"\"hi\"\"\",d")
        assertEquals(listOf("a", "b,c", "say \"hi\"", "d"), tokens)
    }

    @Test
    fun `a file without a history section fails`() {
        val result = DoseCsvReader.parse("# something\nfoo,bar\n1,2")
        assertTrue(result.isFailure)
        assertNotNull(result.exceptionOrNull())
    }

    @Test
    fun `rows with an unusable amount are counted and dropped`() {
        val text = "# PillMate CSV v1\n[HISTORY]\nid,medicationName,quantity,timestampIso\n1,G,1.2,2026-11-29T21:07\n2,G,abc,2026-11-29T22:00\n3,G,1.0,2026-11-29T23:00\n"
        val parsed = DoseCsvReader.parse(text).getOrThrow()
        assertEquals(2, parsed.doses.size)
        assertEquals(1, parsed.skippedRows)
    }

    private enum class ParsedFormat { LEGACY_PILLMATE, DOSEMATE }
}
