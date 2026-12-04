package dev.rjm.dosething.log

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import dev.rjm.dosething.DoseThingApp
import dev.rjm.dosething.data.DoseRepository
import dev.rjm.dosething.model.DoseSource
import dev.rjm.dosething.model.Profile
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.defaults
import dev.rjm.dosething.notify.ClockService
import kotlinx.coroutines.flow.first

/**
 * The only door a log goes through.
 *
 * Two shapes, one entry point:
 *  - [arm] for anything with a screen. Fires the haptic immediately, then hands back a
 *    [PendingLog]; nothing is written until [commit] is called [WINDOW_MS] later. That is the
 *    5-second bar, and cancelling it writes nothing at all.
 *  - [fire] for surfaces without a screen of their own (notification, widget, tile, shortcut,
 *    NFC, media button). Writes immediately, fires the haptic on this device, then leaves an
 *    undo notification for the same five seconds.
 *
 * Both shapes end in the same undo: the in-app bar for armed logs, the notification for fired
 * ones, plus the existing history deletion undo.
 */
object LogFunnel {

    const val WINDOW_MS = 5_000L

    private const val TAG = "DoseMate"

    /** Haptic on the device that fired, so the pocket/desk case is confirmed without a screen. */
    fun confirm(context: Context) = buzz(context, 18L, 0)
    fun undoFeedback(context: Context) = buzz(context, 12L, 40)
    fun cancelFeedback(context: Context) = buzz(context, 8L, 60)

    private fun buzz(context: Context, ms: Long, amplitude: Int) {
        val effect = VibrationEffect.createOneShot(ms, if (amplitude == 0) VibrationEffect.DEFAULT_AMPLITUDE else amplitude)
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
            vibrator?.takeIf { it.hasVibrator() }?.vibrate(effect)
        }.onFailure { Log.w(TAG, "no haptics: ${it.message}") }
    }

    /** Arms an in-app log: haptic now, write in [WINDOW_MS] unless cancelled. */
    fun arm(context: Context, request: LogRequest): PendingLog {
        confirm(context)
        return PendingLog(request = request, deadlineAt = SystemClock.uptimeMillis() + WINDOW_MS)
    }

    /**
     * Writes a request. [announce] posts the undo notification — on for fired logs, off when the
     * app is on screen and already showing its own bar.
     */
    suspend fun commit(
        repository: DoseRepository,
        context: Context,
        request: LogRequest,
        announce: Boolean,
    ): Long? = runCatching {
        val id = repository.log(
            substance = request.substance,
            amount = request.amount,
            route = request.route,
            source = request.source,
        )
        if (announce) {
            UndoNotice.post(context, UndoNotice.Entry(id, request))
            ClockService.nudge(context)
        }
        id
    }.getOrElse {
        Log.w(TAG, "log failed: ${it.message}")
        null
    }

    /**
     * Fires an external log end to end: resolves the amount (explicit, else the last one, else the
     * usual dose), writes, haptic, undo notification.
     */
    suspend fun fire(
        app: DoseThingApp,
        substance: Substance,
        amount: Double?,
        source: DoseSource,
    ): Long? {
        val request = LogRequest(
            substance = substance,
            amount = amount ?: app.container.repository.latestFor(substance)?.amount ?: substance.usualDose,
            route = app.routeFor(substance, null),
            source = source,
        )
        confirm(app)
        return commit(app.container.repository, app, request, announce = true)
    }

    /** The last amount for a substance, else its usual dose. */
    suspend fun repeatRequest(app: DoseThingApp, substance: Substance, source: DoseSource): LogRequest {
        val last = app.container.repository.latestFor(substance)
        return LogRequest(
            substance = substance,
            amount = last?.amount ?: substance.usualDose,
            route = app.routeFor(substance, last?.route?.let(dev.rjm.dosething.model.Route::fromId)),
            source = source,
        )
    }

    /** The stored route for a substance, with a fallback for the first-ever log. */
    suspend fun DoseThingApp.routeFor(substance: Substance, fallback: dev.rjm.dosething.model.Route?): dev.rjm.dosething.model.Route {
        val profile: Profile? = container.profiles.observe().first()[substance]
        return fallback ?: profile?.route ?: substance.defaultRoute ?: substance.defaults().route
    }
}
