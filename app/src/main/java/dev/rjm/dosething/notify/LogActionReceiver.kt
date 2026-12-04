package dev.rjm.dosething.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.rjm.dosething.DoseThingApp
import dev.rjm.dosething.log.LogFunnel
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Substance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * A log fired from outside the app: notification "Again"/"Log last", a launcher shortcut or the
 * Quick Settings tile. All of them land in [LogFunnel.fire], which writes, buzzes and leaves the
 * undo notification. Exported because launcher shortcuts target it.
 */
class LogActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val substance = Substance.fromId(intent.getStringExtra(EXTRA_SUBSTANCE)) ?: return
        val explicit = intent.takeIf { it.hasExtra(EXTRA_AMOUNT) }?.getDoubleExtra(EXTRA_AMOUNT, substance.usualDose)
        val source = when (intent.getStringExtra(EXTRA_SOURCE)) {
            SOURCE_TILE -> DoseSource.TILE
            SOURCE_SHORTCUT -> DoseSource.SHORTCUT
            else -> DoseSource.NOTIFICATION
        }
        val app = context.applicationContext as? DoseThingApp ?: return
        val pending = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                LogFunnel.fire(app, substance, explicit, source)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_LOG = "dev.rjm.dosething.LOG"
        const val EXTRA_SUBSTANCE = "substance"
        const val EXTRA_AMOUNT = "amount"
        const val EXTRA_ACTION = "notification_action"
        const val EXTRA_SOURCE = "source"

        const val SOURCE_TILE = "tile"
        const val SOURCE_SHORTCUT = "shortcut"
    }
}
