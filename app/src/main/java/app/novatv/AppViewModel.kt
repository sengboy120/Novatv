package app.novatv

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.novatv.net.EmbyLike
import app.novatv.net.PlexApi
import app.novatv.net.PlexAuth
import app.novatv.net.ReportState
import app.novatv.net.Streams
import app.novatv.net.VideoCaps
import app.novatv.net.WatchSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val store = Store(app)

    init {
        Logos.init(app)
    }

    // ---- channel-logo uploader (LAN web page) ----------------------------------------------------

    private var logoServer: LogoServer? = null
    private val _logoUrl = MutableStateFlow<String?>(null)
    /** "http://192.168.x.y:8080" while the uploader is running, else null. */
    val logoUrl: StateFlow<String?> = _logoUrl.asStateFlow()
    private val _logoMsg = MutableStateFlow("")
    val logoMsg: StateFlow<String> = _logoMsg.asStateFlow()

    fun startLogoServer() {
        if (logoServer != null) return
        val ip = LogoServer.localIp()
        if (ip == null) {
            _logoMsg.value = "No Wi-Fi / Ethernet address found - connect the TV to your network first."
            return
        }
        for (port in 8080..8089) {
            try {
                val srv = LogoServer(port) { _channels.value }
                srv.start(5000, false)
                logoServer = srv
                _logoUrl.value = "http://$ip:$port"
                _logoMsg.value = ""
                return
            } catch (e: Exception) {
                // port busy - try the next one
            }
        }
        _logoMsg.value = "Could not start the uploader (ports 8080-8089 are busy)."
    }

    fun stopLogoServer() {
        try {
            logoServer?.stop()
        } catch (e: Exception) {
            // ignore
        }
        logoServer = null
        _logoUrl.value = null
    }

    override fun onCleared() {
        stopLogoServer()
        watchExec.shutdown()
        super.onCleared()
    }

    private val _servers = MutableStateFlow(store.loadServers())
    val servers: StateFlow<List<Server>> = _servers.asStateFlow()

    private val _settings = MutableStateFlow(store.loadSettings())
    val settings: StateFlow<ChannelSettings> = _settings.asStateFlow()

    private val _playback = MutableStateFlow(store.loadPlayback())
    val playback: StateFlow<PlaybackSettings> = _playback.asStateFlow()

    private val infoCache = HashMap<String, StreamsInfo>()

    @Volatile
    private var channelOrder: List<String> = store.channelOrder

    private val _entries = MutableStateFlow<List<MediaEntry>>(emptyList())

    private val _watch = MutableStateFlow<Map<String, WatchState>>(emptyMap())
    /** Entry id -> where the viewer got to, as known by the server. */
    val watch: StateFlow<Map<String, WatchState>> = _watch.asStateFlow()

    /** One thread for everything about watch state, so reports and reads reach the server in order. */
    private val watchExec = Executors.newSingleThreadExecutor()

    private val _channels = MutableStateFlow<List<Channel>>(emptyList())
    val channels: StateFlow<List<Channel>> = _channels.asStateFlow()

    private val _currentChannelId = MutableStateFlow(store.lastChannelId)
    val currentChannelId: StateFlow<String?> = _currentChannelId.asStateFlow()

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** The whole library, for Benflix. */
    val entries: StateFlow<List<MediaEntry>> = _entries.asStateFlow()

    private val _screen = MutableStateFlow(if (store.loadServers().isEmpty()) Screen.SETTINGS else Screen.HOME)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    /** Bumped whenever the player should (re)tune to whatever is on air now. */
    private val _tuneNonce = MutableStateFlow(0)
    val tuneNonce: StateFlow<Int> = _tuneNonce.asStateFlow()

    private val _plexCode = MutableStateFlow<String?>(null)
    val plexCode: StateFlow<String?> = _plexCode.asStateFlow()

    private val _addError = MutableStateFlow<String?>(null)
    val addError: StateFlow<String?> = _addError.asStateFlow()

    private val _addBusy = MutableStateFlow(false)
    val addBusy: StateFlow<Boolean> = _addBusy.asStateFlow()

    /** Used to jump past a file that failed to play. */
    var skewMs: Long = 0L
        private set

    private var plexJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val on = _servers.value.filter { it.enabled }.map { it.id }.toSet()
            val cached = store.loadEntries().filter { it.serverId in on }
            if (cached.isNotEmpty()) {
                _entries.value = cached
                rebuild(retune = true)
            }
            if (_servers.value.any { it.enabled }) refreshInternal()
        }
    }

    // ---- time / channels -----------------------------------------------------------------------

    fun now(): Long = System.currentTimeMillis() + skewMs

    fun currentChannel(): Channel? {
        val id = _currentChannelId.value
        return _channels.value.firstOrNull { it.id == id }
    }

    private fun rebuild(retune: Boolean) {
        val chs = ChannelBuilder.build(_entries.value, _settings.value, channelOrder)
        _channels.value = chs
        val cur = _currentChannelId.value
        if (chs.isNotEmpty() && (cur == null || chs.none { it.id == cur })) {
            _currentChannelId.value = chs[0].id
        }
        if (retune) bump()
    }

    private fun bump() {
        _tuneNonce.value = _tuneNonce.value + 1
    }

    fun tune(channelId: String) {
        _currentChannelId.value = channelId
        store.lastChannelId = channelId
        bump()
    }

    fun channelStep(delta: Int) {
        val chs = _channels.value
        if (chs.isEmpty()) return
        val cur = _currentChannelId.value
        var i = chs.indexOfFirst { it.id == cur }
        if (i < 0) i = 0
        tune(chs[Math.floorMod(i + delta, chs.size)].id)
    }

    /** Called when playback of the current program ends: just look at the schedule again. */
    fun retune() = bump()

    /** Called when a file can't be played: jump to whatever comes next on this channel. */
    fun skipCurrentProgram() {
        val ch = currentChannel() ?: return
        val p = Scheduler.programAt(ch, now()) ?: return
        skewMs += (p.endMs - now()) + 1000L
        bump()
    }

    // ---- screens -------------------------------------------------------------------------------

    /** Where BACK in Settings returns to. */
    private var settingsReturn = Screen.HOME

    fun openSettings() {
        val cur = _screen.value
        if (cur == Screen.HOME || cur == Screen.PLAYER || cur == Screen.FLIX) settingsReturn = cur
        _screen.value = Screen.SETTINGS
    }

    /** True if the viewer used Benflix last: the start screen puts the focus there. */
    val lastWasFlix: Boolean
        get() = store.lastWasFlix

    fun openHome() {
        _screen.value = Screen.HOME
    }

    /** Benlive: the live channels. */
    fun openLive() {
        store.lastWasFlix = false
        _screen.value = Screen.PLAYER
    }

    /** Benflix: the on-demand library. */
    fun openFlix() {
        store.lastWasFlix = true
        _screen.value = Screen.FLIX
        refreshWatch()
    }

    // ---- Benflix -------------------------------------------------------------------------------

    private val _flix = MutableStateFlow(FlixState())
    val flix: StateFlow<FlixState> = _flix.asStateFlow()

    fun setFlix(s: FlixState) {
        _flix.value = s
    }

    /** Poster that had the focus last, so the grid can give it back after a detail page or the player. */
    var flixFocusKey: String? = null

    private val _vod = MutableStateFlow<VodRequest?>(null)
    val vod: StateFlow<VodRequest?> = _vod.asStateFlow()

    fun playVod(request: VodRequest) {
        _vod.value = request
        _screen.value = Screen.FLIX_PLAY
    }

    /** Starts [e] where the server says it was left. */
    fun playVod(e: MediaEntry) = playVod(VodRequest(e, resumeMs(e)))

    fun resumeMs(e: MediaEntry): Long {
        val pos = _watch.value[e.id]?.positionMs ?: 0L
        return if (e.durationMs > 0L && pos > e.durationMs - 15_000L) 0L else pos
    }

    fun nextEpisode(e: MediaEntry): MediaEntry? = Library.nextEpisode(_entries.value, e)

    fun refreshWatch() {
        watchExec.execute {
            for (s in _servers.value.filter { it.enabled }) {
                val got = try {
                    WatchSync.fetch(s, store.clientId)
                } catch (e: Exception) {
                    continue // unreachable: keep what we have
                }
                val prefix = "${s.id}:"
                val next = HashMap(_watch.value.filterKeys { !it.startsWith(prefix) })
                for ((item, state) in got) next[prefix + item] = state
                _watch.value = next
            }
        }
    }

    /** Benflix playback progress: remembered here at once and sent to the server in the background. */
    fun reportVod(
        e: MediaEntry,
        sourceId: String,
        playSessionId: String,
        positionMs: Long,
        state: ReportState,
        transcoded: Boolean
    ) {
        val server = _servers.value.firstOrNull { it.id == e.serverId } ?: return
        watchExec.execute {
            val old = _watch.value[e.id] ?: WatchState()
            val dur = e.durationMs
            val finished = dur > 0L && positionMs >= dur * 92L / 100L
            // like the servers do: the first few percent don't count, the last few mean "watched"
            val keep = if (finished || (dur > 0L && positionMs < dur * 3L / 100L)) 0L else positionMs
            _watch.value = _watch.value + (e.id to WatchState(keep, old.played || finished, System.currentTimeMillis()))
            try {
                WatchSync.report(server, e, store.clientId, sourceId, playSessionId, positionMs, state, transcoded)
            } catch (ex: Exception) {
                // server busy or away: the next report carries the newer position anyway
            }
        }
    }

    fun openReorder() {
        _screen.value = Screen.REORDER
    }

    /** The viewer put the channels in a new order (ids, first = channel 1). */
    fun saveChannelOrder(ids: List<String>) {
        channelOrder = ids
        store.channelOrder = ids
        viewModelScope.launch(Dispatchers.Default) { rebuild(retune = false) }
    }

    /** Back to the automatic order. */
    fun resetChannelOrder() {
        channelOrder = emptyList()
        store.channelOrder = emptyList()
        viewModelScope.launch(Dispatchers.Default) { rebuild(retune = false) }
    }

    /** Channel ids in the automatic (default) order. */
    fun defaultOrder(): List<String> = ChannelBuilder.build(_entries.value, _settings.value).map { it.id }

    fun openAddServer() {
        _addError.value = null
        _screen.value = Screen.ADD_SERVER
    }

    fun back() {
        when (_screen.value) {
            Screen.ADD_SERVER -> {
                cancelPlexLink()
                _screen.value = Screen.SETTINGS
            }
            Screen.SETTINGS -> {
                _screen.value = settingsReturn
                if (settingsReturn == Screen.FLIX) refreshWatch()
            }
            Screen.REORDER -> _screen.value = Screen.SETTINGS
            Screen.FLIX -> _screen.value = Screen.HOME
            Screen.FLIX_PLAY -> _screen.value = Screen.FLIX
            Screen.PLAYER, Screen.HOME -> Unit
        }
    }

    // ---- library -------------------------------------------------------------------------------

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) { refreshInternal() }
    }

    @Volatile
    private var refreshAgain = false

    private fun refreshInternal() {
        if (_busy.value) {
            // a sync is already running: run once more when it is done (e.g. a server was just switched)
            refreshAgain = true
            return
        }
        do {
            refreshAgain = false
            refreshOnce()
        } while (refreshAgain)
        refreshWatch()
    }

    private fun refreshOnce() {
        _busy.value = true
        try {
            val wasEmpty = _channels.value.isEmpty()
            val all = ArrayList<MediaEntry>()
            val failed = HashSet<String>()
            val errors = ArrayList<String>()
            val clientId = store.clientId

            for (s in _servers.value.filter { it.enabled }) {
                _status.value = "Syncing ${s.name}…"
                try {
                    val list = when (s.type) {
                        ServerType.PLEX -> PlexApi.fetch(s, clientId)
                        ServerType.JELLYFIN, ServerType.EMBY -> EmbyLike.fetch(s)
                    }
                    all.addAll(list)
                } catch (e: Exception) {
                    failed.add(s.id)
                    errors.add("${s.name}: ${e.message}")
                }
            }

            // keep the cached titles of any server that was unreachable this time
            if (failed.isNotEmpty()) all.addAll(_entries.value.filter { it.serverId in failed })

            if (all.isNotEmpty()) {
                val d = ChannelBuilder.dedupe(all)
                _entries.value = d
                store.saveEntries(d)
                rebuild(retune = wasEmpty)
                _status.value = "${d.size} titles · ${_channels.value.size} channels" +
                    (if (errors.isNotEmpty()) " · ${errors.size} server(s) unreachable" else "")
            } else {
                _status.value = when {
                    errors.isNotEmpty() -> errors.joinToString("; ")
                    _servers.value.none { it.enabled } -> "All servers are switched off - switch one on in Settings"
                    else -> "No media found on your servers"
                }
            }
        } finally {
            _busy.value = false
        }
    }

    fun updateSettings(s: ChannelSettings) {
        _settings.value = s
        store.saveSettings(s)
        viewModelScope.launch(Dispatchers.Default) { rebuild(retune = false) }
    }

    // ---- playback / tracks ---------------------------------------------------------------------

    fun updatePlayback(p: PlaybackSettings) {
        _playback.value = p
        store.savePlayback(p)
    }

    /** Remember the language the viewer just picked in the track menu ("" = off / default). */
    fun rememberLang(kind: TrackKind, code: String) {
        val cur = _playback.value
        val next = if (kind == TrackKind.SUBTITLE) cur.copy(subLang = code) else cur.copy(audioLang = code)
        if (next != cur) updatePlayback(next)
    }

    /** The hardware HEVC decoder failed on this (non-TV) device: from now on the server converts HEVC to H.264. */
    fun markHevcBroken() {
        store.hevcBroken = true
    }

    /** Video / audio details of [e] for the guide's info panel (cached; null if the server can't be reached). */
    suspend fun streamsFor(e: MediaEntry): StreamsInfo? = withContext(Dispatchers.IO) {
        val hit = synchronized(infoCache) { infoCache[e.id] }
        if (hit != null) return@withContext hit
        val server = _servers.value.firstOrNull { it.id == e.serverId } ?: return@withContext null
        val fetched = try {
            Streams.fetchInfo(server, e, store.clientId)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            null
        }
        if (fetched != null) {
            synchronized(infoCache) {
                if (infoCache.size > 300) infoCache.clear()
                infoCache[e.id] = fetched
            }
        }
        fetched
    }

    /**
     * Works out how to play [e]: direct file, or a server-side HLS transcode, plus any
     * external subtitle files. Asks the server for the item's audio/subtitle streams first.
     */
    suspend fun prepare(
        e: MediaEntry,
        offsetMs: Long,
        forceDirect: Boolean,
        audioKey: String?,
        subKey: String?,
        forceTranscode: Boolean = false,
        h264Only: Boolean = false
    ): Prepared = withContext(Dispatchers.IO) {
        val saved = _playback.value
        // direct play failed for this title: let the server convert whatever the Shield couldn't handle
        var p = if (forceTranscode && saved.mode == PlayMode.DIRECT) saved.copy(mode = PlayMode.SMART) else saved
        val server = _servers.value.firstOrNull { it.id == e.serverId }
        if (server == null) {
            return@withContext Prepared(PlayRequest(e.streamUrl, null, emptyList(), offsetMs, false), null)
        }
        var info: StreamsInfo? = synchronized(infoCache) { infoCache[e.id] }
        if (info == null) {
            info = try {
                Streams.fetchInfo(server, e, store.clientId)
            } catch (ex: Exception) {
                null
            }
            val fetched = info
            if (fetched != null) {
                synchronized(infoCache) {
                    if (infoCache.size > 300) infoCache.clear()
                    infoCache[e.id] = fetched
                }
            }
        }
        // the device's HEVC decoder is known to fail: never direct-play an HEVC file, let the server convert it
        if (p.mode == PlayMode.DIRECT && !forceDirect && VideoCaps.hevcBroken && VideoCaps.isHevc(info?.video?.codec)) {
            p = p.copy(mode = PlayMode.SMART)
        }
        // "DTS-HD: CONVERT": let the server turn DTS-HD audio into Dolby Digital instead of sending it to the receiver
        val inf = info
        if (inf != null && p.mode == PlayMode.DIRECT && !forceDirect && saved.dtsMode == DtsMode.CONVERT) {
            val ak = audioKey ?: Streams.pickAudio(inf, p.audioLang)
            val a = (if (ak == null) null else inf.audio.firstOrNull { it.key == ak })
                ?: inf.audio.firstOrNull { it.isDefault } ?: inf.audio.firstOrNull()
            if (a != null && Streams.isDtsHd(a)) p = p.copy(mode = PlayMode.SMART)
        }
        Prepared(Streams.build(server, e, info, p, offsetMs, store.clientId, forceDirect, audioKey, subKey, h264Only), info)
    }

    // ---- servers -------------------------------------------------------------------------------

    private fun putServer(s: Server) {
        val list = _servers.value.filter { it.id != s.id } + s
        _servers.value = list
        store.saveServers(list)
    }

    /** Switches a server on or off without removing it (e.g. Plex off while away from home). */
    fun setServerEnabled(id: String, on: Boolean) {
        val list = _servers.value.map { if (it.id == id) it.copy(enabled = on) else it }
        _servers.value = list
        store.saveServers(list)
        viewModelScope.launch(Dispatchers.IO) {
            val ids = list.filter { it.enabled }.map { it.id }.toSet()
            val keep = _entries.value.filter { it.serverId in ids }
            _entries.value = keep
            store.saveEntries(keep)
            rebuild(retune = true)
            // sync again so titles that were hidden as duplicates of the other server come back
            refreshInternal()
        }
    }

    fun removeServer(id: String) {
        val list = _servers.value.filter { it.id != id }
        _servers.value = list
        store.saveServers(list)
        viewModelScope.launch(Dispatchers.Default) {
            val remaining = _entries.value.filter { it.serverId != id }
            _entries.value = remaining
            store.saveEntries(remaining)
            rebuild(retune = true)
        }
    }

    private fun launchAdd(block: () -> Server) {
        _addBusy.value = true
        _addError.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val s = block()
                putServer(s)
                _screen.value = Screen.SETTINGS
                refreshInternal()
            } catch (e: Exception) {
                _addError.value = e.message ?: "Could not connect"
            } finally {
                _addBusy.value = false
            }
        }
    }

    fun addEmbyLike(type: ServerType, url: String, user: String, pass: String) {
        launchAdd { EmbyLike.login(type, url, user, pass, store.clientId) }
    }

    fun addPlexManual(url: String, token: String) {
        launchAdd { PlexApi.verify(url, token.trim(), store.clientId) }
    }

    fun startPlexLink() {
        plexJob?.cancel()
        _addError.value = null
        plexJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val cid = store.clientId
                val pin = PlexAuth.createPin(cid)
                _plexCode.value = pin.code
                val deadline = System.currentTimeMillis() + 5 * 60_000L
                var token: String? = null
                while (token == null && System.currentTimeMillis() < deadline) {
                    delay(2000)
                    token = PlexAuth.pollPin(pin, cid)
                }
                if (token == null) {
                    _addError.value = "Code expired. Please try again."
                    return@launch
                }
                _addBusy.value = true
                val found = PlexAuth.discoverServers(token, cid)
                if (found.isEmpty()) {
                    _addError.value = "No reachable Plex server was found on this account."
                } else {
                    found.forEach { putServer(it) }
                    _screen.value = Screen.SETTINGS
                    refreshInternal()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _addError.value = e.message ?: "Plex sign-in failed"
            } finally {
                _plexCode.value = null
                _addBusy.value = false
            }
        }
    }

    fun cancelPlexLink() {
        plexJob?.cancel()
        _plexCode.value = null
        _addBusy.value = false
    }
}
