package dev.rjm.dosething

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.rjm.dosething.clock.ClockEngine
import dev.rjm.dosething.clock.ClockState
import dev.rjm.dosething.clock.PatternEngine
import dev.rjm.dosething.clock.Patterns
import dev.rjm.dosething.data.DoseEvent
import dev.rjm.dosething.data.DoseRepository
import dev.rjm.dosething.data.ProfileRepository
import dev.rjm.dosething.data.toDose
import dev.rjm.dosething.model.Profile
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.defaults
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface Sheet {
    data class Amount(val substance: Substance) : Sheet
    data class Settings(val substance: Substance) : Sheet
    data object None : Sheet
}

data class SubstanceUi(
    val substance: Substance,
    val profile: Profile,
    val state: ClockState,
    val patterns: Patterns,
    val last: DoseEvent?,
)

/** [restore] true when the bar offers to put a deleted dose back, false when it undoes a log. */
data class UndoEntry(val event: DoseEvent, val restore: Boolean)

data class ClockUi(
    val now: Long,
    val cards: List<SubstanceUi>,
    val undo: UndoEntry?,
    val sheet: Sheet = Sheet.None,
)

class ClockViewModel(
    private val repository: DoseRepository,
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000)
        }
    }

    private val undo = MutableStateFlow<UndoEntry?>(null)
    private val sheet = MutableStateFlow<Sheet>(Sheet.None)
    private var undoJob: Job? = null

    val ui: StateFlow<ClockUi> =
        combine(
            ticker,
            repository.observeAll(),
            profiles.observe(),
            undo,
            sheet,
        ) { now, events, profileMap, undoEvent, openSheet ->
            val bySubstance = events.groupBy { it.substance }
            val cards = Substance.ordered().map { substance ->
                val own = bySubstance[substance.name].orEmpty()
                val profile = profileMap[substance] ?: substance.defaults()
                SubstanceUi(
                    substance = substance,
                    profile = profile,
                    state = ClockEngine.evaluate(now, profile, own.map { it.toDose() }),
                    patterns = PatternEngine.derive(
                        substance = substance,
                        fallbackUsual = profile.usualDose,
                        doses = own.map { it.toDose() },
                        now = now,
                    ),
                    last = own.firstOrNull(),
                )
            }
            ClockUi(now = now, cards = cards, undo = undoEvent, sheet = openSheet)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyClock())

    fun log(substance: Substance, amount: Double) {
        val profile = profileOr(substance)
        viewModelScope.launch {
            val id = repository.log(substance, amount, profile.route)
            showUndo(
                UndoEntry(
                    event = DoseEvent(
                        id = id,
                        substance = substance.name,
                        route = profile.route.name,
                        amount = amount,
                        at = System.currentTimeMillis(),
                    ),
                    restore = false,
                ),
            )
        }
    }

    fun undoLast() {
        val entry = undo.value ?: return
        undo.value = null
        viewModelScope.launch {
            if (entry.restore) {
                repository.log(
                    substance = Substance.fromId(entry.event.substance) ?: return@launch,
                    amount = entry.event.amount,
                    route = Route.fromId(entry.event.route),
                    at = entry.event.at,
                )
            } else {
                repository.undo(entry.event.id)
            }
        }
    }

    /** Long-press on a stack entry. Restorable, unlike deleting from a history screen. */
    fun delete(substance: Substance, id: Long, amount: Double, at: Long) {
        viewModelScope.launch {
            repository.undo(id)
            showUndo(
                UndoEntry(
                    event = DoseEvent(
                        id = id,
                        substance = substance.name,
                        route = profileOr(substance).route.name,
                        amount = amount,
                        at = at,
                    ),
                    restore = true,
                ),
            )
        }
    }

    fun openSheet(sheet: Sheet) {
        this.sheet.value = sheet
    }

    fun dismissUndo() {
        undoJob?.cancel()
        undo.value = null
    }

    fun setRoute(substance: Substance, route: Route) {
        viewModelScope.launch { profiles.save(profileOr(substance).copy(route = route)) }
    }

    fun saveProfile(profile: Profile) {
        viewModelScope.launch { profiles.save(profile) }
    }

    fun resetProfile(substance: Substance) {
        viewModelScope.launch { profiles.reset(substance) }
    }

    /** The live profile, so a route change is written to the same record the clock reads. */
    private fun profileOr(substance: Substance): Profile =
        ui.value.cards.firstOrNull { it.substance == substance }?.profile ?: substance.defaults()

    private fun showUndo(entry: UndoEntry) {
        undoJob?.cancel()
        undo.value = entry
        undoJob = viewModelScope.launch {
            delay(8_000)
            undo.value = null
        }
    }

    private fun emptyClock() = ClockUi(
        now = System.currentTimeMillis(),
        cards = Substance.ordered().map { substance ->
            val profile = substance.defaults()
            SubstanceUi(
                substance = substance,
                profile = profile,
                state = ClockEngine.evaluate(System.currentTimeMillis(), profile, emptyList()),
                patterns = Patterns(null, null, null, false),
                last = null,
            )
        },
        undo = null,
        sheet = Sheet.None,
    )

    companion object {
        fun factory(container: DoseThingApp.Container) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ClockViewModel(container.repository, container.profiles) as T
        }
    }
}
