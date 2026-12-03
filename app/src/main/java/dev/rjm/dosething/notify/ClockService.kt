package dev.rjm.dosething.notify

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import dev.rjm.dosething.DoseThingApp
import dev.rjm.dosething.clock.ClockEngine
import dev.rjm.dosething.clock.DoseStatus
import dev.rjm.dosething.data.toDose
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.defaults
import dev.rjm.dosething.widget.DoseWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

/**
 * Owns the persistent countdown notification, the exact transition alarm and the widget.
 *
 * The countdown has to keep running while the app is closed, which is what the foreground
 * service is for; the alarm wakes it again when a window opens or closes.
 */
class ClockService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var renderJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ClockNotification.ensureChannel(this)
        val initial = ClockNotification.build(this, emptyRows())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                ClockNotification.NOTIFICATION_ID,
                initial,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(ClockNotification.NOTIFICATION_ID, initial)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (renderJob == null) renderLoop()
        return START_STICKY
    }

    private fun renderLoop() {
        val app = application as? DoseThingApp ?: return
        val repo = app.container.repository
        val profiles = app.container.profiles
        renderJob = scope.launch {
            val ticker = flow {
                while (true) {
                    emit(System.currentTimeMillis())
                    delay(TICK_MS)
                }
            }
            combine(ticker, repo.observeAll(), profiles.observe()) { now, events, profileMap ->
                Triple(now, events, profileMap)
            }.collect { (now, events, profileMap) ->
                    val bySubstance = events.groupBy { it.substance }
                    val rows = Substance.ordered().map { substance ->
                        val own = bySubstance[substance.name].orEmpty()
                        val profile = profileMap[substance] ?: substance.defaults()
                        val state = ClockEngine.evaluate(now, profile, own.map { it.toDose() })
                        ClockNotification.row(substance, state, own.firstOrNull()?.at, own.firstOrNull()?.amount) to state
                    }
                    NotificationManager::class.java
                        .let { managerClass ->
                            getSystemService(managerClass)?.notify(
                                ClockNotification.NOTIFICATION_ID,
                                ClockNotification.build(this@ClockService, rows.map { it.first }),
                            )
                        }
                    scheduleTransitions(now, rows.map { it.second })
                    DoseWidget.refresh(this@ClockService)
                }
        }
    }

    /** Windows opening and closing are the two moments worth waking for. */
    private fun scheduleTransitions(now: Long, states: List<dev.rjm.dosething.clock.ClockState>) {
        val transitions = states.flatMap { state ->
            val waiting = state.status == DoseStatus.WAITING || state.status == DoseStatus.STACKED
            val open = state.status == DoseStatus.WAITING || state.status == DoseStatus.OPEN ||
                state.status == DoseStatus.STACKED
            listOfNotNull(
                state.nextEligibleAt?.takeIf { waiting }?.let {
                    TransitionScheduler.Transition(it, DoseStatus.OPEN)
                },
                state.hardLineAt?.takeIf { open }?.let {
                    TransitionScheduler.Transition(it, DoseStatus.LATE)
                },
            )
        }
        TransitionScheduler.schedule(this, now, transitions)
    }

    private fun emptyRows() = Substance.ordered().map { substance ->
        ClockNotification.row(substance, ClockEngine.evaluate(System.currentTimeMillis(), substance.defaults(), emptyList()), null, null)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TICK_MS = 15_000L

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ClockService::class.java))
        }

        /** Make the notification catch up right now, then let the loop keep it fresh. */
        fun nudge(context: Context) {
            start(context)
        }
    }
}
