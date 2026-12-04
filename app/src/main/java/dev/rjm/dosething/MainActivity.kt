package dev.rjm.dosething

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.rjm.dosething.log.LogFunnel
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount
import dev.rjm.dosething.nfc.TagWriter
import dev.rjm.dosething.notify.ClockService
import dev.rjm.dosething.ui.ClockScreen
import dev.rjm.dosething.ui.HistoryScreen
import dev.rjm.dosething.ui.ImportScreen
import dev.rjm.dosething.ui.SessionScreen
import dev.rjm.dosething.ui.StatsScreen
import dev.rjm.dosething.ui.theme.DoseTheme
import dev.rjm.dosething.ui.theme.Panel
import dev.rjm.dosething.web.WebStatsUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private var pendingSheet: Substance? = null
    private var pendingOpen: Pair<Substance, Double?>? = null
    private var pendingFire: Pair<Substance, Double?>? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private var vmRef: ClockViewModel? = null
    private lateinit var tagWriter: TagWriter

    private var tagStatus by mutableStateOf<String?>(null)

    private var lastVolumeUp = 0L

    private val openCsv = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val vm = vmRef ?: return@registerForActivityResult
        uri ?: return@registerForActivityResult
        lifecycleScope.launch(Dispatchers.IO) {
            val text = runCatching {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            withContext(Dispatchers.Main) {
                if (text == null) vm.reviewImport("") else vm.reviewImport(text)
            }
        }
    }

    private val createCsv = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val vm = vmRef ?: return@registerForActivityResult
        uri ?: return@registerForActivityResult
        lifecycleScope.launch(Dispatchers.IO) {
            val csv = vm.exportCsv()
            runCatching {
                contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as DoseThingApp).container
        tagWriter = TagWriter(this)

        askForNotifications()
        ClockService.start(this)

        consume(intent, fromLaunch = true)

        setContent {
            DoseTheme {
                val vm: ClockViewModel = viewModel(factory = ClockViewModel.factory(container, application))
                vmRef = vm
                val ui by vm.ui.collectAsStateWithLifecycle()
                val webStats by vm.webStats.collectAsStateWithLifecycle()
                ViewModelHolder.register(vm)

                pendingSheet?.let { substance ->
                    pendingSheet = null
                    vm.openSheet(Sheet.Amount(substance))
                }
                pendingOpen?.let { (substance, seed) ->
                    pendingOpen = null
                    vm.openAmount(substance, seed)
                }
                pendingFire?.let { (substance, amount) ->
                    pendingFire = null
                    fire(substance, amount, DoseSource.NFC)
                }

                AppShell(
                    ui = ui,
                    vm = vm,
                    tagStatus = tagStatus,
                    webStats = webStats,
                    onPickFile = { openCsv.launch(arrayOf("*/*")) },
                    onExport = { createCsv.launch("dosemate-export.csv") },
                    onWriteTag = { writeTag(vm) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (tagWriter.handle(intent)) return
        consume(intent, fromLaunch = false)
    }

    override fun onStop() {
        tagWriter.disarm()
        super.onStop()
    }

    /**
     * Volume-up twice starts a log of the last GBL amount while the app is focused. The first
     * press is left alone so the volume still moves; the second is swallowed.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            val now = SystemClock.uptimeMillis()
            if (now - lastVolumeUp < DOUBLE_PRESS_MS) {
                lastVolumeUp = 0L
                fire(Substance.GBL, null, DoseSource.MEDIA)
                return true
            }
            lastVolumeUp = now
        }
        return super.onKeyDown(keyCode, event)
    }

    /**
     * Routes an inbound intent: a notification's "Amount…" seed, a shortcut, or an NFC URI. NFC
     * and shortcuts are external paths, so they write immediately; the seed only opens the sheet.
     */
    private fun consume(intent: Intent?, fromLaunch: Boolean) {
        if (intent == null) return

        val substance = Substance.fromId(intent.getStringExtra(EXTRA_OPEN_SUBSTANCE))
        if (substance != null) {
            if (intent.hasExtra(EXTRA_AMOUNT_SEED)) {
                val seed = intent.getDoubleExtra(EXTRA_AMOUNT_SEED, substance.usualDose)
                openAmount(substance, seed, fromLaunch)
            } else {
                openSheet(Sheet.Amount(substance), fromLaunch)
            }
            return
        }

        fromShortcut(intent)?.let { (target, amount) ->
            fire(target, amount, DoseSource.SHORTCUT)
            return
        }

        fromUri(intent.data)?.let { (target, amount) ->
            fire(target, amount, DoseSource.NFC)
        }
    }

    private fun fromShortcut(intent: Intent): Pair<Substance, Double?>? {
        if (intent.action != ACTION_LOG) return null
        val target = Substance.fromId(intent.getStringExtra(EXTRA_OPEN_SUBSTANCE)) ?: return null
        return target to null
    }

    private fun fromUri(data: Uri?): Pair<Substance, Double?>? {
        if (data == null || data.scheme != "dosemate" || data.host != "log") return null
        val target = Substance.fromId(data.getQueryParameter("substance")) ?: return null
        val amount = data.getQueryParameter("amount")?.toDoubleOrNull()?.takeIf { it > 0.0 }
        return target to amount
    }

    private fun openSheet(sheet: Sheet, fromLaunch: Boolean) {
        val vm = vmRef
        if (vm == null || fromLaunch) {
            pendingSheet = (sheet as? Sheet.Amount)?.substance
            return
        }
        vm.openSheet(sheet)
    }

    private fun openAmount(substance: Substance, seed: Double?, fromLaunch: Boolean) {
        val vm = vmRef
        if (vm == null || fromLaunch) {
            pendingOpen = substance to seed
            return
        }
        vm.openAmount(substance, seed)
    }

    /** External log: writes immediately through the funnel and leaves the undo notification. */
    private fun fire(substance: Substance, amount: Double?, source: DoseSource) {
        val app = application as DoseThingApp
        lifecycleScope.launch(Dispatchers.IO) {
            LogFunnel.fire(app, substance, amount, source)
        }
    }

    private fun writeTag(vm: ClockViewModel) {
        if (tagWriter.armed) {
            tagWriter.disarm()
            tagStatus = null
            return
        }
        val substance = Substance.GBL
        val amount = vm.lastAmount(substance) ?: substance.usualDose
        tagWriter.arm(TagWriter.uri(substance.name, amount)) { status -> tagStatus = status }
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        const val EXTRA_OPEN_SUBSTANCE = "open_substance"
        const val EXTRA_AMOUNT_SEED = "amount_seed"
        const val ACTION_LOG = "dev.rjm.dosething.action.LOG"
        private const val DOUBLE_PRESS_MS = 800L
    }
}

@Composable
private fun AppShell(
    ui: ClockUi,
    vm: ClockViewModel,
    tagStatus: String?,
    webStats: WebStatsUi,
    onPickFile: () -> Unit,
    onExport: () -> Unit,
    onWriteTag: () -> Unit,
) {
    val nav = ui.nav
    Scaffold(
        containerColor = Panel.Ground,
        bottomBar = { TabBar(nav = nav, onGo = vm::go) },
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (nav) {
                is Nav.Session -> {
                    val session = ui.openSession
                    val card = ui.cards.firstOrNull { it.substance == (session?.substance) }
                    if (session != null && card != null) {
                        SessionScreen(
                            session = session,
                            profile = card.profile,
                            now = ui.now,
                            onBack = { vm.go(Nav.History) },
                            onDelete = { id, amount, at -> vm.delete(session.substance, id, amount, at) },
                            onShift = vm::shiftDose,
                        )
                    }
                }

                is Nav.Stats -> StatsScreen(
                    state = webStats,
                    onStart = vm::startWebStats,
                    onStop = vm::stopWebStats,
                )

                is Nav.Import -> ImportScreen(
                    state = ui.import,
                    doseCount = ui.doseCount,
                    onPickFile = onPickFile,
                    onMap = vm::mapName,
                    onCommit = vm::commitImport,
                    onExport = onExport,
                    onReset = vm::resetImport,
                    onClearAll = vm::clearAll,
                )

                is Nav.History -> HistoryScreen(
                    ui = ui,
                    onOpen = { substance, key -> vm.go(Nav.Session(substance, key)) },
                    onSeedDemo = vm::seedDemo,
                    onImport = { vm.go(Nav.Import) },
                )

                is Nav.Clock -> ClockScreen(
                    ui = ui,
                    onLog = vm::log,
                    onDelete = vm::delete,
                    onUndo = vm::undoLast,
                    onDismissUndo = vm::dismissUndo,
                    onCommitPending = vm::commitPending,
                    onCancelPending = vm::cancelPending,
                    onRoute = vm::setRoute,
                    onOpenSheet = vm::openSheet,
                    onTogglePreset = vm::togglePreset,
                    onSaveProfile = vm::saveProfile,
                    onResetProfile = vm::resetProfile,
                    onSeedDemo = vm::seedDemo,
                    tagStatus = tagStatus,
                    onWriteTag = onWriteTag,
                )
            }
        }
    }
}

/** Hairline tab rail: no Material pill, a 2dp rule under the live tab instead. */
@Composable
private fun TabBar(nav: Nav, onGo: (Nav) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().background(Panel.Ground)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Panel.Hairline))
        Row(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            Tab(
                label = "CLOCK",
                selected = nav is Nav.Clock,
                onClick = { onGo(Nav.Clock) },
            )
            Tab(
                label = "HISTORY",
                selected = nav is Nav.History || nav is Nav.Session,
                onClick = { onGo(Nav.History) },
            )
            Tab(
                label = "STATS",
                selected = nav is Nav.Stats,
                onClick = { onGo(Nav.Stats) },
            )
        }
    }
}

@Composable
private fun RowScope.Tab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .weight(1f)
            .height(58.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) Panel.Ink else Panel.Dim,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier
                .height(2.dp)
                .fillMaxWidth(if (selected) 0.35f else 0f)
                .background(Panel.Green),
        )
    }
}

/** Last logged amount of a substance, for tagging and seeds. */
private fun ClockViewModel.lastAmount(substance: Substance): Double? =
    ui.value.cards.firstOrNull { it.substance == substance }?.last?.amount

@Suppress("unused")
private fun amountLabel(substance: Substance, amount: Double) = substance.formatAmount(amount)
