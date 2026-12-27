package app.novatv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.novatv.AppViewModel
import app.novatv.FlixSort
import app.novatv.FlixState
import app.novatv.FlixTitle
import app.novatv.Genres
import app.novatv.Library
import app.novatv.MediaEntry
import app.novatv.PlayMode
import app.novatv.StreamsInfo
import app.novatv.TrackKind
import app.novatv.VodRequest
import app.novatv.WatchState
import app.novatv.net.Labels
import app.novatv.net.Langs
import app.novatv.net.Streams
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

/** One row of a pop-up list. */
class Choice(val label: String, val detail: String, val selected: Boolean, val onPick: () -> Unit)

/** Benflix: posters of everything on the servers, and a detail page per movie / series. */
@Composable
fun FlixScreen(vm: AppViewModel) {
    val entries by vm.entries.collectAsState()
    val watch by vm.watch.collectAsState()
    val state by vm.flix.collectAsState()
    val busy by vm.busy.collectAsState()
    val status by vm.status.collectAsState()

    val titles = remember(entries) { Library.titles(entries) }
    val open = state.detailKey?.let { key -> titles.firstOrNull { it.key == key } }

    BackHandler {
        when {
            open != null -> vm.setFlix(state.copy(detailKey = null, season = null))
            state.query.isNotEmpty() || state.genre.isNotEmpty() -> vm.setFlix(state.copy(query = "", genre = ""))
            else -> vm.openHome()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Nova.bg, Color(0xFF17081F))))
    ) {
        if (open != null) {
            DetailPage(vm, open, watch, state)
        } else {
            Browser(vm, titles, watch, state, if (busy) status.ifEmpty { "Syncing…" } else status)
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Poster grid

@Composable
private fun Browser(
    vm: AppViewModel,
    titles: List<FlixTitle>,
    watch: Map<String, WatchState>,
    state: FlixState,
    status: String
) {
    val shown = remember(titles, state.series, state.genre, state.query, state.sort) { Library.filter(titles, state) }
    val resume = remember(titles, watch) { Library.continueWatching(titles, watch) }
    val showResume = resume.isNotEmpty() && state.query.isEmpty() && state.genre.isEmpty()
    val gridState = rememberLazyGridState()
    val restoreKey = remember { vm.flixFocusKey }
    val restore = remember { FocusRequester() }
    val tabFocus = remember { FocusRequester() }
    var genreOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }

    LaunchedEffect(titles.isNotEmpty()) {
        val idx = shown.indexOfFirst { "t:" + it.key == restoreKey }
        if (idx >= 0) gridState.scrollToItem(idx + if (showResume) 1 else 0)
        delay(180L)
        try {
            if (restoreKey != null) restore.requestFocus() else tabFocus.requestFocus()
        } catch (e: Exception) {
            try {
                tabFocus.requestFocus()
            } catch (e2: Exception) {
                // nothing laid out yet
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp)
            .padding(top = 14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "BENFLIX",
                style = TextStyle(brush = Nova.neon, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 5.sp)
            )
            Spacer(Modifier.width(14.dp))
            Text(status, color = Nova.textDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            NeonButton("⇄  BENLIVE", onClick = { vm.openLive() }, accent = Nova.cyan, compact = true)
            Spacer(Modifier.width(10.dp))
            NeonButton("SETTINGS", onClick = { vm.openSettings() }, accent = Nova.violet, compact = true)
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NeonButton(
                "MOVIES",
                onClick = { vm.setFlix(state.copy(series = false, query = "")) },
                selected = !state.series && state.query.isEmpty(),
                focusRequester = if (!state.series) tabFocus else null,
                compact = true
            )
            NeonButton(
                "SERIES",
                onClick = { vm.setFlix(state.copy(series = true, query = "")) },
                selected = state.series && state.query.isEmpty(),
                focusRequester = if (state.series) tabFocus else null,
                compact = true
            )
            NeonButton(
                "GENRE: " + (if (state.genre.isEmpty()) "ALL" else Genres.label(state.genre).uppercase()),
                onClick = { genreOpen = true },
                selected = state.genre.isNotEmpty(),
                accent = Nova.magenta,
                compact = true
            )
            NeonButton(
                "SORT: " + state.sort.label,
                onClick = { vm.setFlix(state.copy(sort = FlixSort.values()[(state.sort.ordinal + 1) % FlixSort.values().size])) },
                accent = Nova.magenta,
                compact = true
            )
            NeonButton(
                if (state.query.isEmpty()) "SEARCH" else "SEARCH: " + state.query,
                onClick = { searchOpen = true },
                selected = state.query.isNotEmpty(),
                accent = Nova.violet,
                compact = true
            )
        }
        Spacer(Modifier.height(10.dp))

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 122.dp),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
        ) {
            if (showResume) {
                item(key = "resume", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        SectionTitle("CONTINUE WATCHING")
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            items(resume, key = { it.id }) { e ->
                                val key = "c:" + e.id
                                val w = watch[e.id]
                                Poster(
                                    url = e.thumbUrl,
                                    name = e.displayTitle,
                                    sub = if (e.series.isNotEmpty()) e.subtitle else e.displaySub,
                                    progress = progressOf(e, w),
                                    watched = false,
                                    focus = if (key == restoreKey) restore else null,
                                    onFocus = { vm.flixFocusKey = key },
                                    modifier = Modifier.width(122.dp)
                                ) { vm.playVod(e) }
                            }
                        }
                        SectionTitle(if (state.series) "ALL SERIES" else "ALL MOVIES")
                    }
                }
            }
            items(shown, key = { it.key }) { t ->
                val key = "t:" + t.key
                val movie = if (t.isSeries) null else t.entries[0]
                Poster(
                    url = t.thumbUrl,
                    name = t.name,
                    sub = if (t.isSeries) "${t.entries.size} episodes" else if (t.year > 0) t.year.toString() else "",
                    progress = if (movie == null) 0f else progressOf(movie, watch[movie.id]),
                    watched = t.entries.all { watch[it.id]?.played == true },
                    focus = if (key == restoreKey) restore else null,
                    onFocus = { vm.flixFocusKey = key },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    vm.flixFocusKey = key
                    vm.setFlix(state.copy(detailKey = t.key, season = null))
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        if (titles.isEmpty()) "Nothing here yet - waiting for your servers." else "Nothing matches.",
                        color = Nova.textDim,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(vertical = 30.dp)
                    )
                }
            }
        }
    }

    if (genreOpen) {
        val genres = remember(titles, state.series) {
            titles.filter { it.isSeries == state.series }.flatMap { it.genres }
                .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        }
        val options = ArrayList<Choice>()
        options.add(Choice("All genres", "", state.genre.isEmpty()) { vm.setFlix(state.copy(genre = "")) })
        genres.forEach { g ->
            options.add(Choice(Genres.label(g.key), "${g.value}", state.genre == g.key) { vm.setFlix(state.copy(genre = g.key)) })
        }
        ChoiceDialog("GENRE", options) { genreOpen = false }
    }
    if (searchOpen) {
        SearchDialog(state.query, onDone = { vm.setFlix(state.copy(query = it)) }) { searchOpen = false }
    }
}

