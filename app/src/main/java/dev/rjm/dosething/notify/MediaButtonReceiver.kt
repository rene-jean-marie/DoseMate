package dev.rjm.dosething.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import dev.rjm.dosething.DoseThingApp
import dev.rjm.dosething.log.LogFunnel
import dev.rjm.dosething.log.MediaButtons
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Substance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Headset/Bluetooth media button fallback. The platform keeps the last media button receiver even
 * when no session is playing, which is the only way a double press reaches an app that is not a
 * music player. Two presses inside 800ms log the last GBL amount.
 */
class MediaButtonReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MEDIA_BUTTON) return
        val event = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return
        if (event.action != KeyEvent.ACTION_DOWN) return
        if (!MediaButtons.press()) return

        val app = context.applicationContext as? DoseThingApp ?: return
        val pending = goAsync()
        scope.launch {
            try {
                LogFunnel.fire(app, Substance.GBL, null, DoseSource.MEDIA)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
