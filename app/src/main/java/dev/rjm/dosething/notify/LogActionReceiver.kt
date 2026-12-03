package dev.rjm.dosething.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.rjm.dosething.DoseThingApp
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Substance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** One-tap repeat from the notification or the widget, without opening the app. */
class LogActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val substance = Substance.fromId(intent.getStringExtra(EXTRA_SUBSTANCE)) ?: return
        val amount = intent.getDoubleExtra(EXTRA_AMOUNT, substance.usualDose)
        val app = context.applicationContext as? DoseThingApp ?: return
        val pending = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                app.container.repository.log(substance, amount, substance.defaultRoute, source = DoseSource.NOTIFICATION)
                ClockService.nudge(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_LOG = "dev.rjm.dosething.LOG"
        const val EXTRA_SUBSTANCE = "substance"
        const val EXTRA_AMOUNT = "amount"
    }
}
