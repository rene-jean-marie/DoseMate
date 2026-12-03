package dev.rjm.dosething

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.rjm.dosething.clock.ClockEngine
import dev.rjm.dosething.clock.ClockState
import dev.rjm.dosething.data.DoseEvent
import dev.rjm.dosething.data.DoseRepository
import dev.rjm.dosething.data.toDose
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

data class SubstanceUi(
    val substance: Substance,
    val route: Route,
    val state: ClockState,
    val last: DoseEvent?,
)

/** [restore] true when the bar offers to put a deleted dose back, false when it undoes a log. */
data class UndoEntry(val event: DoseEvent, val restore: Boolean)

data class ClockUi(
    val now: Long,
    val cards: List<SubstanceUi>,
    val undo: UndoEntry?,
    val sheetFor: Substance? = null,
)

class ClockViewModel(private val repository: DoseRepository) : ViewModel() {

    private val ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000)
        }
    }

    private val routes = MutableStateFlow<Map<Substance, Route>>(emptyMap())
    private val undo = MutableStateFlow<UndoEntry?>(null)
    private val sheet = MutableStateFlow<Substance?>(null)
    private var undoJob: Job? = null

    val ui: StateFlow<ClockUi> =
        combine(ticker, repository.observeAll(), routes, undo, sheet) { now, events, routeMap, undoEvent, sheetFor ->
            val bySubstance = events.groupBy { it.substance }
            val cards = Substance.ordered().map { substance ->
                val own = bySubstance[substance.name].orEmpty()
                SubstanceUi(
                    substance = substance,
                    route = routeMap[substance] ?: substance.defaultRoute,
                    state = ClockEngine.evaluate(now, substance, own.map { it.toDose() }),
                    last = own.firstOrNull(),
                )
            }
            ClockUi(now = now, cards = cards, undo = undoEvent, sheetFor = sheetFor)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyClock())

    fun log(substance: Substance, amount: Double) {
        val route = routes.value[substance] ?: substance.defaultRoute
        viewModelScope.launch {
            val id = repository.log(substance, amount, route)
            showUndo(
                UndoEntry(
                    event = DoseEvent(id = id, substance = substance.name, route = route.name, amount = amount, at = System.currentTimeMillis()),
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

    fun openSheet(substance: Substance?) {
        sheet.value = substance
    }

    fun dismissUndo() {
        undoJob?.cancel()
        undo.value = null
    }

    private fun showUndo(entry: UndoEntry) {
        undoJob?.cancel()
        undo.value = entry
        undoJob = viewModelScope.launch {
            delay(8_000)
            undo.value = null
        }
    }

    /** Long-press on a stack entry. Restorable, unlike deleting from a history screen. */
    fun delete(substance: Substance, id: Long, amount: Double, at: Long) {
        viewModelScope.launch {
            repository.undo(id)
            showUndo(
                UndoEntry(
                    event = DoseEvent(id = id, substance = substance.name, route = (routes.value[substance] ?: substance.defaultRoute).name, amount = amount, at = at),
                    restore = true,
                ),
            )
        }
    }

    fun setRoute(substance: Substance, route: Route) {
        routes.value = routes.value + (substance to route)
    }

    private fun emptyClock() = ClockUi(
        now = System.currentTimeMillis(),
        cards = Substance.ordered().map { substance ->
            SubstanceUi(
                substance = substance,
                route = substance.defaultRoute,
                state = ClockEngine.evaluate(System.currentTimeMillis(), substance, emptyList()),
                last = null,
            )
        },
        undo = null,
    )

    companion object {
        fun factory(container: DoseThingApp.Container) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ClockViewModel(container.repository) as T
        }
    }
}
