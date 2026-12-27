package app.novatv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.novatv.AppViewModel
import kotlinx.coroutines.delay

/** First screen after the logo: live channels (Benlive) or pick-your-own (Benflix). */
@Composable
fun HomeScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val status by vm.status.collectAsState()
    val liveFocus = remember { FocusRequester() }
    val flixFocus = remember { FocusRequester() }
    val exitNoFocus = remember { FocusRequester() }
    var exitAsk by remember { mutableStateOf(false) }

    LaunchedEffect(exitAsk) {
        delay(150L)
        try {
            when {
                exitAsk -> exitNoFocus.requestFocus()
                vm.lastWasFlix -> flixFocus.requestFocus()
                else -> liveFocus.requestFocus()
            }
        } catch (e: Exception) {
            // not laid out yet
        }
    }
    BackHandler { exitAsk = !exitAsk }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Nova.bg, Color(0xFF130A2A))))
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 40.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "BENDIT TV",
                style = TextStyle(brush = Nova.neon, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 8.sp)
            )
            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                ModeCard("Benlive", "LIVE TV", "Channels that are always on", Nova.cyan, liveFocus, Modifier.weight(1f, false)) {
                    vm.openLive()
                }
                Spacer(Modifier.width(28.dp))
                ModeCard("Benflix", "ON DEMAND", "Pick any movie or series", Nova.magenta, flixFocus, Modifier.weight(1f, false)) {
                    vm.openFlix()
                }
            }
            Spacer(Modifier.height(28.dp))
            NeonButton("SETTINGS", onClick = { vm.openSettings() }, accent = Nova.violet, compact = true)
            if (status.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(status, color = Nova.textDim, fontSize = 13.sp, maxLines = 2)
            }
        }
        if (exitAsk) {
            ExitDialog(
                noFocus = exitNoFocus,
                onYes = { (ctx as? android.app.Activity)?.finish() },
                onNo = { exitAsk = false }
            )
        }
    }
}

@Composable
private fun ModeCard(
    name: String,
    tag: String,
    hint: String,
    accent: Color,
    focus: FocusRequester,
    modifier: Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .width(300.dp)
            .focusRequester(focus)
            .shadow(if (focused) 28.dp else 0.dp, shape, ambientColor = accent, spotColor = accent)
            .clip(shape)
            .background(tint(Nova.panel, accent, if (focused) 0.28f else 0.08f))
            .border(if (focused) 3.dp else 1.dp, accent.copy(alpha = if (focused) 1f else 0.4f), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(tag, color = accent, fontSize = 12.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(name, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        Text(hint, color = Nova.textDim, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}
