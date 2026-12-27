package app.novatv.ui

import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.novatv.Channel
import app.novatv.MediaEntry
import app.novatv.Program
import app.novatv.Scheduler
import app.novatv.net.Cue
import app.novatv.net.SubParser
import kotlinx.coroutines.delay

// ------------------------------------------------------------------------------------------------
// Audio / subtitle menu
// ------------------------------------------------------------------------------------------------

/** One selectable row in the audio / subtitle menu. */
class TrackRowData(
    val label: String,
    val detail: String,
    val selected: Boolean,
    val enabled: Boolean = true,
    val onPick: () -> Unit
)

/** Subtitle position / delay controls shown in the menu. */
class AdjustState(
    val posPct: Int,
    val posEnabled: Boolean,
    val onPos: (Int, Boolean) -> Unit,
    val onPosReset: () -> Unit,
    val delayMs: Long,
    val delayEnabled: Boolean,
    val onDelay: (Int, Boolean) -> Unit,
    val onDelayReset: () -> Unit,
    val sizePct: Int,
    val sizeEnabled: Boolean,
    val onSize: (Int, Boolean) -> Unit,
    val onSizeReset: () -> Unit,
    val note: String
)

@Composable
fun TrackMenu(
    formatLines: List<String>,
    subs: List<TrackRowData>,
    audio: List<TrackRowData>,
    transcoded: Boolean,
    adjust: AdjustState,
    modes: List<TrackRowData>,
    maxMbps: Int,
    onBitrate: (Int) -> Unit,
    onClose: () -> Unit
) {
    val first = remember { FocusRequester() }
    val startIdx = subs.indexOfFirst { it.selected }.coerceAtLeast(0)
    LaunchedEffect(Unit) {
        delay(100L)
        try {
            first.requestFocus()
        } catch (e: Exception) {
            // ignore
        }
    }
    val edge = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
    Box(
        Modifier
            .fillMaxHeight()
            .width(270.dp)
            .swallowTouch()
            .clip(edge)
            .background(Color(0xF2090910))
            .border(1.dp, Brush.verticalGradient(listOf(Color(0x552AF5FF), Color(0x55FF5CD6))), edge)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 8.dp, top = 18.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "AUDIO & SUBTITLES",
                    style = TextStyle(brush = Nova.neon, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp),
                    modifier = Modifier.weight(1f)
                )
                // touch: close the panel (the remote uses BACK)
                StepBtn("✕", onClick = onClose)
            }
            if (formatLines.isNotEmpty()) FormatCard(formatLines)
            if (transcoded) {
                Text(
                    "Server transcode · changing a track restarts the stream",
                    color = Nova.textDim,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(4.dp))
            Text("SUBTITLES", color = Nova.cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            subs.forEachIndexed { i, c ->
                TrackRow(c, if (i == startIdx) first else null, onClose)
            }

            AdjustRow(
                label = "Sub position",
                value = "${adjust.posPct}%",
                hint = "◀ lower  higher ▶  OK reset",
                enabled = adjust.posEnabled,
                onStep = adjust.onPos,
                onReset = adjust.onPosReset
            )
            AdjustRow(
                label = "Sub delay",
                value = fmtDelay(adjust.delayMs),
                hint = "◀ earlier  later ▶  OK reset",
                enabled = adjust.delayEnabled,
                onStep = adjust.onDelay,
                onReset = adjust.onDelayReset
            )
            AdjustRow(
                label = "Sub size",
                value = "${adjust.sizePct}%",
                hint = "◀ smaller  bigger ▶  OK reset",
                enabled = adjust.sizeEnabled,
                onStep = adjust.onSize,
                onReset = adjust.onSizeReset
            )
            if (adjust.note.isNotEmpty()) {
                Text(adjust.note, color = Nova.textDim, fontSize = 12.sp)
            }

            Spacer(Modifier.height(8.dp))
            Text("AUDIO", color = Nova.magenta, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            if (audio.isEmpty()) {
                Text("No other audio tracks", color = Nova.textDim, fontSize = 14.sp)
            }
            audio.forEach { c -> TrackRow(c, null, onClose) }

            Spacer(Modifier.height(8.dp))
            Text("PLAYBACK", color = Nova.violet, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            modes.forEach { c -> TrackRow(c, null, onClose) }
            AdjustRow(
                label = "Max bitrate",
                value = "$maxMbps Mbps",
                hint = "◀ lower  higher ▶  (transcode)",
                enabled = true,
                onStep = { dir, _ -> onBitrate(dir) },
                onReset = { }
            )
        }
    }
}

private fun fmtDelay(ms: Long): String {
    val sign = if (ms > 0L) "+" else if (ms < 0L) "−" else ""
    val v = Math.abs(ms) / 1000.0
    return sign + String.format(java.util.Locale.US, "%.1f", v) + " s"
}

/** A small round touch button (not a focus target, so the D-pad is unaffected). */
@Composable
private fun StepBtn(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .size(34.dp)
            .clip(shape)
            .background(Color(0x33FFFFFF))
            .border(1.dp, Color(0x552AF5FF), shape)
            .tapOnly(onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun FormatCard(lines: List<String>) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0x990D0D14))
            .border(1.dp, Color(0x332AF5FF), shape)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text("NOW PLAYING", color = Nova.cyan, fontSize = 10.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
        lines.forEachIndexed { i, l ->
            if (l.isNotEmpty()) {
                Text(
                    l,
                    color = if (i == 0) Color.White else Nova.textDim,
                    fontSize = if (i == 0) 15.sp else 12.sp,
                    fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = if (i == 0) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TrackRow(c: TrackRowData, focusRequester: FocusRequester?, onDone: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val base = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    Row(
        base
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) Nova.panelHi else Color(0x99111119))
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) Nova.cyan else Color(0x331E2A5A),
                shape
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable {
                if (c.enabled) {
                    c.onPick()
                    onDone()
                }
            }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (c.selected) "●" else "○",
            color = if (c.selected) Nova.cyan else Nova.textDim,
            fontSize = 14.sp
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                c.label,
                color = if (!c.enabled) Nova.textDim else if (focused || c.selected) Color.White else Nova.text,
                fontSize = 15.sp,
                fontWeight = if (c.selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (c.detail.isNotEmpty()) {
                Text(
                    c.detail,
                    color = Nova.textDim,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** A row you tune with the D-pad: left / right change the value, OK resets it. */
@Composable
private fun AdjustRow(
    label: String,
    value: String,
    hint: String,
    enabled: Boolean,
    onStep: (Int, Boolean) -> Unit,
    onReset: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) Nova.panelHi else Color(0x99111119))
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) Nova.violet else Color(0x331E2A5A),
                shape
            )
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown || !enabled) {
                    false
                } else {
                    val fast = ev.nativeKeyEvent.repeatCount > 12
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            onStep(-1, fast)
                            true
                        }
                        Key.DirectionRight -> {
                            onStep(1, fast)
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            onReset()
                            true
                        }
                        else -> false
                    }
                }
            }
            .focusable()
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                color = if (enabled) Nova.text else Nova.textDim,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f)
            )
            if (enabled) {
                StepBtn("−", onClick = { onStep(-1, false) })
                Spacer(Modifier.width(6.dp))
            }
            Text(
                if (enabled) value else "—",
                color = if (enabled) Nova.violet else Nova.textDim,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = if (enabled) Modifier.width(58.dp) else Modifier
            )
            if (enabled) {
                Spacer(Modifier.width(6.dp))
                StepBtn("+", onClick = { onStep(1, false) })
            }
        }
        if (focused && enabled) {
            Text(hint, color = Nova.textDim, fontSize = 11.sp, letterSpacing = 1.sp)
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Subtitles drawn by the app (text subtitles only)
// ------------------------------------------------------------------------------------------------

@Composable
fun SubtitleOverlay(
    cues: List<Cue>,
    delayMs: Long,
    bottomPct: Int,
    getPos: () -> Long,
    modifier: Modifier = Modifier,
    sizePct: Int = 100
) {
    var line by remember { mutableStateOf("") }
    LaunchedEffect(cues, delayMs) {
        while (true) {
            val t = SubParser.textAt(cues, getPos() - delayMs)
            if (t != line) line = t
            delay(80L)
        }
    }
    if (line.isNotEmpty()) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val bottom = maxHeight * (bottomPct.coerceIn(-20, 60) / 100f)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 80.dp, end = 80.dp)
                    .offset(y = -bottom)
            ) {
                // thin black outline under white text, like subtitles on a TV (no box behind it)
                val base = TextStyle(
                    fontSize = (26f * sizePct.coerceIn(40, 250) / 100f).sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
                val width = with(LocalDensity.current) { (3f * sizePct.coerceIn(40, 250) / 100f).dp.toPx() }
                Text(line, style = base.copy(color = Color.Black, drawStyle = Stroke(width = width, join = StrokeJoin.Round)))
                Text(line, style = base.copy(color = Color.White))
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// ------------------------------------------------------------------------------------------------
// Control bar (Pause / Restart / Go Live / ...)
// ------------------------------------------------------------------------------------------------

enum class Ctl(val label: String) {
    PLAY_PAUSE("Pause"),
    RESTART("Restart"),
    LIVE("Go Live"),
    GUIDE("Guide"),
    SURF("Channel Toggle"),
    TRACKS("Audio & Subs"),
    INFO("Info"),
    BACK10("−10s"),
    FWD30("+30s"),
    LIBRARY("Library");

    companion object {
        /** Buttons on the Benlive bar, left to right. */
        val live = listOf(PLAY_PAUSE, RESTART, LIVE, GUIDE, SURF, TRACKS, INFO)
        /** Buttons on the Benflix bar. */
        val onDemand = listOf(PLAY_PAUSE, BACK10, FWD30, RESTART, TRACKS, INFO, LIBRARY)
    }
}

@Composable
fun ControlBar(
    /** The channel being watched, or null for Benflix. */
    ch: Channel?,
    entry: MediaEntry,
    next: Program?,
    live: Boolean,
    paused: Boolean,
    transcoded: Boolean,
    selected: Int,
    elapsedMs: Long,
    totalMs: Long,
    endClockMs: Long,
    infoLines: List<Pair<String, String>>?,
    modifier: Modifier = Modifier,
    controls: List<Ctl> = Ctl.live,
    onActivate: (Int) -> Unit = {},
    onChannel: (Int) -> Unit = {}
) {
    val acc = remember(ch?.iconKey) { accentOf(ch?.iconKey ?: "") }
    val ctx = LocalContext.current
    val touch = remember { !Device.isTv(ctx) }
    // narrow screens (a phone held sideways): icon-only buttons, smaller title, no "up next"
    val narrow = touch && LocalConfiguration.current.screenWidthDp < 1000
    val btnScroll = rememberScrollState()
    Box(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(Color(0x0008080D), Color(0xE608080D), Color(0xF508080D)))
            )
            .padding(horizontal = if (touch) 24.dp else 44.dp)
            .padding(top = if (touch) 40.dp else 54.dp, bottom = if (touch) 12.dp else 22.dp)
    ) {
        Column {
            if (infoLines != null) {
                InfoCard(entry, infoLines, acc)
                Spacer(Modifier.height(14.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ch != null) {
                    ChannelBadge(ch.iconKey, size = if (narrow) 52.dp else 66.dp, chId = ch.id)
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (ch != null) "CH ${"%02d".format(ch.number)}  ·  ${ch.name.uppercase()}" else "BENFLIX",
                            color = acc.c1,
                            fontSize = 12.sp,
                            letterSpacing = 2.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(12.dp))
                        StatusChip(live, paused, transcoded, onDemand = ch == null)
                    }
                    Text(
                        entry.displayTitle,
                        color = Color.White,
                        fontSize = if (narrow) 21.sp else 28.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sub = entry.displaySub
                    if (sub.isNotEmpty()) {
                        Text(sub, color = Nova.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (next != null && !narrow) {
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.width(230.dp)) {
                        Text("UP NEXT · ${fmtTime(next.startMs)}", color = acc.c2, fontSize = 11.sp, letterSpacing = 2.sp)
                        Text(
                            next.entry.displayTitle,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val frac = if (totalMs > 0L) (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f) else 0f
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0x33FFFFFF))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .background(acc.brush)
                )
            }
            Spacer(Modifier.height(5.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(fmtPos(elapsedMs), color = Nova.text, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    "${fmtDuration((totalMs - elapsedMs).coerceAtLeast(0L))} left  ·  ends ${fmtTime(endClockMs)}",
                    color = Nova.textDim,
                    fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                (if (touch) Modifier.horizontalScroll(btnScroll) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                controls.forEachIndexed { i, c ->
                    val label = when (c) {
                        Ctl.PLAY_PAUSE -> if (paused) "Play" else "Pause"
                        Ctl.LIVE -> if (live && !paused) "Live" else "Go Live"
                        else -> c.label
                    }
                    CtlButton(
                        c, paused, if (narrow) "" else label, i == selected,
                        c == Ctl.LIVE && live && !paused, acc.c1,
                        touch = touch, onClick = { onActivate(i) }
                    )
                }
                if (touch && ch != null) {
                    TextBtn("CH −", acc.c1) { onChannel(-1) }
                    TextBtn("CH +", acc.c1) { onChannel(1) }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(live: Boolean, paused: Boolean, transcoded: Boolean, onDemand: Boolean = false) {
    val (text, color) = when {
        paused -> Pair("PAUSED", Color(0xFFFFC857))
        onDemand -> Pair("ON DEMAND", Nova.magenta)
        live -> Pair("LIVE", Color(0xFFFF4D6D))
        else -> Pair("TIME-SHIFT", Nova.violet)
    }
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.7f), shape)
            .padding(horizontal = 9.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (live && !paused) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text + (if (transcoded) "  ·  TRANSCODE" else ""),
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp
        )
    }
}

@Composable
private fun CtlButton(
    ctl: Ctl,
    paused: Boolean,
    label: String,
    focused: Boolean,
    dim: Boolean,
    accent: Color,
    touch: Boolean = false,
    onClick: () -> Unit = {}
) {
    val shape = RoundedCornerShape(50)
    val fg = if (focused) Color(0xFF0B0F24) else if (dim) Nova.textDim else Color.White
    Row(
        Modifier
            .shadow(if (focused) 14.dp else 0.dp, shape, ambientColor = accent, spotColor = accent)
            .clip(shape)
            .background(if (focused) tint(Color.White, accent, 0.25f) else Color(0xB3191922))
            .border(1.dp, if (focused) accent else accent.copy(alpha = 0.3f), shape)
            .tapOnly(onClick)
            .padding(horizontal = if (label.isEmpty()) 14.dp else 13.dp, vertical = if (touch) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CtlIcon(ctl, paused, fg)
        if (label.isNotEmpty()) {
            Spacer(Modifier.width(7.dp))
            Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Text-only touch button (channel down / up). */
@Composable
private fun TextBtn(text: String, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(Color(0xB3191922))
            .border(1.dp, accent.copy(alpha = 0.5f), shape)
            .tapOnly(onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun CtlIcon(ctl: Ctl, paused: Boolean, tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val sw = s * 0.11f
        when (ctl) {
            Ctl.PLAY_PAUSE -> {
                if (paused) {
                    val p = Path().apply {
                        moveTo(s * 0.26f, s * 0.12f)
                        lineTo(s * 0.88f, s * 0.5f)
                        lineTo(s * 0.26f, s * 0.88f)
                        close()
                    }
                    drawPath(p, tint)
                } else {
                    drawRoundRect(tint, Offset(s * 0.2f, s * 0.14f), Size(s * 0.22f, s * 0.72f), CornerRadius(s * 0.05f))
                    drawRoundRect(tint, Offset(s * 0.58f, s * 0.14f), Size(s * 0.22f, s * 0.72f), CornerRadius(s * 0.05f))
                }
            }
            Ctl.RESTART -> {
                drawRoundRect(tint, Offset(s * 0.12f, s * 0.16f), Size(s * 0.13f, s * 0.68f), CornerRadius(s * 0.04f))
                val p = Path().apply {
                    moveTo(s * 0.88f, s * 0.16f)
                    lineTo(s * 0.36f, s * 0.5f)
                    lineTo(s * 0.88f, s * 0.84f)
                    close()
                }
                drawPath(p, tint)
            }
            Ctl.LIVE -> {
                drawCircle(tint, s * 0.17f, Offset(s / 2f, s / 2f))
                drawCircle(tint, s * 0.38f, Offset(s / 2f, s / 2f), style = Stroke(width = sw))
            }
            Ctl.GUIDE -> {
                drawLine(tint, Offset(s * 0.14f, s * 0.24f), Offset(s * 0.86f, s * 0.24f), sw, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.14f, s * 0.5f), Offset(s * 0.86f, s * 0.5f), sw, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.14f, s * 0.76f), Offset(s * 0.6f, s * 0.76f), sw, StrokeCap.Round)
            }
            Ctl.SURF -> {
                drawRoundRect(
                    tint, Offset(s * 0.1f, s * 0.16f), Size(s * 0.8f, s * 0.54f), CornerRadius(s * 0.08f),
                    style = Stroke(width = sw)
                )
                drawLine(tint, Offset(s * 0.32f, s * 0.86f), Offset(s * 0.68f, s * 0.86f), sw, StrokeCap.Round)
            }
            Ctl.BACK10, Ctl.FWD30 -> {
                // two small triangles pointing back / ahead
                val dir = if (ctl == Ctl.FWD30) 1f else -1f
                for (x in listOf(0.14f, 0.52f)) {
                    val p = Path().apply {
                        moveTo(s * (if (dir > 0) x else x + 0.34f), s * 0.22f)
                        lineTo(s * (if (dir > 0) x + 0.34f else x), s * 0.5f)
                        lineTo(s * (if (dir > 0) x else x + 0.34f), s * 0.78f)
                        close()
                    }
                    drawPath(p, tint)
                }
            }
            Ctl.LIBRARY -> {
                for (x in listOf(0.12f, 0.56f)) {
                    for (y in listOf(0.12f, 0.56f)) {
                        drawRoundRect(tint, Offset(s * x, s * y), Size(s * 0.32f, s * 0.32f), CornerRadius(s * 0.05f))
                    }
                }
            }
            Ctl.TRACKS -> {
                drawRoundRect(
                    tint, Offset(s * 0.08f, s * 0.2f), Size(s * 0.84f, s * 0.6f), CornerRadius(s * 0.1f),
                    style = Stroke(width = sw)
                )
                drawLine(tint, Offset(s * 0.26f, s * 0.45f), Offset(s * 0.74f, s * 0.45f), sw * 0.9f, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.26f, s * 0.62f), Offset(s * 0.58f, s * 0.62f), sw * 0.9f, StrokeCap.Round)
            }
            Ctl.INFO -> {
                drawCircle(tint, s * 0.4f, Offset(s / 2f, s / 2f), style = Stroke(width = sw))
                drawCircle(tint, s * 0.06f, Offset(s / 2f, s * 0.3f))
                drawLine(tint, Offset(s / 2f, s * 0.45f), Offset(s / 2f, s * 0.72f), sw, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun InfoCard(entry: MediaEntry, lines: List<Pair<String, String>>, acc: Accent) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xD90D0D14))
            .border(1.dp, acc.c1.copy(alpha = 0.5f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        val meta = ArrayList<String>()
        if (entry.year > 0) meta.add(entry.year.toString())
        if (entry.mpaa.isNotEmpty()) meta.add(entry.mpaa)
        if (entry.rating > 0f) meta.add("★ " + String.format(java.util.Locale.US, "%.1f", entry.rating))
        if (entry.durationMs > 0L) meta.add(fmtDuration(entry.durationMs))
        if (entry.genres.isNotEmpty()) meta.add(entry.genres.take(3).joinToString(" / "))
        if (meta.isNotEmpty()) {
            Text(meta.joinToString("  ·  "), color = Nova.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (entry.overview.isNotEmpty()) {
            Text(entry.overview, color = Nova.textDim, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(2.dp))
        lines.forEach { (k, v) ->
            if (v.isNotEmpty()) {
                Row {
                    Text(k, color = acc.c1, fontSize = 11.sp, letterSpacing = 2.sp, modifier = Modifier.width(110.dp))
                    Text(v, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Channel surf: a small panel listing the neighbouring channels with what is on now
// ------------------------------------------------------------------------------------------------

@Composable
fun SurfPanel(
    channels: List<Channel>,
    selected: Int,
    nowMs: Long,
    currentId: String?,
    modifier: Modifier = Modifier,
    onPick: (Int) -> Unit = {}
) {
    val n = channels.size
    if (n == 0) return
    val shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
    val rows = Math.min(n, 5)
    val firstOff = -(rows / 2)

    Column(
        modifier
            .width(280.dp)
            .clip(shape)
            .background(Color(0xE60D0D14))
            .border(1.dp, Brush.verticalGradient(listOf(Color(0x802AF5FF), Color(0x80FF5CD6))), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text("CHANNEL TOGGLE", color = Nova.cyan, fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
        for (k in 0 until rows) {
            val off = firstOff + k
            val idx = Math.floorMod(selected + off, n)
            val ch = channels[idx]
            val p = Scheduler.programAt(ch, nowMs)
            if (off == 0) {
                SurfSelected(ch, p, nowMs, ch.id == currentId, Modifier.tapOnly { onPick(idx) })
            } else {
                SurfRow(ch, p, if (off < 0) "▲" else "▼", Modifier.tapOnly { onPick(idx) })
            }
        }
        Text(
            "▲▼ browse   OK tune   BACK close   (touch: tap a channel)",
            color = Nova.textDim,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun SurfRow(ch: Channel, p: Program?, arrow: String, tapMod: Modifier = Modifier) {
    Row(
        tapMod
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(arrow, color = Nova.textDim, fontSize = 11.sp, modifier = Modifier.width(18.dp))
        ChannelBadge(ch.iconKey, size = 38.dp, chId = ch.id)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "${ch.number}  ${ch.name}",
                color = Nova.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (p != null) {
                Text(
                    p.entry.displayTitle,
                    color = Nova.textDim,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SurfSelected(ch: Channel, p: Program?, nowMs: Long, isCurrent: Boolean, tapMod: Modifier = Modifier) {
    val acc = remember(ch.iconKey) { accentOf(ch.iconKey) }
    val shape = RoundedCornerShape(16.dp)
    val next = if (p != null) Scheduler.upcoming(ch, nowMs, 12 * 3_600_000L, 2).getOrNull(1) else null
    Column(
        tapMod
            .fillMaxWidth()
            .clip(shape)
            .background(tint(Nova.panelHi, acc.c1, 0.22f))
            .border(2.dp, acc.brush, shape)
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelBadge(ch.iconKey, size = 50.dp, chId = ch.id)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${"%02d".format(ch.number)}  ${ch.name}",
                    style = TextStyle(brush = acc.brush, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (isCurrent) "WATCHING NOW" else ch.kind.tag,
                    color = if (isCurrent) acc.c1 else Nova.textDim,
                    fontSize = 10.sp,
                    letterSpacing = 2.sp
                )
            }
        }
        if (p != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                p.entry.displayTitle,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val sub = p.entry.displaySub
            if (sub.isNotEmpty()) {
                Text(sub, color = Nova.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                "${fmtTime(p.startMs)} – ${fmtTime(p.contentEndMs)}",
                color = acc.c1,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(5.dp))
            val frac = ((nowMs - p.startMs).toFloat() / p.durationMs.toFloat()).coerceIn(0f, 1f)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0x33FFFFFF))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .background(acc.brush)
                )
            }
            if (next != null) {
                Spacer(Modifier.height(5.dp))
                Text(
                    "NEXT ${fmtTime(next.startMs)}  ${next.entry.displayTitle}",
                    color = Nova.textDim,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Small shared pieces
// ------------------------------------------------------------------------------------------------

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, accent: Color = Nova.cyan) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .clip(shape)
            .background(Color(0xCC0D0D14))
            .border(1.dp, accent.copy(alpha = 0.6f), shape)
            .padding(horizontal = 18.dp, vertical = 8.dp)
    ) {
        Text(text, color = accent, fontSize = 13.sp, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun EmptyState(busy: Boolean, status: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        ChannelIcon("tv", size = 96.dp)
        Spacer(Modifier.height(20.dp))
        Text(
            if (busy) "TUNING IN YOUR LIBRARY…" else "NO CHANNELS YET",
            style = TextStyle(brush = Nova.neon, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            if (status.isNotEmpty()) status else "Press OK (or tap the screen) to open Settings and connect Plex, Jellyfin or Emby",
            color = Nova.textDim,
            fontSize = 15.sp
        )
    }
}

// ------------------------------------------------------------------------------------------------
// Slate: shown instead of the picture between programmes (slotted channels) or when a title can't play
// ------------------------------------------------------------------------------------------------

@Composable
fun Slate(
    ch: Channel,
    headline: String,
    title: String,
    detail: String,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val acc = remember(ch.iconKey) { accentOf(ch.iconKey) }
    val head = if (isError) Nova.danger else acc.c1
    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(tint(Color(0xFF08080D), acc.c1, 0.16f), Color(0xFF050509))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 80.dp)) {
            ChannelBadge(ch.iconKey, size = 72.dp, chId = ch.id)
            Spacer(Modifier.height(16.dp))
            Text(headline, color = head, fontSize = 13.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                title,
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (detail.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(detail, color = Nova.text, fontSize = 15.sp, textAlign = TextAlign.Center)
            }
        }
    }
}


// ------------------------------------------------------------------------------------------------
// Two-way choice shown when BACK is pressed in the guide (TV): back to the picture, or leave the app
// ------------------------------------------------------------------------------------------------

@Composable
private fun ChoiceCard(
    letter: String,
    title: String,
    sub: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val base = if (focusRequester != null) modifier.focusRequester(focusRequester) else modifier
    Row(
        base
            .width(250.dp)
            .shadow(if (focused) 18.dp else 0.dp, shape, ambientColor = accent, spotColor = accent)
            .clip(shape)
            .background(if (focused) accent.copy(alpha = 0.24f) else accent.copy(alpha = 0.08f))
            .border(if (focused) 2.dp else 1.dp, if (focused) accent else accent.copy(alpha = 0.4f), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(50))
                .background(accent.copy(alpha = if (focused) 1f else 0.85f)),
            contentAlignment = Alignment.Center
        ) {
            Text(letter, color = Color(0xFF0B0B12), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = if (focused) Color.White else accent, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1)
            Text(sub, color = Nova.textDim, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun BackChoiceDialog(
    channelLabel: String,
    firstFocus: FocusRequester,
    onReturn: () -> Unit,
    onExit: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3000000)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .clip(shape)
                .background(Color(0xFF111119))
                .border(1.5.dp, Brush.horizontalGradient(listOf(Nova.cyan, Color(0xFFFF4D6D))), shape)
                .padding(horizontal = 26.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Leaving the guide", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ChoiceCard(
                    letter = "A",
                    title = "BACK TO TV",
                    sub = channelLabel,
                    accent = Nova.cyan,
                    onClick = onReturn,
                    focusRequester = firstFocus
                )
                ChoiceCard(
                    letter = "B",
                    title = "EXIT APP",
                    sub = "Close Bendit TV",
                    accent = Color(0xFFFF4D6D),
                    onClick = onExit
                )
            }
            Spacer(Modifier.height(12.dp))
            Text("BACK again returns to TV", color = Nova.textDim, fontSize = 11.sp, letterSpacing = 1.sp)
        }
    }
}


// ------------------------------------------------------------------------------------------------
// "Exit?" question shown when BACK is pressed on the plain picture
// ------------------------------------------------------------------------------------------------

@Composable
fun ExitDialog(noFocus: FocusRequester, onYes: () -> Unit, onNo: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3000000)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .width(460.dp)
                .clip(shape)
                .background(Color(0xFF111119))
                .border(1.5.dp, Brush.horizontalGradient(listOf(Color(0xFFFFB347), Color(0xFFFF6A2B))), shape)
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Exit Bendit TV?",
                color = Color.White,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Do you want to exit?",
                color = Nova.textDim,
                fontSize = 15.sp,
                lineHeight = 20.sp
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                NeonButton("YES, EXIT", onClick = onYes, accent = Nova.danger)
                NeonButton("NO, STAY", onClick = onNo, accent = Nova.cyan, focusRequester = noFocus)
            }
        }
    }
}

/** Benflix full-screen message: next episode coming up, or a title that can't be played. */
@Composable
fun VodSlate(headline: String, title: String, detail: String) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xF007070D)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Text(headline, color = Nova.cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
            Spacer(Modifier.height(10.dp))
            Text(title, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(detail, color = Nova.textDim, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}
