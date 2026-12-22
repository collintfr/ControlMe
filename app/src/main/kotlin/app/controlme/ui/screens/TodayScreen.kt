package app.controlme.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.engine
import app.controlme.engine.Protection
import app.controlme.ui.*
import app.controlme.ui.cover.CoverActivity
import app.controlme.ui.cover.CoverRequest
import app.controlme.ui.theme.Palette

@Composable
fun TodayScreen(protection: Protection.Status, go: (Route) -> Unit) {
    val context = LocalContext.current
    val engine = context.engine
    val state = rememberState()
    val now = rememberNow()
    val zone = engine.env.zone
    val t = remember(state, now) { Summary.today(engine.env, state, now) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item { ScreenTitle(Copy.TODAY, Copy.date(Time.day(now, zone))) }
        if (state.newApps.isNotEmpty()) item {
            CardBox(Modifier.padding(vertical = 8.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        state.newApps.take(4).forEach { AppIcon(it, 28.dp); Spacer(Modifier.width(6.dp)) }
                        Text(Copy.newAppsCard(state.newApps.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp))
                    }
                    Text(Copy.NEW_APPS_HELP, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ go(Route.SortNewApps) }) { Text(Copy.SORT_NOW) }
                        TextButton({ engine.send { Event.NewAppsSorted(state.newApps.toSet(), it) } }) { Text(Copy.NOT_NOW) }
                    }
                }
            }
        }
        if (!protection.accessibility) item {
            CardBox(Modifier.padding(vertical = 8.dp), color = Palette.WarnBg, onClick = { go(Route.Setup) }) {
                Text(Copy.PROTECTION_OFF, color = Palette.Warn, modifier = Modifier.padding(16.dp))
            }
        }
        item {
            Box(Modifier.fillMaxWidth().height(220.dp).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                Ring(t.share, Modifier.size(190.dp), color = if (t.share >= 1f) Palette.Warn else Palette.Accent)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Copy.duration(t.usedMs), style = MaterialTheme.typography.headlineLarge)
                    Text(Copy.usedOf(t.usedMs, t.limitMin), color = Palette.Muted)
                    t.leftMs?.let { Text(Copy.left(it), color = Palette.Accent, fontWeight = FontWeight.SemiBold) }
                }
            }
            t.nextStep?.let { (day, min) ->
                Text(Copy.nextStep(day, min), color = Palette.Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
            }
        }
        if (t.gapTodayMs > 0) item { InfoNote(Copy.gap(t.gapTodayMs), Palette.Warn); Spacer(Modifier.height(8.dp)) }
        item {
            val lockNow = t.lockdownNow
            val next = t.lockdownNext
            if (lockNow != null) {
                CardBox(Modifier.padding(vertical = 6.dp)) {
                    Row2(Copy.LOCKDOWN_ON, Copy.lockdownEnds(lockNow.endsAt, now, zone)) {
                        TextButton({ CoverActivity.show(context, CoverRequest.Earn(OverrideTarget.Lockdown, "lockdown")) }) { Text(Copy.END_EARLY) }
                    }
                }
            } else if (next != null) {
                CardBox(Modifier.padding(vertical = 6.dp), onClick = { go(Route.Lockdown) }) {
                    Row2(Copy.lockdownStarts(next.startsAt, zone), Copy.lockdownUntil(next.endsAt, zone))
                }
            }
        }
        if (t.pending.isNotEmpty()) item { PendingCards(t.pending) }
        item { SectionLabel(Copy.TOP_APPS_TODAY) }
        if (t.apps.isEmpty()) item { Text(Copy.NO_APP_TIME_YET_TODAY, color = Palette.Muted, modifier = Modifier.padding(8.dp)) }
        items(t.apps.size.coerceAtMost(8)) { i ->
            val a = t.apps[i]
            val label = remember(a.pkg) { context.catalog.label(a.pkg) }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(a.pkg, 34.dp)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(label, fontWeight = FontWeight.SemiBold)
                    val sub = buildList {
                        add(Copy.duration(a.usedMs) + (a.limitMin?.let { " of ${Copy.minutes(it.toLong())}" } ?: ""))
                        a.maxOpens?.let { add(Copy.openedOf(a.opens, it)) }
                        if (!a.counts) add(Copy.NOT_COUNTED) else if (a.limitMin == null && a.maxOpens == null) add(Copy.NO_LIMIT)
                    }.joinToString(" · ")
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                }
                a.limitMin?.let { lim ->
                    val share = if (lim == 0) 1f else a.usedMs.toFloat() / (lim * Time.MINUTE)
                    UsageBar(share, if (share >= 0.85f) Palette.Warn else Palette.Accent, Modifier.width(96.dp))
                }
            }
        }
        item {
            Spacer(Modifier.height(12.dp))
            CardBox {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Copy.OVERRIDES_THIS_WEEK, color = Palette.Muted, modifier = Modifier.weight(1f))
                    Text(Copy.overridesLeft(t.overridesLeft, t.overridesBudget), fontWeight = FontWeight.SemiBold)
                    val budget = t.overridesBudget
                    if (budget != null && budget <= 10) {
                        Spacer(Modifier.width(8.dp))
                        repeat(budget) { i ->
                            Box(Modifier.padding(2.dp).size(10.dp).clip(CircleShape)
                                .background(if (i < budget - (t.overridesLeft ?: 0)) Palette.Warn else Palette.Surface2))
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
