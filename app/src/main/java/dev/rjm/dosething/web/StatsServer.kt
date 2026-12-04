package dev.rjm.dosething.web

import android.content.Context
import dev.rjm.dosething.data.DoseEvent
import dev.rjm.dosething.history.StatsEngine
import dev.rjm.dosething.history.toSessions
import dev.rjm.dosething.model.Profile
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.defaults
import fi.iki.elonen.NanoHTTPD
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * The whole stats page, served read-only to whoever holds the token. There is no session, no
 * cookie and no write route: the browser only ever GETs.
 *
 * Every route sits under `/s/<token>/`; the token is regenerated each time the service starts,
 * so a URL copied yesterday goes dead when the server is restarted.
 */
class StatsServer(
    private val context: Context,
    private val token: String,
    port: Int,
    private val events: suspend () -> List<DoseEvent>,
    private val profiles: suspend () -> Map<Substance, Profile>,
) : NanoHTTPD(HOST, port) {

    private val prefix = "/s/$token/"

    override fun serve(session: IHTTPSession): Response {
        val path = session.uri
        // A wrong or missing token gets the same page, so the route shape does not leak.
        if (!path.startsWith(prefix)) return notFound()
        val route = path.removePrefix(prefix)

        return when {
            route.isEmpty() || route == "index.html" -> asset("index.html", MIME_HTML)
            route == "app.css" -> asset("app.css", MIME_CSS)
            route == "app.js" -> asset("app.js", MIME_JS)
            route == "api/stats" -> stats()
            else -> notFound()
        }
    }

    private fun asset(name: String, contentType: String): Response = try {
        val bytes = context.assets.open("web/$name").use { it.readBytes() }
        newFixedLengthResponse(Response.Status.OK, "$contentType; charset=utf-8", bytes.inputStream(), bytes.size.toLong())
    } catch (_: IOException) {
        notFound()
    }

    private fun stats(): Response {
        val body = try {
            // NanoHTTPD serves on its own worker thread, so blocking here is fine.
            runBlocking { payload() }
        } catch (error: Exception) {
            return newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR,
                MIME_JSON,
                JSONObject().put("error", error.message ?: "stats unavailable").toString(),
            )
        }
        return newFixedLengthResponse(Response.Status.OK, MIME_JSON, body)
            .apply { addHeader("Cache-Control", "no-store") }
    }

    /** The same recipe as `ClockViewModel.render` and `StatsScreen`; nothing extra is computed. */
    private suspend fun payload(): String {
        val now = System.currentTimeMillis()
        val allEvents = events()
        val profileMap = profiles()

        val root = JSONObject().put("generatedAt", now)
        val substances = JSONArray()
        Substance.ordered().forEach { substance ->
            val sessions = substance.toSessions(allEvents)
            val recent = sessions.takeLast(RECENT_SESSIONS)
            val profile = profileMap[substance] ?: substance.defaults()
            val compliance = StatsEngine.compliance(recent, profile)

            substances.put(
                JSONObject()
                    .put("id", substance.name)
                    .put("label", substance.label)
                    .put("unit", substance.unitLabel)
                    .put("windowMin", profile.window.min)
                    .put("windowMax", profile.window.max)
                    .put("sessions", sessions.size)
                    .put(
                        "compliance",
                        JSONObject()
                            .put("early", compliance.early)
                            .put("inBand", compliance.inBand)
                            .put("late", compliance.late),
                    )
                    .put("depth", array(StatsEngine.depthHistogram(recent)) { bucket ->
                        JSONObject().put("label", bucket.label).put("count", bucket.count)
                    })
                    .put("sessionStats", array(StatsEngine.sessionStats(recent)) { stat ->
                        JSONObject()
                            .put("startAt", stat.startAt)
                            .put("doses", stat.doses)
                            .put("total", stat.total)
                            .put("minutes", stat.minutes)
                            .put("crossedNight", stat.crossedNight)
                    })
                    .put("nightSessions", StatsEngine.nightSessions(recent))
                    .put("amounts", JSONArray().apply {
                        StatsEngine.amountScatter(recent).forEach { (position, amount) ->
                            put(JSONArray().put(position).put(amount))
                        }
                    })
                    .put("recovery", JSONArray(StatsEngine.recoveryHours(recent)))
                    .put("weekly", array(StatsEngine.weeklyMedianGap(sessions, now)) { point ->
                        JSONObject()
                            .put("weekStart", point.weekStart)
                            .put("medianGapMin", point.medianGapMin ?: JSONObject.NULL)
                    })
                    .put("heatmap", array(StatsEngine.hourHeatmap(sessions)) { cell ->
                        JSONObject().put("weekday", cell.weekday).put("hour", cell.hour).put("count", cell.count)
                    })
                    .put("startDrift", array(StatsEngine.startDrift(sessions)) { point ->
                        JSONObject().put("at", point.at).put("hour", point.hour)
                    }),
            )
        }
        return root.put("substances", substances).toString()
    }

    private fun <T> array(items: List<T>, toJson: (T) -> JSONObject): JSONArray =
        JSONArray().apply { items.forEach { put(toJson(it)) } }

    private fun notFound(): Response =
        newFixedLengthResponse(Response.Status.NOT_FOUND, "$MIME_HTML; charset=utf-8", NOT_FOUND_HTML)

    companion object {
        const val PORT_BASE = 8724
        const val PORT_TRIES = 20
        const val SOCKET_TIMEOUT_MS = 5_000
        private const val RECENT_SESSIONS = 400

        private const val HOST = "0.0.0.0"
        private const val MIME_HTML = "text/html"
        private const val MIME_CSS = "text/css"
        private const val MIME_JS = "application/javascript"
        private const val MIME_JSON = "application/json"

        private const val NOT_FOUND_HTML =
            "<!doctype html><meta charset=\"utf-8\"><title>Not here</title>" +
                "<style>body{background:#0E1113;color:#E8ECEE;font:16px system-ui;display:grid;" +
                "place-items:center;height:100vh;margin:0}main{text-align:center}" +
                "p{color:#A9B4BA}</style>" +
                "<main><h1>404</h1><p>This link needs its full token path.</p></main>"

        /** 32 lowercase hex characters, from the platform CSPRNG. */
        fun newToken(): String {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        /** First reachable site-local IPv4, or null when there is no LAN to point a browser at. */
        fun lanAddress(): String? = try {
            NetworkInterface.getNetworkInterfaces()
                .toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }
                ?.hostAddress
        } catch (_: Exception) {
            // enumerating interfaces can throw on a half-configured network; that is "no network"
            null
        }
    }
}
