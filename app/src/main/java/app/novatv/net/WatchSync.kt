package app.novatv.net

import app.novatv.MediaEntry
import app.novatv.Server
import app.novatv.ServerType
import app.novatv.WatchState
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

enum class ReportState { START, PLAYING, PAUSED, STOPPED }

/**
 * "Continue watching" kept on the server itself, so a film stopped on the Shield can be resumed in the Plex /
 * Jellyfin / Emby apps and the other way round. Only Benflix reports here: live channels never touch it.
 */
object WatchSync {

    private const val PAGE = 500

    private fun embyHeaders(s: Server, clientId: String): Map<String, String> {
        val auth = "MediaBrowser Client=\"BenditTV\", Device=\"Android TV\", DeviceId=\"$clientId\", " +
            "Version=\"1.0\", Token=\"${s.token}\""
        return mapOf(
            "X-Emby-Token" to s.token,
            "X-Emby-Authorization" to auth,
            "Authorization" to auth,
            "Accept" to "application/json"
        )
    }

    private fun plexHeaders(s: Server, clientId: String): Map<String, String> = mapOf(
        "X-Plex-Token" to s.token,
        "Accept" to "application/json",
        "X-Plex-Client-Identifier" to clientId,
        "X-Plex-Product" to "BenditTV",
        "X-Plex-Version" to "1.0",
        "X-Plex-Platform" to "Android",
        "X-Plex-Device-Name" to "Bendit TV"
    )

    /** Item id (on that server) -> watch state, for everything started or finished. */
    fun fetch(s: Server, clientId: String): Map<String, WatchState> =
        if (s.type == ServerType.PLEX) fetchPlex(s, clientId) else fetchEmby(s, clientId)

    private fun isoToMs(text: String): Long {
        if (text.length < 19) return 0L
        return try {
            val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            f.timeZone = TimeZone.getTimeZone("UTC")
            f.parse(text.substring(0, 19))?.time ?: 0L
        } catch (e: Exception) {
            0L
        }
    }

    private fun fetchEmby(s: Server, clientId: String): Map<String, WatchState> {
        val out = HashMap<String, WatchState>()
        val h = embyHeaders(s, clientId)
        for (filter in listOf("IsPlayed", "IsResumable")) {
            var start = 0
            while (true) {
                val url = "${s.baseUrl}/Users/${s.userId}/Items?Recursive=true&IncludeItemTypes=Movie,Episode" +
                    "&Filters=$filter&EnableImages=false&EnableUserData=true&StartIndex=$start&Limit=$PAGE"
                val o = JSONObject(Http.get(url, h))
                val page = o.optJSONArray("Items").objs()
                for (item in page) {
                    val u = item.optJSONObject("UserData") ?: continue
                    out[item.optString("Id")] = WatchState(
                        positionMs = u.optLong("PlaybackPositionTicks", 0L) / 10_000L,
                        played = u.optBoolean("Played", false),
                        lastPlayed = isoToMs(u.optString("LastPlayedDate", ""))
                    )
                }
                start += page.size
                if (page.isEmpty() || start >= o.optInt("TotalRecordCount", start)) break
            }
        }
        return out
    }

    private fun fetchPlex(s: Server, clientId: String): Map<String, WatchState> {
        val out = HashMap<String, WatchState>()
        val h = plexHeaders(s, clientId)
        val sections = JSONObject(Http.get("${s.baseUrl}/library/sections", h))
            .getJSONObject("MediaContainer").optJSONArray("Directory").objs()
        for (sec in sections) {
            val type = when (sec.optString("type")) {
                "movie" -> 1
                "show" -> 4
                else -> continue
            }
            var start = 0
            while (true) {
                val url = "${s.baseUrl}/library/sections/${sec.optString("key")}/all?type=$type" +
                    "&X-Plex-Container-Start=$start&X-Plex-Container-Size=$PAGE"
                val mc = JSONObject(Http.get(url, h)).getJSONObject("MediaContainer")
                val page = mc.optJSONArray("Metadata").objs()
                for (m in page) {
                    val offset = m.optLong("viewOffset", 0L)
                    val views = m.optInt("viewCount", 0)
                    if (offset <= 0L && views <= 0) continue
                    out[m.optString("ratingKey")] =
                        WatchState(offset, views > 0, m.optLong("lastViewedAt", 0L) * 1000L)
                }
                start += page.size
                val total = mc.optInt("totalSize", mc.optInt("size", start))
                if (page.isEmpty() || start >= total) break
            }
        }
        return out
    }

    /** Tells the server where playback is. [playSessionId] also lets Jellyfin / Emby end its transcode on STOPPED. */
    fun report(
        s: Server,
        e: MediaEntry,
        clientId: String,
        sourceId: String,
        playSessionId: String,
        positionMs: Long,
        state: ReportState,
        transcoded: Boolean
    ) {
        if (s.type == ServerType.PLEX) {
            val h = plexHeaders(s, clientId)
            val plexState = when (state) {
                ReportState.PAUSED -> "paused"
                ReportState.STOPPED -> "stopped"
                else -> "playing"
            }
            Http.get(
                "${s.baseUrl}/:/timeline?ratingKey=${e.itemId}&key=${Http.enc("/library/metadata/${e.itemId}")}" +
                    "&state=$plexState&time=$positionMs&duration=${e.durationMs}",
                h
            )
            if (state == ReportState.STOPPED && e.durationMs > 0L && positionMs >= e.durationMs * 92L / 100L) {
                Http.get("${s.baseUrl}/:/scrobble?identifier=com.plexapp.plugins.library&key=${e.itemId}", h)
            }
        } else {
            val path = when (state) {
                ReportState.START -> "/Sessions/Playing"
                ReportState.STOPPED -> "/Sessions/Playing/Stopped"
                else -> "/Sessions/Playing/Progress"
            }
            val json = JSONObject()
                .put("ItemId", e.itemId)
                .put("MediaSourceId", sourceId)
                .put("PlaySessionId", playSessionId)
                .put("PositionTicks", positionMs * 10_000L)
                .put("IsPaused", state == ReportState.PAUSED)
                .put("CanSeek", true)
                .put("PlayMethod", if (transcoded) "Transcode" else "DirectPlay")
            Http.post(
                "${s.baseUrl}$path",
                json.toString().toRequestBody("application/json".toMediaType()),
                embyHeaders(s, clientId)
            )
        }
    }
}
