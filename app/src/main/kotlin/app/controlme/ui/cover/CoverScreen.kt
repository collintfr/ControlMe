package app.controlme.ui.cover

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.engine
import app.controlme.ui.AppIcon
import app.controlme.ui.BigButton
import app.controlme.ui.CardBox
import app.controlme.ui.Ring
import app.controlme.ui.theme.Palette
import kotlinx.coroutines.delay

/** Steps inside the cover: the first screen, then a challenge, then choosing how much time. */
private sealed interface Stage {
    data object Main : Stage
    data class Challenge(val kind: ChallengeKind, val target: OverrideTarget, val what: String) : Stage
    data class ChooseTime(val target: OverrideTarget, val what: String) : Stage
}

@Composable
fun CoverScreen(request: CoverRequest, onLeave: () -> Unit, onFinish: () -> Unit) {
    val context = LocalContext.current
    var stage by remember(request) {
        mutableStateOf<Stage>(Stage.Main)
    }
    val earn: (OverrideTarget, String, ChallengeKind) -> Unit = { t, w, k -> stage = Stage.Challenge(k, t, w) }

    Box(
        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color1, Palette.Bg), radius = 1400f))
            .systemBarsPadding().padding(24.dp),
    ) {
        when (val s = stage) {
            Stage.Main -> when (request) {
                is CoverRequest.Breather -> BreatherScreen(request, onLeave) {
                    context.engine.send { Event.BreatherDone(request.pkg, it) }
                    onFinish()
                }
                is CoverRequest.Block -> BlockScreen(request, onLeave, earn)
                is CoverRequest.Guard -> GuardScreen(request, onLeave, earn)
                is CoverRequest.Earn -> ChallengePicker(request.target, request.what, Core.overridesLeft(context.engine.state.value, context.engine.env, context.engine.time()), onLeave, earn)
            }
            is Stage.Challenge -> ChallengeScreen(s.kind, s.what, onCancel = onLeave) {
                stage = if (s.target is OverrideTarget.Pending) {
                    context.engine.send { t -> Event.OverrideEarned(s.target, 1, t) }
                    onFinish(); Stage.Main
                } else Stage.ChooseTime(s.target, s.what)
            }
            is Stage.ChooseTime -> ChooseTimeScreen(s.what, s.target) { minutes ->
                context.engine.send { t -> Event.OverrideEarned(s.target, minutes, t) }
                onFinish()
            }
        }
    }
}

private val Color1 = androidx.compose.ui.graphics.Color(0xFF1D2350)

@Composable
private fun BreatherScreen(r: CoverRequest.Breather, onClose: () -> Unit, onOpen: () -> Unit) {
    val context = LocalContext.current
    val name = remember(r.pkg) { context.catalog.label(r.pkg) }
    var left by remember(r) { mutableIntStateOf(r.seconds) }
    LaunchedEffect(r) { while (left > 0) { delay(1000); left-- } }
    val pulse = rememberInfiniteTransition(label = "breath").animateFloat(
        0.75f, 1.1f, infiniteRepeatable(tween(4000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "scale",
    )
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 32.dp)) {
            AppIcon(r.pkg, 24.dp); Spacer(Modifier.width(8.dp)); Text(name, color = Palette.Muted)
        }
        Spacer(Modifier.height(40.dp))
        Text(Copy.BREATHE_TITLE, style = MaterialTheme.typography.headlineLarge)
        Text(Copy.BREATHE_SUB, color = Palette.Muted, modifier = Modifier.padding(top = 8.dp))
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(240.dp).scale(pulse.value).clip(CircleShape).background(Palette.Accent.copy(alpha = 0.15f)))
            Box(Modifier.size(172.dp).scale(pulse.value).clip(CircleShape).background(Palette.Accent.copy(alpha = 0.25f)))
            Ring(1f - left.toFloat() / r.seconds.coerceAtLeast(1), Modifier.size(172.dp), stroke = 4.dp)
            Text("$left", fontSize = 52.sp, fontWeight = FontWeight.Bold)
        }
        Text(Copy.opensToday(name, r.opensToday), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Text(Copy.STILL_WANT, color = Palette.Muted, modifier = Modifier.padding(top = 4.dp, bottom = 32.dp))
        BigButton(Copy.close(name), onClick = onClose)
        Spacer(Modifier.height(12.dp))
        BigButton(Copy.openIn(name, left), enabled = left == 0, outlined = true, onClick = onOpen)
    }
}

