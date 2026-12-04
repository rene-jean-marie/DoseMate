package dev.rjm.dosething.web

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import dev.rjm.dosething.DoseThingApp
import dev.rjm.dosething.R
import dev.rjm.dosething.data.DoseEvent
import dev.rjm.dosething.model.Profile
import dev.rjm.dosething.model.Substance
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Keeps the stats server alive while the screen is closed. Nothing is logged or edited from the
 * browser, so the service only reads: it hands the server a snapshot query and nothing else.
 */
class WebStatsService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var server: StatsServer? = null
    private var app: DoseThingApp? = null
    private var watcher: Job? = null
    private var token: String = ""
    private var port: Int = 0
    private var url: String? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        startForegroundCompat(notification(null))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_COPY -> {
                val current = url
                if (current == null) toast("Nothing to copy yet") else copy(current)
                return START_STICKY
            }
        }
        if (server == null) boot()
        return START_STICKY
    }

    private fun boot() {
        val host = application as? DoseThingApp
        if (host == null) {
            WebStatsController.update(WebStatsUi.Stopped)
            stopSelf()
            return
        }
        app = host
        token = StatsServer.newToken()
        server = bind(host)
        // A free port is not the same as a network; refreshNetwork decides what the UI says.
        refreshNetwork()
        if (watcher != null) return

        watcher = scope.launch {
            while (true) {
                delay(NETWORK_POLL_MS)
                // Every port was busy at boot; try again rather than staying dead.
                if (server == null) server = app?.let { bind(it) }
                refreshNetwork()
            }
        }
    }

    /** Walks the port range upward; every attempt needs its own instance because the port is
     *  fixed at construction. */
    private fun bind(app: DoseThingApp): StatsServer? {
        val events: suspend () -> List<DoseEvent> = { app.container.repository.allForExport() }
        val profiles: suspend () -> Map<Substance, Profile> = { app.container.profiles.observe().first() }
        val readyToken = token
        for (candidate in StatsServer.PORT_BASE until StatsServer.PORT_BASE + StatsServer.PORT_TRIES) {
            val attempt = StatsServer(this, readyToken, candidate, events, profiles)
            try {
                attempt.start(StatsServer.SOCKET_TIMEOUT_MS, false)
                port = candidate
                return attempt
            } catch (_: IOException) {
                attempt.stop()
            }
        }
        return null
    }

    private fun refreshNetwork() {
        val address = StatsServer.lanAddress()
        // No address, or no port we could bind: either way there is nothing to point a browser at.
        val next = when {
            address != null && server != null ->
                WebStatsUi.Running("http://$address:$port/s/$token/", port)

            else -> WebStatsUi.NoNetwork
        }
        val changed = next != WebStatsController.state.value
        WebStatsController.update(next)
        url = (next as? WebStatsUi.Running)?.url
        if (changed) notify(notification(url))
    }

    private fun copy(link: String) {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("stats url", link))
        toast("Link copied")
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun notify(notification: Notification) {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun notification(link: String?): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_clock)
            .setContentTitle(if (link == null) "Stats server · not serving" else "Stats server")
            .setContentText(link ?: "No Wi-Fi, or no free port")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(link?.let { "$it\nTap to copy the link" } ?: "Connect to Wi-Fi — the page starts serving when there is one"),
            )
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(copyIntent())

        link?.let { builder.addAction(0, "Open", openIntent(it)) }
        builder.addAction(0, "Stop", stopIntent())
        return builder.build()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL_ID, "Stats server", NotificationManager.IMPORTANCE_LOW)
            .apply {
                description = "Read-only dose statistics over the local network"
                setShowBadge(false)
            }
        manager.createNotificationChannel(channel)
    }

    private fun copyIntent(): PendingIntent = PendingIntent.getService(
        this,
        REQUEST_COPY,
        Intent(this, WebStatsService::class.java).setAction(ACTION_COPY),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openIntent(link: String): PendingIntent = PendingIntent.getActivity(
        this,
        REQUEST_OPEN,
        Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun stopIntent(): PendingIntent = PendingIntent.getService(
        this,
        REQUEST_STOP,
        Intent(this, WebStatsService::class.java).setAction(ACTION_STOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    override fun onDestroy() {
        watcher?.cancel()
        scope.cancel()
        server?.stop()
        server = null
        url = null
        WebStatsController.update(WebStatsUi.Stopped)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "dev.rjm.dosething.webstats.STOP"
        const val ACTION_COPY = "dev.rjm.dosething.webstats.COPY"

        private const val CHANNEL_ID = "webstats"
        private const val NOTIFICATION_ID = 2
        private const val NETWORK_POLL_MS = 10_000L
        private const val REQUEST_COPY = 10
        private const val REQUEST_OPEN = 11
        private const val REQUEST_STOP = 12
    }
}
