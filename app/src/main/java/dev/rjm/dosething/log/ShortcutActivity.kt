package dev.rjm.dosething.log

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import dev.rjm.dosething.DoseThingApp
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Substance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Launcher shortcut trampoline. A shortcut intent has to reach an activity, and this one has no
 * window of its own: it fires the log through the funnel and finishes, so "Log GBL" really is a
 * single press without loading the clock.
 */
class ShortcutActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val substance = Substance.fromId(intent.getStringExtra(EXTRA_SUBSTANCE))
        if (substance == null) {
            finish()
            return
        }
        val app = application as DoseThingApp
        scope.launch { LogFunnel.fire(app, substance, null, DoseSource.SHORTCUT) }
        finish()
    }

    /** Launched with singleTop so a second press does not stack trampolines. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val substance = Substance.fromId(intent.getStringExtra(EXTRA_SUBSTANCE)) ?: return
        val app = application as DoseThingApp
        scope.launch { LogFunnel.fire(app, substance, null, DoseSource.SHORTCUT) }
        finish()
    }

    companion object {
        const val EXTRA_SUBSTANCE = "substance"

        /** Outlives the trampoline's own finish(), so the write is not cancelled with it. */
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
