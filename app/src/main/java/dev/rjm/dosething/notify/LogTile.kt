package dev.rjm.dosething.notify

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.rjm.dosething.DoseThingApp
import dev.rjm.dosething.R
import dev.rjm.dosething.log.LogFunnel
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings tile: one tap logs the last GBL amount and buzzes, without opening the app (the
 * undo notification is the way back). Held, the system shows the tile's own detail sheet, which is
 * the way into the app.
 */
class LogTile : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_label)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_log)
        tile.state = Tile.STATE_ACTIVE
        tile.contentDescription = "Log the last GBL amount"
        // Subtitle is API 29; older tiles just show the label.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "tap: log last GBL"
        tile.updateTile()

        val app = application as? DoseThingApp ?: return
        scope.launch {
            val last = app.container.repository.latestFor(Substance.GBL) ?: return@launch
            val tileNow = qsTile ?: return@launch
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tileNow.subtitle = "log ${Substance.GBL.formatAmount(last.amount)} again"
            }
            tileNow.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                unlockAndRun { log() }
            } else {
                log()
            }
        } else {
            log()
        }
    }

    private fun log() {
        val app = application as? DoseThingApp ?: return
        scope.launch { LogFunnel.fire(app, Substance.GBL, null, DoseSource.TILE) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
