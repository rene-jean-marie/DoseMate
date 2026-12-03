package dev.rjm.dosething

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.rjm.dosething.ui.ClockScreen
import dev.rjm.dosething.ui.theme.DoseTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as DoseThingApp).container

        setContent {
            DoseTheme {
                val vm: ClockViewModel = viewModel(factory = ClockViewModel.factory(container))
                val ui by vm.ui.collectAsStateWithLifecycle()
                ClockScreen(
                    ui = ui,
                    onLog = vm::log,
                    onDelete = vm::delete,
                    onUndo = vm::undoLast,
                    onDismissUndo = vm::dismissUndo,
                    onRoute = vm::setRoute,
                )
            }
        }
    }
}
