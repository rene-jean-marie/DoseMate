package dev.rjm.dosething.data.importer

import dev.rjm.dosething.model.Substance

/**
 * Which substance each name in the file means. Unmapped names are skipped, never guessed at
 * beyond an obvious match, so a stray "Omeprazol" cannot land on the GBL card.
 */
data class ImportMapping(val byName: Map<String, Substance?>) {

    val unmapped: List<String> get() = byName.filterValues { it == null }.keys.sorted()

    fun accepted(doses: List<ImportedDose>): List<Pair<Substance, ImportedDose>> =
        doses.mapNotNull { dose -> byName[dose.name]?.let { it to dose } }

    fun countFor(doses: List<ImportedDose>): Int = accepted(doses).size

    fun with(name: String, substance: Substance?): ImportMapping =
        copy(byName = byName + (name to substance))

    companion object {
        /** Obvious matches only: a name is mapped when it says so. */
        fun guess(names: List<String>): ImportMapping = ImportMapping(
            names.associateWith { name ->
                val lower = name.lowercase()
                when {
                    lower == "g" || "gbl" in lower -> Substance.GBL
                    "meth" in lower -> Substance.METH
                    else -> null
                }
            },
        )
    }
}
