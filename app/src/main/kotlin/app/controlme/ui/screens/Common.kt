package app.controlme.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.core.State
import app.controlme.engine
import app.controlme.engine.AppInfo
import app.controlme.engine.UsageHistory
import app.controlme.ui.*
import app.controlme.ui.cover.CoverActivity
import app.controlme.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Sends a rule change. The core decides if it starts now or waits. */
fun Context.edit(e: Edit) = engine.send { Event.EditRules(e, it) }

/** Adds a group and returns its id. */
fun Context.addGroup(name: String, apps: Set<String> = emptySet()): String {
    val id = Clusters.newId(engine.state.value.rules.groups.keys)
    edit(Edit.SetGroup(id, AppGroup(name, apps)))
    return id
}

/** Puts [pkg] in a group, or takes it out of its group when [groupId] is null. */
fun Context.moveApp(pkg: String, groupId: String?) { engine.state.value.rules.moveApp(pkg, groupId)?.let(::edit) }

/** The current time, refreshed every 30 seconds so screens stay fresh. */
@Composable
fun rememberNow(): Long {
    val engine = LocalContext.current.engine
    val now by produceState(engine.time()) { while (true) { value = engine.time(); delay(30_000) } }
    return now
}

@Composable
fun rememberState(): State = LocalContext.current.engine.state.collectAsState().value

@Composable
fun rememberApps(): List<AppInfo> = rememberLoaded(emptyList()) { catalog.launchable() }

/** Apps your phone needs. ControlMe ignores any rules you set for them before, so lists leave them out. */
val Context.systemApps: Set<String> get() = engine.env.alwaysAllowed

/** The group without its system apps, for showing on screen. */
fun AppGroup.without(hidden: Set<String>) = copy(apps = apps - hidden)

/** Average daily use per app from Android's history. Empty without usage access. Pass [access] to read it again when it changes. */
@Composable
fun rememberUsageAverages(access: Boolean? = null): Map<String, Long> = rememberLoaded(emptyMap(), access) { UsageHistory.averagePerDay(this) }

/** Reads something slow in the background. Gives [first] until it's ready. */
@Composable
fun <T> rememberLoaded(first: T, key: Any? = null, load: Context.() -> T): T {
    val context = LocalContext.current
    return produceState(first, key) { value = withContext(Dispatchers.IO) { context.load() } }.value
}

@Composable
fun ScreenTitle(text: String, sub: String? = null, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack) { Text("←", style = MaterialTheme.typography.titleLarge) }
        Column(Modifier.padding(start = if (onBack == null) 8.dp else 0.dp)) {
            Text(text, style = if (onBack == null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge)
            if (sub != null) Text(sub, color = Palette.Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Says how long looser changes wait, or when the grace period ends. */
@Composable
fun WaitNote(state: State) {
    val zone = LocalContext.current.engine.env.zone
    val graceEnds = Core.graceEndsAt(state, rememberNow())
    val delay = state.rules.loosenDelayMin
    InfoNote(if (graceEnds != null) Copy.graceNote(graceEnds, zone, delay) else Copy.looserWait(delay))
}

/** The waiting changes that [mine] picks, with space above them. Shows nothing if there are none. */
@Composable
fun WaitingChanges(state: State, mine: (Edit) -> Boolean) {
    val waiting = state.pending.filter { mine(it.edit) }
    if (waiting.isEmpty()) return
    Gap()
    PendingCards(waiting)
}

/** Waiting changes, with Cancel and "Start now with an override". */
@Composable
fun PendingCards(pending: List<PendingChange>) {
    val context = LocalContext.current
    for (p in pending) {
        val what = Copy.describe(p.edit, context.catalog::label)
        PaddedCard(Modifier.padding(vertical = 6.dp), color = Palette.WarnBg) {
            Text(Copy.WAITING, color = Palette.Warn, style = MaterialTheme.typography.labelMedium)
            Text(what, modifier = Modifier.padding(top = 4.dp))
            Hint(Copy.startsAt(p.effectiveAt, context.engine.env.zone))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ context.engine.send { Event.CancelPending(p.id, it) } }) { Text(Copy.CANCEL, color = Palette.Warn) }
                TextButton({ CoverActivity.show(context, Cover.Earn(OverrideTarget.Pending(p.id), what)) }) { Text(Copy.START_NOW) }
            }
        }
    }
}
