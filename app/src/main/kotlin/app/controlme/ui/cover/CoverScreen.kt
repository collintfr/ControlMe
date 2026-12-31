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
import app.controlme.engine.uninstallIntent
import app.controlme.ui.*
import app.controlme.ui.screens.rememberState
import app.controlme.ui.theme.Palette
import kotlinx.coroutines.delay

/** Steps inside the cover: the first screen, then a challenge, then choosing how much time. */
private sealed interface Stage {
    data object Main : Stage
    data class Challenge(val kind: ChallengeKind, val target: OverrideTarget, val what: String) : Stage
    data class Emergency(val open: String) : Stage
    data class Picker(val target: OverrideTarget, val what: String) : Stage
    data class ChooseTime(val target: OverrideTarget, val what: String) : Stage
}

/** Starts a challenge to earn an override. */
private typealias Earn = (OverrideTarget, what: String, ChallengeKind) -> Unit

@Composable
fun CoverScreen(request: Cover, onLeave: () -> Unit, onFinish: () -> Unit) {
    val engine = LocalContext.current.engine
    var stage by remember(request) { mutableStateOf<Stage>(Stage.Main) }
    val earn: Earn = { target, what, kind -> stage = Stage.Challenge(kind, target, what) }
    fun earned(target: OverrideTarget, minutes: Int) {
        engine.send { Event.OverrideEarned(target, minutes, it) }
        onFinish()
    }
    val startEmergency: (String?) -> Unit = { open ->
        engine.send { Event.EmergencyStarted(it, open) }
        onFinish()
    }
    /** Opens another cover's screen inside this one. */
    fun more(c: Cover) {
        stage = when (c) {
            is Cover.Emergency -> Stage.Emergency(c.open.orEmpty())
            is Cover.Earn -> Stage.Picker(c.target, c.what)
            else -> stage
        }
    }

    CoverFrame {
        when (val s = stage) {
            Stage.Main -> when (request) {
                is Effect.Breather -> BreatherScreen(request, onLeave, ::more) {
                    engine.send { Event.BreatherDone(request.pkg, it) }
                    onFinish()
                }
                is Effect.Block -> BlockScreen(request, onLeave, ::more, earn)
                is Effect.Guard -> GuardScreen(request, onLeave, earn)
                is Cover.Earn -> ChallengePicker(request.target, request.what, onLeave, earn)
                is Cover.Emergency -> EmergencyScreen(onLeave) { startEmergency(request.open) }
            }
            is Stage.Emergency -> EmergencyScreen({ stage = Stage.Main }) { startEmergency(s.open) }
            is Stage.Picker -> ChallengePicker(s.target, s.what, { stage = Stage.Main }, earn)
            is Stage.Challenge -> ChallengeScreen(s.kind, Copy.whyNeed(s.target, s.what), onCancel = onLeave) {
                // A waiting change starts for good, so there's no time to choose.
                if (!s.target.timed) { stage = Stage.Main; earned(s.target, 1) }
                else stage = Stage.ChooseTime(s.target, s.what)
            }
            is Stage.ChooseTime -> ChooseTimeScreen(s.what, s.target) { earned(s.target, it) }
        }
    }
}

/** What the shield shows over a blocked app. Challenges open in [CoverActivity], because they need a keyboard.
 * [hasBar] means you can still reach the browser's address bar. */
@Composable
fun ShieldScreen(c: Cover, hasBar: Boolean = false, onClose: () -> Unit) {
    val context = LocalContext.current
    CoverFrame {
        when (c) {
            is Effect.Breather -> BreatherScreen(c, onClose, { CoverActivity.show(context, it) }) { context.engine.send { Event.BreatherDone(c.pkg, it) } }
            is Effect.Block -> BlockScreen(c, onClose, { CoverActivity.show(context, it) }, earn = null, hasBar)
            else -> {}
        }
    }
}

@Composable
private fun CoverFrame(content: @Composable BoxScope.() -> Unit) = Box(
    Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Palette.Glow, Palette.Bg), radius = 1400f)).systemBarsPadding().padding(24.dp),
    content = content,
)

