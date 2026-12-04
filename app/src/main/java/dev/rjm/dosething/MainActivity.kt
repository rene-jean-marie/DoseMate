package dev.rjm.dosething

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.notify.ClockService
import dev.rjm.dosething.ui.ClockScreen
import dev.rjm.dosething.ui.HistoryScreen
import dev.rjm.dosething.ui.ImportScreen
import dev.rjm.dosething.ui.SessionScreen
import dev.rjm.dosething.ui.StatsScreen
import dev.rjm.dosething.ui.theme.DoseTheme
import dev.rjm.dosething.web.WebStatsUi

class MainActivity : ComponentActivity() {

    private var pendingSheet: Substance? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private var vmRef: ClockViewModel? = null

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

        askForNotifications()
        ClockService.start(this)
        pendingSheet = substanceFrom(intent)

        setContent {
            DoseTheme {
                val vm: ClockViewModel = viewModel(factory = ClockViewModel.factory(container, applicationContext))
                vmRef = vm
                val ui by vm.ui.collectAsStateWithLifecycle()
                val webStats by vm.webStats.collectAsStateWithLifecycle()
                ViewModelHolder.register(vm)

                pendingSheet?.let { substance ->
                    pendingSheet = null
                    vm.openSheet(Sheet.Amount(substance))
                }

                AppShell(
                    ui = ui,
                    vm = vm,
                    webStats = webStats,
                    onPickFile = { openCsv.launch(arrayOf("*/*")) },
                    onExport = { createCsv.launch("dosemate-export.csv") },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        substanceFrom(intent)?.let { ViewModelHolder.open(it) }
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun substanceFrom(intent: Intent?): Substance? =
        Substance.fromId(intent?.getStringExtra(EXTRA_OPEN_SUBSTANCE))

    companion object {
        const val EXTRA_OPEN_SUBSTANCE = "open_substance"

        private object ViewModelHolder {
            private var vm: ClockViewModel? = null

            fun register(model: ClockViewModel) {
                vm = model
            }

            fun open(substance: Substance) {
                vm?.go(Nav.Clock)
                vm?.openSheet(Sheet.Amount(substance))
            }
        }
    }
}

@Composable
private fun AppShell(
    ui: ClockUi,
    vm: ClockViewModel,
    webStats: WebStatsUi,
    onPickFile: () -> Unit,
    onExport: () -> Unit,
) {
    val nav = ui.nav
    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = nav is Nav.Clock,
                    onClick = { vm.go(Nav.Clock) },
                    icon = { Text("◷") },
                    label = { Text("Clock") },
                )
                NavigationBarItem(
                    selected = nav is Nav.History || nav is Nav.Session,
                    onClick = { vm.go(Nav.History) },
                    icon = { Text("▤") },
                    label = { Text("History") },
                )
                NavigationBarItem(
                    selected = nav is Nav.Stats,
                    onClick = { vm.go(Nav.Stats) },
                    icon = { Text("◑") },
                    label = { Text("Stats") },
                )
            }
        },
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
                    onRoute = vm::setRoute,
                    onOpenSheet = vm::openSheet,
                    onSaveProfile = vm::saveProfile,
                    onResetProfile = vm::resetProfile,
                    onSeedDemo = vm::seedDemo,
                )
            }
        }
    }
}