private fun progressOf(e: MediaEntry, w: WatchState?): Float =
    if (w == null || w.positionMs <= 0L || e.durationMs <= 0L) 0f
    else (w.positionMs.toFloat() / e.durationMs.toFloat()).coerceIn(0.02f, 1f)

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Nova.textDim, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
}

@Composable
private fun Poster(
    url: String,
    name: String,
    sub: String,
    progress: Float,
    watched: Boolean,
    focus: FocusRequester?,
    onFocus: () -> Unit,
    modifier: Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val base = if (focus != null) modifier.focusRequester(focus) else modifier
    Column(
        base
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .background(Nova.panel)
                .border(if (focused) 3.dp else 1.dp, if (focused) Nova.cyan else Color(0x332AF5FF), shape),
            contentAlignment = Alignment.Center
        ) {
            Text(name, color = Nova.textDim, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
            if (url.isNotEmpty()) {
                AsyncImage(
                    model = url,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (focused) 3.dp else 0.dp)
                        .clip(shape)
                )
            }
            if (watched) {
                Text(
                    "✓",
                    color = Color.Black,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Nova.cyan)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
            if (progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(Color(0xB3000000))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .background(Nova.magenta)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(name, color = if (focused) Color.White else Nova.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = Nova.textDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ------------------------------------------------------------------------------------------------
// Detail page

@Composable
private fun DetailPage(vm: AppViewModel, t: FlixTitle, watch: Map<String, WatchState>, state: FlixState) {
    val playback by vm.playback.collectAsState()
    // what the big PLAY button starts
    val target = if (t.isSeries) Library.upNext(t, watch) else t.entries[0]
    val resumeAt = if ((watch[target.id]?.positionMs ?: 0L) > 0L) vm.resumeMs(target) else 0L
    val info by produceState<StreamsInfo?>(initialValue = null, target.id) {
        value = null
        value = vm.streamsFor(target)
    }
    var audioKey by remember(target.id) { mutableStateOf<String?>(null) }
    var subKey by remember(target.id) { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf("") }

    val playFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    LaunchedEffect(t.key) {
        delay(150L)
        try {
            playFocus.requestFocus()
        } catch (e: Exception) {
            // not laid out yet
        }
    }

    val inf = info
    val audio = inf?.let { i ->
        val k = audioKey ?: Streams.pickAudio(i, playback.audioLang)
        i.audio.firstOrNull { it.key == k } ?: i.audio.firstOrNull { it.isDefault } ?: i.audio.firstOrNull()
    }
    val sub = inf?.let { i ->
        val k = subKey ?: Streams.pickSub(i, playback.subLang)
        i.subs.firstOrNull { it.key == k }
    }

    fun play(e: MediaEntry, startMs: Long) {
        val same = e.id == target.id
        vm.playVod(VodRequest(e, startMs, if (same) audioKey else null, if (same) subKey else null))
    }

    val seasons = if (t.isSeries) t.entries.map { Library.seasonOf(it) }.distinct() else emptyList()
    val season = state.season?.takeIf { it in seasons } ?: Library.seasonOf(target)
    val episodes = if (t.isSeries) t.entries.filter { Library.seasonOf(it) == season } else emptyList()

    Row(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 18.dp)
    ) {
        Column(Modifier.width(180.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Nova.panel)
            ) {
                if (t.thumbUrl.isNotEmpty()) {
                    AsyncImage(
                        model = t.thumbUrl,
                        contentDescription = t.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            NeonButton(
                "⇄  BENLIVE",
                onClick = { vm.openLive() },
                accent = Nova.cyan,
                compact = true
            )
        }
        Spacer(Modifier.width(24.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item(key = "head") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t.name, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = ArrayList<String>()
                    if (t.year > 0) meta.add(t.year.toString())
                    if (target.mpaa.isNotEmpty()) meta.add(target.mpaa)
                    if (t.rating > 0f) meta.add("★ " + String.format(java.util.Locale.US, "%.1f", t.rating))
                    if (!t.isSeries && target.durationMs > 0L) meta.add(fmtDuration(target.durationMs))
                    if (t.genres.isNotEmpty()) meta.add(t.genres.take(3).joinToString(" / ") { Genres.label(it) })
                    Text(meta.joinToString("  ·  "), color = Nova.text, fontSize = 13.sp)
                    if (t.isSeries) {
                        Text("${target.subtitle}  ·  ${target.title}", color = Nova.cyan, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (target.overview.isNotEmpty()) {
                        Text(target.overview, color = Nova.textDim, fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item(key = "play") {
                Row(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val code = if (t.isSeries) " " + target.subtitle else ""
                    NeonButton(
                        if (resumeAt > 0L) "▶  RESUME$code  (${fmtPos(resumeAt)})" else "▶  PLAY$code",
                        onClick = { play(target, resumeAt) },
                        focusRequester = playFocus,
                        selected = true
                    )
                    if (resumeAt > 0L) {
                        NeonButton("FROM START", onClick = { play(target, 0L) }, accent = Nova.violet)
                    }
                }
            }
            item(key = "tracks") {
                Row(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NeonButton(
                        "AUDIO: " + (if (audio != null) Labels.audioLabel(audio) else if (inf == null) "…" else "DEFAULT"),
                        onClick = { if (inf != null) menu = "audio" },
                        accent = Nova.magenta,
                        compact = true
                    )
                    NeonButton(
                        "SUBTITLE: " + (if (sub != null) Labels.subLabel(sub) else if (inf == null) "…" else "OFF"),
                        onClick = { if (inf != null) menu = "sub" },
                        accent = Nova.magenta,
                        compact = true
                    )
                    NeonButton(
                        "PLAYBACK: " + playback.mode.label,
                        onClick = { menu = "mode" },
                        accent = Nova.violet,
                        compact = true
                    )
                }
            }
            if (t.isSeries) {
                item(key = "seasons") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(seasons, key = { it }) { n ->
                            NeonButton(
                                if (n == 0) "SPECIALS" else "SEASON $n",
                                onClick = { vm.setFlix(state.copy(season = n)) },
                                selected = n == season,
                                compact = true
                            )
                        }
                    }
                }
                items(episodes, key = { it.id }) { e ->
                    EpisodeRow(e, watch[e.id]) { play(e, vm.resumeMs(e)) }
                }
            }
        }
    }

    if (menu == "audio" && inf != null) {
        ChoiceDialog(
            "AUDIO",
            inf.audio.map { st ->
                Choice(Labels.audioLabel(st), Labels.audioDetail(st), st.key == audio?.key) {
                    audioKey = st.key
                    val c = Langs.canon(st.lang)
                    if (c.isNotEmpty()) vm.rememberLang(TrackKind.AUDIO, c)
                }
            }
        ) { menu = "" }
    }
    if (menu == "sub" && inf != null) {
        val options = ArrayList<Choice>()
        options.add(
            Choice("Off", "", sub == null) {
                subKey = ""
                vm.rememberLang(TrackKind.SUBTITLE, "")
            }
        )
        inf.subs.forEach { st ->
            options.add(
                Choice(Labels.subLabel(st), Labels.subDetail(st), st.key == sub?.key) {
                    subKey = st.key
                    val c = Langs.canon(st.lang)
                    if (c.isNotEmpty()) vm.rememberLang(TrackKind.SUBTITLE, c)
                }
            )
        }
        ChoiceDialog("SUBTITLES", options) { menu = "" }
    }
    if (menu == "mode") {
        ChoiceDialog(
            "PLAYBACK",
            PlayMode.values().map { m ->
                Choice(m.label, m.hint, m == playback.mode) { vm.updatePlayback(playback.copy(mode = m)) }
            }
        ) { menu = "" }
    }
}

@Composable
private fun EpisodeRow(e: MediaEntry, w: WatchState?, onPlay: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) Nova.panelHi else Color(0x99111119))
            .border(if (focused) 2.dp else 1.dp, if (focused) Nova.cyan else Color(0x331E2A5A), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onPlay)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (Library.episodeOf(e) > 0) "${Library.episodeOf(e)}." else "•",
                color = Nova.cyan,
                fontSize = 14.sp,
                modifier = Modifier.width(36.dp)
            )
            Text(e.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Text(
                when {
                    (w?.positionMs ?: 0L) > 0L -> "at ${fmtPos(w?.positionMs ?: 0L)}"
                    w?.played == true -> "✓ watched"
                    else -> ""
                },
                color = Nova.magenta,
                fontSize = 12.sp
            )
            Spacer(Modifier.width(10.dp))
            Text(if (e.durationMs > 0L) fmtDuration(e.durationMs) else "", color = Nova.textDim, fontSize = 12.sp)
        }
        if (focused && e.overview.isNotEmpty()) {
            Text(e.overview, color = Nova.textDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 36.dp))
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Pop-ups (their own window, so the remote can't wander off behind them)

@Composable
private fun ChoiceDialog(title: String, options: List<Choice>, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    val start = options.indexOfFirst { it.selected }.coerceAtLeast(0)
    LaunchedEffect(Unit) {
        delay(120L)
        try {
            first.requestFocus()
        } catch (e: Exception) {
            // ignore
        }
    }
    Dialog(onDismissRequest = onClose) {
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier
                .width(420.dp)
                .heightIn(max = 420.dp)
                .clip(shape)
                .background(Color(0xFF111119))
                .border(1.dp, Nova.neon, shape)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(title, color = Nova.cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            options.forEachIndexed { i, c ->
                var focused by remember { mutableStateOf(false) }
                val row = RoundedCornerShape(10.dp)
                val base = if (i == start) Modifier.focusRequester(first) else Modifier
                Column(
                    base
                        .fillMaxWidth()
                        .clip(row)
                        .background(if (focused) Nova.panelHi else Color(0x99111119))
                        .border(if (focused) 2.dp else 1.dp, if (focused) Nova.cyan else Color(0x331E2A5A), row)
                        .onFocusChanged { focused = it.isFocused }
                        .clickable {
                            c.onPick()
                            onClose()
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text((if (c.selected) "●  " else "○  ") + c.label, color = Color.White, fontSize = 15.sp)
                    if (c.detail.isNotEmpty()) Text(c.detail, color = Nova.textDim, fontSize = 12.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchDialog(current: String, onDone: (String) -> Unit, onClose: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(120L)
        try {
            focus.requestFocus()
        } catch (e: Exception) {
            // ignore
        }
    }
    fun submit() {
        onDone(text.trim())
        onClose()
    }
    Dialog(onDismissRequest = onClose) {
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier
                .width(420.dp)
                .clip(shape)
                .background(Color(0xFF111119))
                .border(1.dp, Nova.neon, shape)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Movie or series title") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Nova.text,
                    focusedBorderColor = Nova.cyan,
                    focusedLabelColor = Nova.cyan,
                    unfocusedLabelColor = Nova.textDim,
                    cursorColor = Nova.cyan
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeonButton("SEARCH", onClick = { submit() }, compact = true)
                NeonButton(
                    "CLEAR",
                    onClick = {
                        onDone("")
                        onClose()
                    },
                    accent = Nova.magenta,
                    compact = true
                )
            }
        }
    }
}