@Composable
private fun BreatherScreen(r: Effect.Breather, onClose: () -> Unit, onMore: (Cover) -> Unit, onOpen: () -> Unit) {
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
        Gap(40.dp)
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
        BigButton(if (Sites.isSite(r.pkg)) Copy.GO_BACK else Copy.close(name), onClick = onClose)
        Gap()
        BigButton(Copy.openIn(name, left), enabled = left == 0, outlined = true, onClick = onOpen)
        EmergencyButton(r.pkg, onMore)
    }
}

/** Why the app is blocked. The shield can't show challenges, so it passes no [earn] and opens them with [onMore]. */
@Composable
private fun BlockScreen(r: Effect.Block, onClose: () -> Unit, onMore: (Cover) -> Unit, earn: Earn?, hasBar: Boolean = false) {
    val context = LocalContext.current
    val engine = context.engine
    val name = remember(r.pkg) { context.catalog.label(r.pkg) }
    val state = rememberState()
    val site = Sites.isSite(r.pkg)
    val limit = Limits.behind(r.reason, state, Time.day(engine.time(), engine.env.zone), r.rule)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Gap(24.dp)
        AppIcon(r.pkg, 64.dp)
        Gap(24.dp)
        Text(Copy.blockTitle(r, limit, state.rules.groupOf(r.rule)?.second?.name, context.catalog::label), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(Copy.blockBody(r.reason, r.opensAgainAt, engine.env.zone, site), color = Palette.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp))
        BigButton(if (Sites.isSite(r.pkg)) Copy.GO_BACK else Copy.close(name), onClick = onClose)
        if (site && earn == null) Hint(Copy.closeSite(hasBar), Modifier.padding(top = 8.dp))
        if (site && r.reason == BlockReason.Banned) Unit
        else if (r.reason == BlockReason.Banned) {
            Gap()
            BigButton(Copy.UNINSTALL, outlined = true) { context.startActivity(uninstallIntent(r.pkg)) }
        } else if (earn == null) {
            Gap()
            BigButton(Copy.EARN, enabled = r.canOverride, outlined = true) { onMore(r) }
            Text(Copy.overridesLeftLine(r.overridesLeft, Bank.Apps), color = Palette.Dim, modifier = Modifier.padding(top = 16.dp))
        } else {
            HorizontalDivider(color = Palette.Line, modifier = Modifier.padding(vertical = 24.dp))
            val target = if (r.reason == BlockReason.Lockdown) OverrideTarget.Lockdown else OverrideTarget.App(r.pkg)
            ChallengeChoices(target, name, if (r.canOverride) r.overridesLeft else 0, state.rules.overrides, earn)
        }
        EmergencyButton(r.pkg, onMore)
    }
}

/** Starts an emergency, or offers to earn it back if you've used it. */
@Composable
private fun EmergencyButton(pkg: String, onMore: (Cover) -> Unit) {
    val engine = LocalContext.current.engine
    val state = rememberState()
    val canEarn = Core.canOverride(state, engine.env, engine.time(), Bank.Apps)
    if (state.emergencyReady) {
        TextButton({ onMore(Cover.Emergency(pkg)) }, Modifier.padding(top = 12.dp)) { Text(Copy.EMERGENCY_BUTTON, color = Palette.Bad) }
    } else {
        TextButton({ onMore(Cover.Earn(OverrideTarget.EmergencyRefill, Copy.EMERGENCY_WHAT)) }, Modifier.padding(top = 12.dp), enabled = canEarn) {
            Text(if (canEarn) Copy.EMERGENCY_GET_BACK else Copy.EMERGENCY_USED)
        }
    }
}

/** Asks if you're sure, and says what an emergency does. */
@Composable
private fun EmergencyScreen(onCancel: () -> Unit, onStart: () -> Unit) {
    val state = rememberState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Gap(48.dp)
        Text(Copy.emergencyAskTitle(state.rules.emergencyHours), style = MaterialTheme.typography.headlineMedium)
        Gap(16.dp)
        PaddedCard {
            for (p in Copy.EMERGENCY_POINTS) Row(Modifier.padding(vertical = 6.dp)) {
                Text("•", color = Palette.Bad, modifier = Modifier.padding(end = 10.dp))
                Text(p)
            }
        }
        Gap(32.dp)
        BigButton(Copy.EMERGENCY_START, enabled = state.emergencyReady, onClick = onStart)
        Gap()
        BigButton(Copy.CANCEL, outlined = true, onClick = onCancel)
    }
}

