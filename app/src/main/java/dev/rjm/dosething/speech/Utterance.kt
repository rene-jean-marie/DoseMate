package dev.rjm.dosething.speech

import dev.rjm.dosething.model.Substance

/**
 * What one spoken phrase contained. [amount] is null when nothing numeric was heard, and
 * [substance] is null when the phrase did not name one — the sheet keeps its current choice then.
 */
data class Utterance(
    val substance: Substance?,
    val amount: Double?,
    val repeat: Boolean,
)

/**
 * Tolerant, offline parser for log phrases. Pure Kotlin so it can be unit tested without a
 * recogniser, and forgiving on purpose: recognition returns "one point two" as often as "1.2",
 * and "another one point two" as often as "again".
 *
 * Anything it cannot make sense of comes back empty rather than guessing a number.
 */
object UtteranceParser {

    private val digitWords = mapOf(
        "zero" to "0",
        "oh" to "0",
        "o" to "0",
        "one" to "1",
        "two" to "2",
        "three" to "3",
        "four" to "4",
        "five" to "5",
        "six" to "6",
        "seven" to "7",
        "eight" to "8",
        "nine" to "9",
    )

    private val numberWords = mapOf(
        "ten" to "10",
        "eleven" to "11",
        "twelve" to "12",
        "thirteen" to "13",
        "fourteen" to "14",
        "fifteen" to "15",
        "sixteen" to "16",
        "seventeen" to "17",
        "eighteen" to "18",
        "nineteen" to "19",
        "twenty" to "20",
    )

    private val repeatWords = setOf("same", "again", "another", "repeat", "more")

    private val gblWords = setOf("gbl", "gee", "ghb", "liquid")
    private val methWords = setOf("meth", "methamphetamine", "speed", "crystal")

    private val literalDecimal = Regex("^(\\d*)\\.(\\d+)$")

    private sealed interface Token {
        data class Digits(val text: String, val single: Boolean) : Token
        data object Point : Token
        data class SubstanceWord(val substance: Substance) : Token
        data object Repeat : Token
        data object Other : Token
    }

    fun parse(text: String): Utterance {
        val tokens = tokenize(text)
        val substance = tokens.filterIsInstance<Token.SubstanceWord>().firstOrNull()?.substance
        val repeat = tokens.any { it is Token.Repeat }
        return Utterance(substance = substance, amount = amount(tokens), repeat = repeat)
    }

    private fun tokenize(raw: String): List<Token> {
        val cleaned = raw.lowercase()
            .replace(Regex("[^a-z0-9.\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return emptyList()

        val tokens = mutableListOf<Token>()
        cleaned.split(' ').forEach { part ->
            val decimal = literalDecimal.find(part)
            when {
                part == "point" -> tokens += Token.Point
                decimal != null -> {
                    val whole = decimal.groupValues[1].ifEmpty { "0" }
                    val fraction = decimal.groupValues[2]
                    tokens += Token.Digits(whole, whole.length <= 1)
                    tokens += Token.Point
                    tokens += Token.Digits(fraction, fraction.length <= 1)
                }
                part.toDoubleOrNull() != null -> tokens += Token.Digits(part, part.length <= 1)
                digitWords[part] != null -> tokens += Token.Digits(digitWords.getValue(part), true)
                numberWords[part] != null -> tokens += Token.Digits(numberWords.getValue(part), false)
                part in gblWords -> tokens += Token.SubstanceWord(Substance.GBL)
                part in methWords -> tokens += Token.SubstanceWord(Substance.METH)
                part in repeatWords -> tokens += Token.Repeat
                else -> tokens += Token.Other
            }
        }
        return tokens
    }

    /** Reads the first number-like run: "point oh five" → 0.05, "one five" → 1.5. */
    private fun amount(tokens: List<Token>): Double? {
        val pointAt = tokens.indexOfFirst { it is Token.Point }
        if (pointAt >= 0) {
            val whole = tokens.take(pointAt).takeLastWhile { it is Token.Digits }
                .joinToString("") { (it as Token.Digits).text }
            val fraction = tokens.drop(pointAt + 1).takeWhile { it is Token.Digits }
                .joinToString("") { (it as Token.Digits).text }
            if (whole.isEmpty() && fraction.isEmpty()) return null
            return "${whole.ifEmpty { "0" }}.${fraction.ifEmpty { "0" }}".toDoubleOrNull()
                ?.takeIf { it > 0.0 }
        }

        val runs = mutableListOf<MutableList<Token.Digits>>()
        var current: MutableList<Token.Digits>? = null
        tokens.forEach { token ->
            if (token is Token.Digits) {
                if (current == null) {
                    current = mutableListOf<Token.Digits>().also { runs += it }
                }
                current!! += token
            } else {
                current = null
            }
        }
        val run = runs.maxByOrNull { it.size } ?: return null

        val digits = run.joinToString("") { it.text }
        // Single digits spoken in a row are a decimal reading out loud: "one five" is 1.5.
        val value = if (run.size > 1 && run.all { it.single }) {
            "${digits.first()}.${digits.drop(1)}".toDoubleOrNull()
        } else {
            digits.toDoubleOrNull()
        }
        return value?.takeIf { it > 0.0 }
    }
}
