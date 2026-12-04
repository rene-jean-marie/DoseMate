package dev.rjm.dosething

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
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
import dev.rjm.dosething.data.exporter.DoseCsvWriter
import dev.rjm.dosething.data.importer.DoseCsvReader
import dev.rjm.dosething.data.importer.ImportMapping
import dev.rjm.dosething.data.importer.ParsedImport
import dev.rjm.dosething.data.toDose
import dev.rjm.dosething.history.Compliance
import dev.rjm.dosething.history.DepthBucket
import dev.rjm.dosething.history.Session
import dev.rjm.dosething.history.SessionStat
import dev.rjm.dosething.history.StatsEngine
import dev.rjm.dosething.history.toSessions
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Profile
import dev.rjm.dosething.model.Route
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.log.LogFunnel
import dev.rjm.dosething.log.LogRequest
import dev.rjm.dosething.log.PendingLog
import dev.rjm.dosething.log.PresetStore
import dev.rjm.dosething.model.defaults
import dev.rjm.dosething.web.WebStatsController
import dev.rjm.dosething.web.WebStatsUi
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
    data class Amount(val substance: Substance, val seed: Double? = null) : Sheet
    data class Settings(val substance: Substance) : Sheet
    data class Speech(val substance: Substance = Substance.GBL) : Sheet
    data object None : Sheet
}

sealed interface Nav {
    data object Clock : Nav
    data object History : Nav
    data object Stats : Nav
    data object Import : Nav
    data class Session(val substance: Substance, val key: Long) : Nav
}

sealed interface ImportState {
    data object Idle : ImportState
    data class Review(val parsed: ParsedImport, val mapping: ImportMapping) : ImportState
    data class Done(val imported: Int, val skipped: Int) : ImportState
    data class Failed(val message: String) : ImportState
}

data class SubstanceUi(
    val substance: Substance,
    val profile: Profile,
    val state: ClockState,
    val patterns: Patterns,
    val last: DoseEvent?,
)

data class StatsUi(
    val compliance: Compliance,
    val depth: List<DepthBucket>,
    val sessions: List<SessionStat>,
    val nightSessions: Int,
    val amounts: List<Pair<Int, Double>>,
    val recovery: List<Double>,
)

/** [restore] true when the bar offers to put a deleted dose back, false when it undoes a log. */
data class UndoEntry(val event: DoseEvent, val restore: Boolean)

data class ClockUi(
    val now: Long,
    val cards: List<SubstanceUi>,
    val undo: UndoEntry?,
    val sheet: Sheet = Sheet.None,
    val nav: Nav = Nav.Clock,
    val sessions: Map<Substance, List<Session>> = emptyMap(),
    val stats: Map<Substance, StatsUi> = emptyMap(),
    val openSession: Session? = null,
    val import: ImportState = ImportState.Idle,
    val doseCount: Int = 0,
    /** An in-app log counting down; nothing written yet. */
    val pending: PendingLog? = null,
    val presets: Map<Substance, List<Double>> = emptyMap(),
)

private data class Core(
    val now: Long,
    val events: List<DoseEvent>,
    val profiles: Map<Substance, Profile>,
)

