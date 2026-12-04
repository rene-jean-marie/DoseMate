package dev.rjm.dosething.log

import android.content.SharedPreferences
import dev.rjm.dosething.model.Substance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlin.math.roundToLong

/**
 * Four amounts per substance, one tap away under the dial.
 *
 * Presets are a shortcut, not a setting: they start at the usual dose and its neighbours, and the
 * settings sheet can add or remove the amount in front of you.
 */
class PresetStore(private val prefs: SharedPreferences) {

    private val revision = MutableStateFlow(0)

    fun observe(): Flow<Map<Substance, List<Double>>> = revision.map { all() }

    fun all(): Map<Substance, List<Double>> =
        Substance.ordered().associateWith { read(it) }

    fun read(substance: Substance): List<Double> {
        val stored = prefs.getString(key(substance), null)
        val values = stored?.split(',')?.mapNotNull { it.toDoubleOrNull() }
        return if (values.isNullOrEmpty()) defaults(substance) else values.take(MAX).map { round(substance, it) }
    }

    /** New amount at the front; an existing one moves to the front; the fifth falls off. */
    fun add(substance: Substance, amount: Double) {
        val next = (listOf(round(substance, amount)) + read(substance).filter { it != round(substance, amount) })
            .take(MAX)
        write(substance, next)
    }

    fun remove(substance: Substance, amount: Double) {
        val next = read(substance).filter { it != round(substance, amount) }
        write(substance, next)
    }

    fun toggle(substance: Substance, amount: Double) {
        if (read(substance).any { it == round(substance, amount) }) remove(substance, amount)
        else add(substance, amount)
    }

    fun reset(substance: Substance) {
        prefs.edit().remove(key(substance)).apply()
        bump()
    }

    private fun write(substance: Substance, values: List<Double>) {
        prefs.edit().putString(key(substance), values.joinToString(",")).apply()
        bump()
    }

    private fun bump() {
        revision.value = revision.value + 1
    }

    private fun key(substance: Substance) = "presets_${substance.name}"

    private fun round(substance: Substance, amount: Double): Double =
        (amount / substance.step).roundToLong().coerceAtLeast(1) * substance.step

    /** Around the usual dose: itself, then one step either side, then two up. */
    private fun defaults(substance: Substance): List<Double> {
        val usual = round(substance, substance.usualDose)
        return listOf(usual, usual + substance.step, (usual - substance.step).coerceAtLeast(substance.step), usual + 2 * substance.step)
            .distinct()
            .take(MAX)
    }

    private companion object {
        const val MAX = 4
    }
}
