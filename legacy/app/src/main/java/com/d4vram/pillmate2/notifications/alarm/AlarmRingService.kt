package com.d4vram.pillmate2.notifications.alarm

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.d4vram.pillmate2.R
import com.d4vram.pillmate2.data.local.PillMateDatabase
import com.d4vram.pillmate2.data.local.dosesFor
import com.d4vram.pillmate2.data.local.toDomain
import com.d4vram.pillmate2.model.Medication
import com.d4vram.pillmate2.notifications.IntervalReminderScheduler
import com.d4vram.pillmate2.notifications.NotificationHelper
import com.d4vram.pillmate2.utils.IntervalTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Rings until the person answers: loops the alarm sound and vibration, and shows [AlarmActivity]
 * full screen. Stops on Taken / Snooze / Dismiss, when the timer is switched off, or after
 * [RING_TIMEOUT_MS] (then leaves a normal due notification).
 */
class AlarmRingService : Service() {

    companion object {
        const val ACTION_RING = "com.d4vram.pillmate2.alarm.RING"
        const val ACTION_STOP = "com.d4vram.pillmate2.alarm.STOP"
        const val ACTION_SNOOZE = "com.d4vram.pillmate2.alarm.SNOOZE"
        const val EXTRA_MEDICATION_ID = "medication_id"
        const val RING_TIMEOUT_MS = 10 * 60_000L
        private const val NOTIFICATION_ID = 7_777

        /** Medication currently ringing, or null. */
        @Volatile
        var ringingMedicationId: String? = null
            private set

        fun start(context: Context, medicationId: String) {
            val intent = Intent(context, AlarmRingService::class.java)
                .setAction(ACTION_RING)
                .putExtra(EXTRA_MEDICATION_ID, medicationId)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            if (ringingMedicationId == null) return
            context.startService(Intent(context, AlarmRingService::class.java).setAction(ACTION_STOP))
        }

        internal fun actionIntent(context: Context, action: String, medicationId: String): PendingIntent =
            PendingIntent.getService(
                context, (action + medicationId).hashCode(),
                Intent(context, AlarmRingService::class.java).setAction(action).putExtra(EXTRA_MEDICATION_ID, medicationId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var current: Medication? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val medicationId = intent?.getStringExtra(EXTRA_MEDICATION_ID)
        when (intent?.action) {
            ACTION_RING -> if (medicationId != null) ring(medicationId) else stopAll()
            ACTION_SNOOZE -> {
                val alarmMode = current?.alarmMode ?: true
                val id = medicationId ?: ringingMedicationId
                stopAll()
                if (id != null) IntervalReminderScheduler.snooze(applicationContext, id, alarmMode)
            }
            else -> stopAll()
        }
        return START_NOT_STICKY
    }

    private fun ring(medicationId: String) {
        val transition = ringTransition(ringingMedicationId, medicationId)
        if (transition is RingTransition.SwitchFrom) parkAsNotification(transition.previousId)
        // Foreground first: Android requires it within seconds of startForegroundService.
        startInForeground(buildNotification(medicationId, null))
        ringingMedicationId = medicationId
        startSound()
        startVibration()
        acquireWakeLock()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ timeout() }, RING_TIMEOUT_MS)
        scope.launch {
            val medication = withContext(Dispatchers.IO) {
                PillMateDatabase.getInstance(applicationContext).medicationDao().getMedicationById(medicationId)?.toDomain()
            }
            current = medication
            if (medication != null) startInForeground(buildNotification(medicationId, medication))
        }
    }

    /** The medication being replaced keeps a persistent insistent notification so it is not lost. */
    private fun parkAsNotification(medicationId: String) {
        val appContext = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            val db = PillMateDatabase.getInstance(appContext)
            val medication = db.medicationDao().getMedicationById(medicationId)?.toDomain() ?: return@launch
            val doses = db.historyDao().getAllHistory().dosesFor(medication)
            val last = IntervalTimer.latestDoseAt(doses, medication.intervalStartedAt) ?: return@launch
            NotificationHelper.showIntervalDueNotification(
                appContext, medication, System.currentTimeMillis() - last.atMillis,
                IntervalTimer.defaultQuantity(true, doses), insistent = true
            )
        }
    }

    private fun startInForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(medicationId: String, medication: Medication?): Notification {
        val fullScreen = PendingIntent.getActivity(
            this, medicationId.hashCode(),
            AlarmActivity.intent(this, medicationId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = medication?.let { getString(R.string.interval_due_title, it.emoji, it.name) }
            ?: getString(R.string.alarm_channel_name)
        return NotificationCompat.Builder(this, NotificationHelper.ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .addAction(R.drawable.ic_check, getString(R.string.alarm_taken), fullScreen)
            .addAction(0, getString(R.string.alarm_snooze), actionIntent(this, ACTION_SNOOZE, medicationId))
            .addAction(0, getString(R.string.alarm_dismiss), actionIntent(this, ACTION_STOP, medicationId))
            .build()
    }

    private fun startSound() {
        if (player != null) return
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(applicationContext, uri)
                isLooping = true
                prepare()
                start()
            }
        }.getOrNull()
    }

    private fun startVibration() {
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator = vib
        vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 800), 0))
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PillMate:alarm").apply {
            acquire(RING_TIMEOUT_MS + 5_000L)
        }
    }

    private fun timeout() {
        val medicationId = ringingMedicationId
        stopAll()
        if (medicationId == null) return
        val appContext = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            val db = PillMateDatabase.getInstance(appContext)
            val medication = db.medicationDao().getMedicationById(medicationId)?.toDomain() ?: return@launch
            val doses = db.historyDao().getAllHistory().dosesFor(medication)
            val last = IntervalTimer.latestDoseAt(doses, medication.intervalStartedAt) ?: return@launch
            NotificationHelper.showIntervalDueNotification(
                appContext, medication, System.currentTimeMillis() - last.atMillis,
                IntervalTimer.defaultQuantity(true, doses), insistent = false
            )
        }
    }

    private fun stopAll() {
        handler.removeCallbacksAndMessages(null)
        player?.runCatching { stop(); release() }
        player = null
        vibrator?.cancel()
        vibrator = null
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        ringingMedicationId = null
        current = null
        AlarmActivity.finishIfShowing()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (ringingMedicationId != null) stopAll()
        scope.cancel()
        super.onDestroy()
    }
}
