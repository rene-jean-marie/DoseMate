package dev.rjm.dosething.web

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the stub screen shows; mirrors what the service is actually doing. */
sealed interface WebStatsUi {
    data object Stopped : WebStatsUi
    data class Running(val url: String, val port: Int) : WebStatsUi
    data object NoNetwork : WebStatsUi
}

/**
 * The service is the only writer. The UI collects [state], and starting/stopping always goes
 * through a foreground service start so the process is never killed mid-request.
 */
object WebStatsController {

    private val _state = MutableStateFlow<WebStatsUi>(WebStatsUi.Stopped)
    val state: StateFlow<WebStatsUi> = _state.asStateFlow()

    fun update(next: WebStatsUi) {
        _state.value = next
    }

    fun start(context: Context) {
        ContextCompat.startForegroundService(context, intent(context))
    }

    fun stop(context: Context) {
        ContextCompat.startForegroundService(context, intent(context).setAction(WebStatsService.ACTION_STOP))
    }

    private fun intent(context: Context) = Intent(context, WebStatsService::class.java)
}
