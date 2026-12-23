package app.controlme.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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

/** How many rows show before "Show all." */
private const val TOP_ROWS = 5

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(protection: Protection.Status, go: (Route) -> Unit, startByGroup: Boolean = false) {
    val context = LocalContext.current
    val engine = context.engine
    val state = rememberState()
    val now = rememberNow()
    val zone = engine.env.zone
    val t = remember(state, now) { Summary.today(engine.env, state, now) }

    var byGroup by rememberSaveable { mutableStateOf(startByGroup) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var untracked by rememberSaveable { mutableStateOf(false) }
    val used = if (untracked) t.apps else t.trackedApps
    val groups = remember(state.rules, used) { Summary.byGroup(state.rules, used) }
    val rows = if (byGroup) groups.size else used.size
    val shown = if (showAll) rows else minOf(rows, TOP_ROWS)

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
                val pace = state.rules.totalPlan?.amount == StepAmount.Pace
                Text(if (pace) Copy.nextStepAtMost(day, min) else Copy.nextStep(day, min), color = Palette.Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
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
        item {
            val c = remember(state.usage, state.rules, Time.day(now, zone)) { Trends.compare(state, engine.env, Time.day(now, zone)) }
            CardBox(Modifier.padding(vertical = 6.dp), onClick = { go(Route.Trends(null)) }) {
                Row2(c.nowMs?.let { Copy.perDay(it) } ?: Copy.TRENDS, if (c.nowMs != null) Copy.trendChange(c) else Copy.TRENDS_NOT_YET) {
                    Text("›", color = Palette.Dim)
                }
            }
        }
        if (t.pending.isNotEmpty()) item { PendingCards(t.pending) }
        item {
            SectionLabel(if (byGroup) Copy.TOP_GROUPS_TODAY else Copy.TOP_APPS_TODAY)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(Copy.APPS, Copy.GROUPS).forEachIndexed { i, name ->
                    SegmentedButton(byGroup == (i == 1), { byGroup = i == 1 }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(name) }
                }
            }
            Row(Modifier.fillMaxWidth().clickable { untracked = !untracked }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(untracked, { untracked = it })
                Text(Copy.INCLUDE_UNTRACKED, color = Palette.Muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (rows == 0) item { Text(Copy.NO_APP_TIME_YET_TODAY, color = Palette.Muted, modifier = Modifier.padding(8.dp)) }
        items(shown) { i -> if (byGroup) GroupUseRow(groups[i], go) else AppUseRow(used[i], go) }
        if (rows > TOP_ROWS) item {
            TextButton({ showAll = !showAll }) { Text(if (showAll) Copy.SHOW_FEWER else Copy.showAll(rows)) }
        }
        item {
            Spacer(Modifier.height(12.dp))
            CardBox {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(Copy.OVERRIDES_THIS_WEEK, color = Palette.Muted)
                    BankRow(Bank.Apps, t.overridesLeft, t.overridesBudget)
                    BankRow(Bank.Rules, t.ruleOverridesLeft, t.ruleOverridesBudget)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Overrides used this week from one bank, with a dot for each. */
@Composable
private fun BankRow(bank: Bank, left: Int?, budget: Int?) {
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(Copy.bankName(bank), modifier = Modifier.weight(1f))
        Text(Copy.overridesLeft(left, budget), fontWeight = FontWeight.SemiBold)
        if (budget != null && budget <= 7) {
            Spacer(Modifier.width(8.dp))
            repeat(budget) { i ->
                Box(Modifier.padding(2.dp).size(10.dp).clip(CircleShape)
                    .background(if (i < budget - (left ?: 0)) Palette.Warn else Palette.Surface2))
            }
        }
    }
}

@Composable
private fun AppUseRow(a: AppUse, go: (Route) -> Unit) {
    val context = LocalContext.current
    val label = remember(a.pkg) { context.catalog.label(a.pkg) }
    val sub = buildList {
        add(Copy.duration(a.usedMs) + (a.limitMin?.let { " of ${Copy.minutes(it.toLong())}" } ?: ""))
        a.maxOpens?.let { add(Copy.openedOf(a.opens, it)) }
        if (!a.counts) add(Copy.NOT_COUNTED) else if (a.limitMin == null && a.maxOpens == null) add(Copy.NO_LIMIT)
    }.joinToString(" · ")
    UseRow(label, sub, a.limitMin, a.usedMs, onClick = { go(Route.AppRules(a.pkg)) }) { AppIcon(a.pkg, 34.dp) }
}

@Composable
private fun GroupUseRow(g: GroupUse, go: (Route) -> Unit) {
    val id = g.id
    val limit = g.limitMin
    val sub = listOf(
        if (limit != null) "${Copy.duration(g.limitUsedMs)} of ${Copy.minutes(limit.toLong())}" else Copy.duration(g.usedMs),
        Copy.appsUsed(g.apps.size),
    ).joinToString(" · ")
    UseRow(g.name ?: Copy.NO_GROUP, sub, limit, g.limitUsedMs, onClick = if (id != null) ({ go(Route.Group(id)) }) else null, below = {
        IconRow(g.apps, 6, 22.dp, Modifier.padding(top = 6.dp))
    }) { Box(Modifier.width(5.dp).height(52.dp).clip(CircleShape).background(groupColor(g.kind))) }
}

/** One line of today's use, with a bar when there's a limit. */
@Composable
private fun UseRow(
    title: String, sub: String, limitMin: Int?, usedMs: Long, onClick: (() -> Unit)?,
    below: @Composable () -> Unit = {}, leading: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
            below()
        }
        limitMin?.let { lim ->
            val share = if (lim == 0) 1f else usedMs.toFloat() / (lim * Time.MINUTE)
            UsageBar(share, if (share >= 0.85f) Palette.Warn else Palette.Accent, Modifier.width(96.dp))
        }
    }
}