class ClockViewModel(
    application: Application,
    private val repository: DoseRepository,
    private val profiles: ProfileRepository,
    private val presets: PresetStore,
    private val appContext: Context,
) : AndroidViewModel(application) {

    private val ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000)
        }
    }

    private val undo = MutableStateFlow<UndoEntry?>(null)
    private val sheet = MutableStateFlow<Sheet>(Sheet.None)
    private val nav = MutableStateFlow<Nav>(Nav.Clock)
    private val importing = MutableStateFlow<ImportState>(ImportState.Idle)
    private val pendingLog = MutableStateFlow<PendingLog?>(null)
    private var undoJob: Job? = null
    private var pendingJob: Job? = null

    private val core = combine(ticker, repository.observeAll(), profiles.observe()) { now, events, profileMap ->
        Core(now, events, profileMap)
    }

    private data class Parts(
        val undo: UndoEntry?,
        val sheet: Sheet,
        val nav: Nav,
        val import: ImportState,
        val pending: PendingLog? = null,
        val presets: Map<Substance, List<Double>> = emptyMap(),
    )

    private val parts = combine(undo, sheet, nav, importing, pendingLog) { undoEvent, openSheet, destination, importState, pending ->
        Parts(undoEvent, openSheet, destination, importState, pending)
    }.combine(presets.observe()) { current, presetMap -> current.copy(presets = presetMap) }

    val ui: StateFlow<ClockUi> = core
        .combine(parts) { current, extras -> render(current, extras) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyClock())

    /** Owned by the service; the stub screen only reads it. */
    val webStats: StateFlow<WebStatsUi> = WebStatsController.state

    private fun render(core: Core, parts: Parts): ClockUi {
        val bySubstance = core.events.groupBy { it.substance }
        val cards = Substance.ordered().map { substance ->
            val own = bySubstance[substance.name].orEmpty()
            val profile = core.profiles[substance] ?: substance.defaults()
            SubstanceUi(
                substance = substance,
                profile = profile,
                state = ClockEngine.evaluate(core.now, profile, own.map { it.toDose() }),
                patterns = PatternEngine.derive(substance, profile.usualDose, own.map { it.toDose() }, core.now),
                last = own.firstOrNull(),
            )
        }

        val sessions = Substance.ordered().associateWith { substance ->
            substance.toSessions(core.events)
        }

        val stats = Substance.ordered().associateWith { substance ->
            val own = sessions[substance].orEmpty().takeLast(400)
            val profile = core.profiles[substance] ?: substance.defaults()
            StatsUi(
                compliance = StatsEngine.compliance(own, profile),
                depth = StatsEngine.depthHistogram(own),
                sessions = StatsEngine.sessionStats(own),
                nightSessions = StatsEngine.nightSessions(own),
                amounts = StatsEngine.amountScatter(own),
                recovery = StatsEngine.recoveryHours(own),
            )
        }

        val open = (parts.nav as? Nav.Session)
            ?.let { ref -> sessions[ref.substance]?.firstOrNull { it.key == ref.key } }

        return ClockUi(
            now = core.now,
            cards = cards,
            undo = parts.undo,
            sheet = parts.sheet,
            nav = parts.nav,
            sessions = sessions,
            stats = stats,
            openSession = open,
            import = parts.import,
            doseCount = sessions.values.sumOf { list -> list.sumOf { it.count } },
            pending = parts.pending,
            presets = parts.presets,
        )
    }

    /**
     * In-app logging. Goes through [LogFunnel], which fires the haptic and arms a five second
     * [PendingLog]; nothing is written until the bar drains, and cancelling writes nothing.
     */
    fun log(substance: Substance, amount: Double, source: DoseSource = DoseSource.CHOSEN) {
        val request = LogRequest(substance, amount, profileOr(substance).route, source)

        pendingJob?.cancel()
        pendingLog.value = LogFunnel.arm(getApplication(), request)
        pendingJob = viewModelScope.launch {
            while (true) {
                delay(60)
                val current = pendingLog.value ?: return@launch
                val next = current.drain(SystemClock.uptimeMillis())
                if (!next.expired) {
                    pendingLog.value = next
                    continue
                }
                pendingLog.value = null
                write(next.request)
                return@launch
            }
        }
    }

    /** A preset chip: still in-app, so still armed and still cancellable. */
    fun logPreset(substance: Substance, amount: Double) = log(substance, amount, DoseSource.PRESET)

    fun togglePreset(substance: Substance, amount: Double) = presets.toggle(substance, amount)

    fun presetsFor(substance: Substance): List<Double> = presets.read(substance)

    /** Write the armed log now instead of waiting for the bar. */
    fun commitPending() {
        val current = pendingLog.value ?: return
        pendingJob?.cancel()
        pendingLog.value = null
        viewModelScope.launch { write(current.request) }
    }

    /** Take the armed log back; nothing is written. */
    fun cancelPending() {
        if (pendingLog.value == null) return
        pendingJob?.cancel()
        pendingLog.value = null
        LogFunnel.cancelFeedback(getApplication())
    }

    private suspend fun write(request: LogRequest) {
        val id = repository.log(
            substance = request.substance,
            amount = request.amount,
            route = request.route,
            source = request.source,
        )
        showUndo(
            UndoEntry(
                event = DoseEvent(
                    id = id,
                    substance = request.substance.name,
                    route = request.route.name,
                    amount = request.amount,
                    at = System.currentTimeMillis(),
                    source = request.source.name,
                ),
                restore = false,
            ),
        )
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
                    source = DoseSource.RESTORED,
                )
            } else {
                repository.undo(entry.event.id)
            }
        }
    }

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

    /** Open the amount sheet at a given amount (a widget/notification seed) or the usual dose. */
    fun openAmount(substance: Substance, seed: Double? = null) {
        nav.value = Nav.Clock
        sheet.value = Sheet.Amount(substance, seed)
    }

    fun go(nav: Nav) {
        this.nav.value = nav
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

    fun reviewImport(text: String) {
        val parsed = DoseCsvReader.parse(text)
        importing.value = parsed.fold(
            onSuccess = { ImportState.Review(it, ImportMapping.guess(it.names)) },
            onFailure = { ImportState.Failed(it.message ?: "could not read the file") },
        )
        nav.value = Nav.Import
    }

    fun mapName(name: String, substance: Substance?) {
        val state = importing.value as? ImportState.Review ?: return
        importing.value = state.copy(mapping = state.mapping.with(name, substance))
    }

    fun commitImport() {
        val state = importing.value as? ImportState.Review ?: return
        viewModelScope.launch {
            val accepted = state.mapping.accepted(state.parsed.doses)
            val written = repository.importDoses(accepted)
            // stay on the screen: the summary is the only confirmation the user gets
            importing.value = ImportState.Done(
                imported = written,
                skipped = state.parsed.doses.size - written + state.parsed.skippedRows,
            )
        }
    }

    fun resetImport() {
        importing.value = ImportState.Idle
    }

    suspend fun exportCsv(): String = DoseCsvWriter.write(repository.allForExport())

    fun clearAll(includingSettings: Boolean) {
        viewModelScope.launch {
            repository.clearAll()
            if (includingSettings) profiles.resetAll()
            importing.value = ImportState.Idle
            nav.value = Nav.Clock
        }
    }

    fun seedDemo() {
        viewModelScope.launch { repository.seedDemo() }
    }

    fun shiftDose(id: Long, at: Long) {
        viewModelScope.launch { repository.shiftTime(id, at) }
    }

    fun startWebStats() = WebStatsController.start(appContext)

    fun stopWebStats() = WebStatsController.stop(appContext)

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
        presets = Substance.ordered().associateWith { presets.read(it) },
    )

    companion object {
        fun factory(container: DoseThingApp.Container, application: Application) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ClockViewModel(
                    application = application,
                    repository = container.repository,
                    profiles = container.profiles,
                    presets = container.presets,
                    appContext = application.applicationContext,
                ) as T

        }
    }
}
