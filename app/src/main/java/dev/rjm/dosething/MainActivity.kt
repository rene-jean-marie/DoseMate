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
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.notify.ClockService
import dev.rjm.dosething.ui.ClockScreen
import dev.rjm.dosething.ui.theme.DoseTheme

class MainActivity : ComponentActivity() {

    private var pendingSheet: Substance? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as DoseThingApp).container

        askForNotifications()
        ClockService.start(this)
        pendingSheet = substanceFrom(intent)

        setContent {
            DoseTheme {
                val vm: ClockViewModel = viewModel(factory = ClockViewModel.factory(container))
                val ui by vm.ui.collectAsStateWithLifecycle()
                ViewModelHolder.register(vm)

                pendingSheet?.let { substance ->
                    pendingSheet = null
                    vm.openSheet(Sheet.Amount(substance))
                }

                ClockScreen(
                    ui = ui,
                    onLog = vm::log,
                    onDelete = vm::delete,
                    onUndo = vm::undoLast,
                    onDismissUndo = vm::dismissUndo,
                    onRoute = vm::setRoute,
                    onOpenSheet = vm::openSheet,
                    onSaveProfile = vm::saveProfile,
                    onResetProfile = vm::resetProfile,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        substanceFrom(intent)?.let { substance ->
            // The view model survives; ask it to reopen the sheet.
            ViewModelHolder.open(substance)
        }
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
                vm?.openSheet(Sheet.Amount(substance))
            }
        }
    }
}