@Composable
private fun GuardScreen(r: Effect.Guard, onBack: () -> Unit, earn: Earn) {
    val state = rememberState()
    var picking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Gap(64.dp)
        Text("🛡", fontSize = 56.sp)
        Gap(16.dp)
        Text(Copy.GUARD_TITLE, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(Copy.GUARD_BODY, color = Palette.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 16.dp))
        Text(Copy.looserWait(state.rules.loosenDelayMin), color = Palette.Muted, textAlign = TextAlign.Center)
        Gap(32.dp)
        BigButton(Copy.GO_BACK, onClick = onBack)
        Gap()
        if (!picking) {
            BigButton(Copy.EARN, outlined = true, enabled = r.canOverride) { picking = true }
            Text(Copy.overridesLeftLine(r.overridesLeft, Bank.Rules), color = Palette.Dim, modifier = Modifier.padding(top = 16.dp))
        } else {
            ChallengeChoices(OverrideTarget.Settings, Copy.SETTINGS_WHAT, r.overridesLeft, state.rules.overrides, earn)
        }
    }
}

@Composable
private fun ChallengePicker(target: OverrideTarget, what: String, onCancel: () -> Unit, earn: Earn) {
    val engine = LocalContext.current.engine
    val state = rememberState()
    val left = Core.overridesLeft(state, engine.env, engine.time(), target.bank)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Gap(32.dp)
        ChallengeChoices(target, what, left, state.rules.overrides, earn)
        Gap(24.dp)
        BigButton(Copy.CANCEL, outlined = true, onClick = onCancel)
    }
}

@Composable
private fun ChallengeChoices(target: OverrideTarget, what: String, left: Int?, settings: OverrideSettings, earn: Earn) {
    Column(Modifier.fillMaxWidth()) {
        Text(if (target == OverrideTarget.EmergencyRefill) Copy.EMERGENCY_GET_BACK else Copy.NEED_MORE, style = MaterialTheme.typography.titleMedium)
        Text(Copy.earnOverride(left, target.bank), color = Palette.Muted, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
        if (left != 0) {
            for (k in ChallengeKind.entries.filter { it in settings.kinds }) {
                CardBox(Modifier.padding(bottom = 10.dp), onClick = { earn(target, what, k) }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(CircleShape).background(Palette.AccentDark), contentAlignment = Alignment.Center) {
                            Text(symbol(k), color = Palette.Accent, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.padding(start = 14.dp).weight(1f)) {
                            Text(Copy.challengeName(k), fontWeight = FontWeight.SemiBold)
                            Hint(Copy.challengeHint(k, settings))
                        }
                        Text("›", color = Palette.Dim, fontSize = 22.sp)
                    }
                }
            }
            if (target.timed) Hint(Copy.CHOOSE_TIME_AFTER, Modifier.padding(top = 8.dp), Palette.Dim)
        }
    }
}

private fun symbol(k: ChallengeKind) = when (k) {
    ChallengeKind.Reason -> "✎"
    ChallengeKind.Slider -> "↔"
    ChallengeKind.TapOrder -> "#"
}

@Composable
private fun ChooseTimeScreen(what: String, target: OverrideTarget, onUnlock: (Int) -> Unit) {
    var minutes by remember { mutableIntStateOf(15) }
    var custom by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Gap(48.dp)
        Text(Copy.CHALLENGE_DONE, style = MaterialTheme.typography.headlineMedium)
        Text(Copy.PICK_ANY, color = Palette.Muted, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
        Text(Copy.UNLOCK_FOR, style = MaterialTheme.typography.titleMedium)
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in listOf(15, 30, 60)) {
                FilterChip(selected = !custom && minutes == m, onClick = { custom = false; minutes = m }, label = { Text(Copy.minutes(m)) })
            }
            FilterChip(selected = custom, onClick = { custom = true }, label = { Text(Copy.OTHER) })
        }
        if (custom) {
            Text(Copy.minutes(minutes), style = MaterialTheme.typography.titleLarge, color = Palette.Accent)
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