@Composable
private fun BlockScreen(r: CoverRequest.Block, onClose: () -> Unit, earn: (OverrideTarget, String, ChallengeKind) -> Unit) {
    val context = LocalContext.current
    val engine = context.engine
    val name = remember(r.pkg) { context.catalog.label(r.pkg) }
    val state = engine.state.collectAsStateValue()
    val day = Time.day(engine.time(), engine.env.zone)
    val limit = if (r.reason == BlockReason.DailyTotal) Limits.totalMin(state, day) else Limits.appMin(state, day, r.pkg)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(24.dp))
        AppIcon(r.pkg, 64.dp)
        Spacer(Modifier.height(24.dp))
        Text(Copy.blockTitle(r.reason, name, limit, state.rules.groupOf(r.pkg)?.second?.name), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(Copy.blockBody(r.reason, r.opensAgainAt, engine.env.zone), color = Palette.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp))
        BigButton(Copy.close(name), onClick = onClose)
        if (r.reason == BlockReason.Banned) {
            Spacer(Modifier.height(12.dp))
            BigButton(Copy.UNINSTALL, outlined = true) {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:${r.pkg}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        } else {
            HorizontalDivider(color = Palette.Line, modifier = Modifier.padding(vertical = 24.dp))
            val target = if (r.reason == BlockReason.Lockdown) OverrideTarget.Lockdown else OverrideTarget.App(r.pkg)
            ChallengeChoices(target, name, if (r.canOverride) r.overridesLeft else 0, state.rules.overrides, earn)
        }
    }
}

@Composable
private fun GuardScreen(r: CoverRequest.Guard, onBack: () -> Unit, earn: (OverrideTarget, String, ChallengeKind) -> Unit) {
    val context = LocalContext.current
    val state = context.engine.state.collectAsStateValue()
    var picking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(64.dp))
        Text("🛡", fontSize = 56.sp)
        Spacer(Modifier.height(16.dp))
        Text(Copy.GUARD_TITLE, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(Copy.GUARD_BODY, color = Palette.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 16.dp))
        Text(Copy.looserWait(state.rules.loosenDelayMin), color = Palette.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        BigButton(Copy.GO_BACK, onClick = onBack)
        Spacer(Modifier.height(12.dp))
        if (!picking) {
            BigButton(Copy.EARN, outlined = true, enabled = r.canOverride) { picking = true }
            Text(Copy.overridesLeftLine(r.overridesLeft), color = Palette.Dim, modifier = Modifier.padding(top = 16.dp))
        } else {
            ChallengeChoices(OverrideTarget.Settings, Copy.SETTINGS_WHAT, r.overridesLeft, state.rules.overrides, earn)
        }
    }
}

@Composable
private fun ChallengePicker(target: OverrideTarget, what: String, left: Int?, onCancel: () -> Unit, earn: (OverrideTarget, String, ChallengeKind) -> Unit) {
    val state = LocalContext.current.engine.state.collectAsStateValue()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(32.dp))
        ChallengeChoices(target, what, left, state.rules.overrides, earn)
        Spacer(Modifier.height(24.dp))
        BigButton(Copy.CANCEL, outlined = true, onClick = onCancel)
    }
}

@Composable
private fun ChallengeChoices(target: OverrideTarget, what: String, left: Int?, settings: OverrideSettings, earn: (OverrideTarget, String, ChallengeKind) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(Copy.NEED_MORE, style = MaterialTheme.typography.titleMedium)
        Text(Copy.earnOverride(left), color = Palette.Muted, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
        if (left != 0) {
            for (k in ChallengeKind.entries.filter { it in settings.kinds }) {
                CardBox(Modifier.padding(bottom = 10.dp), onClick = { earn(target, what, k) }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(CircleShape).background(Palette.AccentDark), contentAlignment = Alignment.Center) {
                            Text(when (k) { ChallengeKind.Reason -> "✎"; ChallengeKind.Slider -> "↔"; ChallengeKind.TapOrder -> "#" }, color = Palette.Accent, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.padding(start = 14.dp).weight(1f)) {
                            Text(Copy.challengeName(k), fontWeight = FontWeight.SemiBold)
                            Text(Copy.challengeHint(k, settings), style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                        }
                        Text("›", color = Palette.Dim, fontSize = 22.sp)
                    }
                }
            }
            Text(Copy.CHOOSE_TIME_AFTER, color = Palette.Dim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ChooseTimeScreen(what: String, target: OverrideTarget, onUnlock: (Int) -> Unit) {
    var minutes by remember { mutableIntStateOf(15) }
    var custom by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(48.dp))
        Text(Copy.CHALLENGE_DONE, style = MaterialTheme.typography.headlineMedium)
        Text(Copy.PICK_ANY, color = Palette.Muted, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
        Text(Copy.UNLOCK_FOR, style = MaterialTheme.typography.titleMedium)
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in listOf(15, 30, 60)) {
                FilterChip(selected = !custom && minutes == m, onClick = { custom = false; minutes = m }, label = { Text(Copy.minutes(m.toLong())) })
            }
            FilterChip(selected = custom, onClick = { custom = true }, label = { Text(Copy.OTHER) })
        }
        if (custom) {
            Text(Copy.minutes(minutes.toLong()), style = MaterialTheme.typography.titleLarge, color = Palette.Accent)
            Slider(minutes.toFloat(), { minutes = (it / 5).toInt() * 5 }, valueRange = 5f..240f)
        }
        Spacer(Modifier.weight(1f))
        val label = when (target) {
            OverrideTarget.Lockdown -> Copy.endLockdownFor(minutes)
            OverrideTarget.Settings -> Copy.openSettingsFor(minutes)
            is OverrideTarget.FeedPart -> Copy.openFeedFor(target.feed, minutes)
            else -> Copy.unlock(what)
        }
        BigButton(label) { onUnlock(minutes) }
    }
}

@Composable
internal fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateValue(): T = collectAsState().value
