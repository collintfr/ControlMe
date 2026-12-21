package app.controlme.ui.cover

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.controlme.core.ChallengeKind
import app.controlme.core.Challenges
import app.controlme.core.Copy
import app.controlme.engine
import app.controlme.ui.BigButton
import app.controlme.ui.InfoNote
import app.controlme.ui.theme.Palette

@Composable
fun ChallengeScreen(kind: ChallengeKind, what: String, onCancel: () -> Unit, onDone: () -> Unit) {
    val settings = LocalContext.current.engine.state.value.rules.overrides
    when (kind) {
        ChallengeKind.Reason -> ReasonChallenge(what, settings.reasonWords, onCancel, onDone)
        ChallengeKind.Slider -> SliderChallenge(settings.sliderRounds, onCancel, onDone)
        ChallengeKind.TapOrder -> TapChallenge(settings.tapRounds, onCancel, onDone)
    }
}

/** A text toolbar with no buttons, so there's no Paste. */
private object NoToolbar : TextToolbar {
    override val status = TextToolbarStatus.Hidden
    override fun hide() {}
    override fun showMenu(rect: Rect, onCopyRequested: (() -> Unit)?, onPasteRequested: (() -> Unit)?, onCutRequested: (() -> Unit)?, onSelectAllRequested: (() -> Unit)?) {}
}

/** Typing adds a few characters at a time. A bigger jump means text was pasted or dropped in. */
private const val PASTE_JUMP = 15

@Composable
private fun ReasonChallenge(what: String, needed: Int, onCancel: () -> Unit, onDone: () -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue("")) }
    var pasted by remember { mutableStateOf(false) }
    val check = Challenges.checkReason(value.text, pasted, needed)
    Column(Modifier.fillMaxSize()) {
        Text(Copy.challengeName(ChallengeKind.Reason), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        Text(Copy.whyNeed(what), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 16.dp))
        CompositionLocalProvider(LocalTextToolbar provides NoToolbar) {
            OutlinedTextField(
                value = value,
                onValueChange = { v ->
                    if (v.text.length - value.text.length > PASTE_JUMP) pasted = true
                    if (v.text.isEmpty()) pasted = false
                    value = v
                },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Copy.wordCount(check), color = Palette.Accent, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(12.dp))
            LinearProgressIndicator({ (check.counted.toFloat() / needed).coerceIn(0f, 1f) }, Modifier.weight(1f))
        }
        Text(
            check.problem?.takeIf { it != Challenges.ReasonProblem.TooShort }?.let(Copy::reasonProblem) ?: Copy.REASON_RULES,
            style = MaterialTheme.typography.bodySmall, color = if (pasted) Palette.Bad else Palette.Muted,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        if (pasted) TextButton({ value = TextFieldValue(""); pasted = false }) { Text(Copy.START_OVER) }
        BigButton(Copy.DONE, enabled = check.ok, onClick = onDone)
        Spacer(Modifier.height(8.dp))
        BigButton(Copy.CANCEL, outlined = true, onClick = onCancel)
    }
}

@Composable
private fun RoundDots(done: Int, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(total) { i ->
            Box(Modifier.size(10.dp).clip(CircleShape).background(when {
                i < done -> Palette.Ok
                i == done -> Palette.Accent
                else -> Palette.Surface2
            }))
        }
    }
}

@Composable
private fun SliderChallenge(rounds: Int, onCancel: () -> Unit, onDone: () -> Unit) {
    var s by remember { mutableStateOf(Challenges.Slider(System.nanoTime(), rounds)) }
    var value by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(s.finished) { if (s.finished) onDone() }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(Copy.challengeName(ChallengeKind.Slider), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        Spacer(Modifier.height(32.dp))
        Text(Copy.round(minOf(s.done + 1, rounds), rounds), color = Palette.Muted)
        Spacer(Modifier.height(8.dp))
        RoundDots(s.done, rounds)
        Spacer(Modifier.height(40.dp))
        Text(Copy.STOP_ON, style = MaterialTheme.typography.titleMedium)
        Text("${s.target}", fontSize = 96.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Accent)
        Spacer(Modifier.height(24.dp))
        Text("${value.toInt()}", style = MaterialTheme.typography.titleLarge)
        Slider(
            value = value,
            onValueChange = { value = it },
            onValueChangeFinished = { s = s.release(value.toInt()) },
            valueRange = 1f..100f,
            steps = 98,
        )
        Spacer(Modifier.height(24.dp))
        InfoNote(Copy.letGo(s.target))
        Spacer(Modifier.weight(1f))
        BigButton(Copy.CANCEL, outlined = true, onClick = onCancel)
    }
}

@Composable
private fun TapChallenge(rounds: Int, onCancel: () -> Unit, onDone: () -> Unit) {
    var t by remember { mutableStateOf(Challenges.TapOrder(System.nanoTime(), rounds)) }
    LaunchedEffect(t.finished) { if (t.finished) onDone() }
    Column(Modifier.fillMaxSize()) {
        Text(Copy.challengeName(ChallengeKind.TapOrder), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Copy.round(minOf(t.round + 1, rounds), rounds), color = Palette.Muted, modifier = Modifier.weight(1f))
            Text(Copy.nextTap(t.next), style = MaterialTheme.typography.titleLarge, color = Palette.Accent)
        }
        LazyVerticalGrid(GridCells.Fixed(5), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(t.layout) { n ->
                val done = n < t.next
                Box(
                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                        .background(if (done) Palette.Ok.copy(alpha = 0.15f) else Palette.Surface2)
                        .clickable(enabled = !done) { t = t.tap(n) },
                    contentAlignment = Alignment.Center,
                ) { Text(if (done) "✓" else "$n", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (done) Palette.Ok else Palette.Text) }
            }
        }
        Spacer(Modifier.height(16.dp))
        InfoNote(Copy.TAP_RULES)
        Spacer(Modifier.weight(1f))
        BigButton(Copy.CANCEL, outlined = true, onClick = onCancel)
    }
}
