package dev.rjm.dosething.notify

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.view.KeyEvent
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import dev.rjm.dosething.DoseThingApp
import dev.rjm.dosething.clock.ClockEngine
import dev.rjm.dosething.clock.DoseStatus
import dev.rjm.dosething.data.toDose
import dev.rjm.dosething.log.LogFunnel
import dev.rjm.dosething.log.MediaButtons
import dev.rjm.dosething.model.DoseSource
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
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        ClockNotification.ensureChannel(this)
        registerMediaButtons()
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
                    val lastAny = events.maxByOrNull { it.at }?.let { event ->
                        Substance.fromId(event.substance)?.let { it to event.amount }
                    }
                    NotificationManager::class.java
                        .let { managerClass ->
                            getSystemService(managerClass)?.notify(
                                ClockNotification.NOTIFICATION_ID,
                                ClockNotification.build(this@ClockService, rows.map { it.first }, lastAny = lastAny),
                            )
                        }
                    scheduleTransitions(now, rows.map { it.second })
                    DoseWidget.refresh(this@ClockService)
                }
        }
    }

    /**
     * Headset/media buttons: two presses inside 800ms log the last GBL amount. The session stays
     * active so the framework routes buttons here rather than to whichever player was last.
     */
    private fun registerMediaButtons() {
        if (mediaSession != null) return
        val session = MediaSession(this, "DoseMate")
        session.setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                val event = mediaButtonIntent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                if (event?.action == KeyEvent.ACTION_DOWN && MediaButtons.press()) {
                    logLastGbl()
                    return true
                }
                return super.onMediaButtonEvent(mediaButtonIntent)
            }
        })
        // The receiver is what the framework remembers when no session is playing.
        session.setMediaButtonReceiver(
            PendingIntent.getBroadcast(
                this,
                0,
                Intent(this, MediaButtonReceiver::class.java).setAction(Intent.ACTION_MEDIA_BUTTON),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            ),
        )
        val flags = MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
        session.setFlags(flags)
        session.setPlaybackToLocal(
            android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        session.isActive = true
        // A playback state is what makes the framework treat this as the media button target;
        // without it the session is active but still not chosen for headset keys.
        session.setPlaybackState(
            PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build(),
        )
        mediaSession = session
    }

    private fun logLastGbl() {
        val app = application as? DoseThingApp ?: return
        scope.launch {
            LogFunnel.fire(app, Substance.GBL, null, DoseSource.MEDIA)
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
        mediaSession?.release()
        mediaSession = null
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
