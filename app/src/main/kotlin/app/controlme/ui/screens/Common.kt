package app.controlme.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.engine
import app.controlme.ui.CardBox
import app.controlme.ui.InfoNote
import app.controlme.ui.cover.CoverActivity
import app.controlme.ui.cover.CoverRequest
import app.controlme.ui.theme.Palette
import kotlinx.coroutines.delay

/** The current time, refreshed every 30 seconds so screens stay fresh. */
@Composable
fun rememberNow(): Long {
    val engine = LocalContext.current.engine
    val now by produceState(engine.time()) { while (true) { value = engine.time(); delay(30_000) } }
    return now
}

@Composable
fun rememberState(): app.controlme.core.State = LocalContext.current.engine.state.collectAsState().value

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

/** Average daily use per app from Android's history. Empty without usage access. */
@Composable
fun rememberUsageAverages(): Map<String, Long> {
    val context = LocalContext.current
    val avg by produceState(emptyMap<String, Long>()) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.controlme.engine.UsageHistory.averagePerDay(context) }
    }
    return avg
}

/** Says how long looser changes wait, or when the grace period ends. */
@Composable
fun WaitNote(state: app.controlme.core.State) {
    val zone = LocalContext.current.engine.env.zone
    val now = rememberNow()
    val graceEnds = app.controlme.core.Core.graceEndsAt(state, now)
    InfoNote(
        if (graceEnds != null) Copy.graceNote(graceEnds, zone, state.rules.loosenDelayMin)
        else Copy.looserWait(state.rules.loosenDelayMin),
    )
}

/** Waiting changes, with Cancel and "Start now with an override". */
@Composable
fun PendingCards(pending: List<PendingChange>) {
    val context = LocalContext.current
    val zone = context.engine.env.zone
    for (p in pending) {
        CardBox(Modifier.padding(vertical = 6.dp), color = Palette.WarnBg) {
            Column(Modifier.padding(16.dp)) {
                Text(Copy.WAITING, color = Palette.Warn, style = MaterialTheme.typography.labelMedium)
                Text(Copy.describe(p.edit) { context.catalog.label(it) }, modifier = Modifier.padding(top = 4.dp))
                Text(Copy.startsAt(p.effectiveAt, zone), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ context.engine.send { Event.CancelPending(p.id, it) } }) { Text(Copy.CANCEL, color = Palette.Warn) }
                    TextButton({ CoverActivity.show(context, CoverRequest.Earn(OverrideTarget.Pending(p.id), Copy.describe(p.edit) { context.catalog.label(it) })) }) {
                        Text(Copy.START_NOW)
                    }
                }
            }
        }
    }
}
