package app.controlme.ui.screens

import androidx.compose.foundation.background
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
import app.controlme.ui.theme.Palette

/** How many rows show before "Show all." */
private const val TOP_ROWS = 5

@Composable
fun TodayScreen(protection: Protection.Status, go: (Route) -> Unit, startByGroup: Boolean = false) {
    val context = LocalContext.current
    val engine = context.engine
    val state = rememberState()
    val now = rememberNow()
    val zone = engine.env.zone
    val today = Time.day(now, zone)
    val t = remember(state, now) { Summary.today(engine.env, state, now) }

    var byGroup by rememberSaveable { mutableStateOf(startByGroup) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var untracked by rememberSaveable { mutableStateOf(false) }
    val used = if (untracked) t.apps else t.trackedApps
    val groups = remember(state.rules, used) { Summary.byGroup(state.rules, used, t.siteUse) }
    val rows = if (byGroup) groups.size else used.size
    val shown = if (showAll) rows else minOf(rows, TOP_ROWS)

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item { ScreenTitle(Copy.TODAY, Copy.date(today)) }
        t.emergencyUntil?.let { ends -> item { EmergencyOnCard(Copy.emergencyUntil(ends, now, zone)) { engine.send { Event.EmergencyEnded(it) } } } }
        if (!t.emergencyReady) item { EmergencyUsedCard(Core.canOverride(state, engine.env, now, Bank.Apps), t.overridesLeft) }
        if (state.newApps.isNotEmpty()) item {
            NewAppsCard(state.newApps, onSort = { go(Route.SortNewApps) }) { engine.send { Event.NewAppsSorted(state.newApps.toSet(), it) } }
        }
        if (!protection.accessibility) item {
            CardBox(Modifier.padding(vertical = 8.dp), color = Palette.WarnBg, onClick = { go(Route.Setup) }) {
                Text(Copy.PROTECTION_OFF, color = Palette.Warn, modifier = Modifier.padding(16.dp))
            }
        }
        if (PhoneClock.isOff(state)) item { InfoNote(Copy.clockIsOff(now, zone), Palette.Warn); Gap(8.dp) }
        state.newZoneAt?.let { at -> item { InfoNote(Copy.newZone(at, zone)); Gap(8.dp) } }
        item { TimeRing(t, pace = state.rules.totalPlan?.amount == StepAmount.Pace) }
        if (t.gapTodayMs > 0) item { InfoNote(Copy.gap(t.gapTodayMs), Palette.Warn); Gap(8.dp) }
        item {
            val lockNow = t.lockdownNow
            val next = t.lockdownNext
            if (lockNow != null) {
                CardBox(Modifier.padding(vertical = 6.dp)) {
                    SettingRow(Copy.LOCKDOWN_ON, Copy.lockdownEnds(lockNow.endsAt, now, zone)) {
                        TextButton({ CoverActivity.show(context, Cover.Earn(OverrideTarget.Lockdown, Copy.LOCKDOWN.lowercase())) }) { Text(Copy.END_EARLY) }
                    }
                }
            } else if (next != null) {
                CardBox(Modifier.padding(vertical = 6.dp), onClick = { go(Route.Lockdown) }) {
                    SettingRow(Copy.lockdownStarts(next.startsAt, zone), Copy.lockdownUntil(next.endsAt, zone))
                }
            }
        }
        if (t.emergencyReady && t.emergencyUntil == null) item {
            LinkCard(Copy.EMERGENCY_BUTTON, Copy.emergencySub(state.rules.emergencyHours), Modifier.padding(vertical = 6.dp)) {
                CoverActivity.show(context, Cover.Emergency())
            }
        }
        item {
            val c = remember(state.usage, state.rules, today) { Trends.compare(state, engine.env, today) }
            LinkCard(
                c.nowMs?.let(Copy::perDay) ?: Copy.TRENDS, if (c.nowMs != null) Copy.trendChange(c) else Copy.TRENDS_NOT_YET,
                Modifier.padding(vertical = 6.dp),
            ) { go(Route.Trends(null)) }
        }
        if (t.pending.isNotEmpty()) item { PendingCards(t.pending) }
        item {
            SectionLabel(if (byGroup) Copy.TOP_GROUPS_TODAY else Copy.TOP_APPS_TODAY)
            Tabs(listOf(Copy.APPS, Copy.GROUPS), if (byGroup) 1 else 0) { byGroup = it == 1 }
            CheckRow(Copy.INCLUDE_UNTRACKED, untracked, color = Palette.Muted) { untracked = it }
        }
        if (rows == 0) item { Text(Copy.NO_APP_TIME_YET_TODAY, color = Palette.Muted, modifier = Modifier.padding(8.dp)) }
        items(shown) { i -> if (byGroup) GroupUseRow(groups[i], go) else AppUseRow(used[i], go) }
        if (rows > TOP_ROWS) item {
            TextButton({ showAll = !showAll }) { Text(if (showAll) Copy.SHOW_FEWER else Copy.showAll(rows)) }
        }
        item {
            Gap()
            CardBox {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(Copy.OVERRIDES_THIS_WEEK, color = Palette.Muted)
                    BankRow(Bank.Apps, t.overridesLeft, state.rules.overrides.weeklyBudget)
                    BankRow(Bank.Rules, t.ruleOverridesLeft, state.rules.overrides.ruleBudget)
                }
            }
            Gap(24.dp)
        }
    }
}

/** Shows while an emergency runs. */
@Composable
private fun EmergencyOnCard(title: String, onEnd: () -> Unit) = CardBox(Modifier.padding(vertical = 8.dp), color = Palette.WarnBg) {
    SettingRow(title, Copy.EMERGENCY_ON_BODY) { TextButton(onEnd) { Text(Copy.EMERGENCY_END, color = Palette.Warn) } }
}

/** Stays at the top of Today until you get your emergency back. */
@Composable
private fun EmergencyUsedCard(canEarn: Boolean, left: Int?) {
    val context = LocalContext.current
    PaddedCard(Modifier.padding(vertical = 8.dp), color = Palette.WarnBg) {
        Text(Copy.EMERGENCY_USED, color = Palette.Warn, style = MaterialTheme.typography.titleMedium)
        Hint(Copy.emergencyUsedBody(canEarn, left), Modifier.padding(vertical = 6.dp))
        if (canEarn) Button({ CoverActivity.show(context, Cover.Earn(OverrideTarget.EmergencyRefill, Copy.EMERGENCY_WHAT)) }) { Text(Copy.EMERGENCY_GET_BACK) }
    }
}

@Composable
private fun NewAppsCard(pkgs: List<String>, onSort: () -> Unit, onSkip: () -> Unit) {
    PaddedCard(Modifier.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            pkgs.take(4).forEach { AppIcon(it, 28.dp); Spacer(Modifier.width(6.dp)) }
            Text(Copy.newAppsCard(pkgs.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp))
        }
        Hint(Copy.NEW_APPS_HELP, Modifier.padding(vertical = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onSort) { Text(Copy.SORT_NOW) }
            TextButton(onSkip) { Text(Copy.NOT_NOW) }
        }
    }
}

/** Your time today inside a ring, and the next step of your plan. */
@Composable
private fun TimeRing(t: Today, pace: Boolean) {
    Box(Modifier.fillMaxWidth().height(220.dp).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        Ring(t.share, Modifier.size(190.dp), color = if (t.overMs != null) Palette.Bad else Palette.Accent)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Copy.duration(t.usedMs), style = MaterialTheme.typography.headlineLarge)
            Text(Copy.usedOf(t.limitMin), color = Palette.Muted)
            val over = t.overMs
            if (over != null) Text(Copy.over(over), color = Palette.Bad, fontWeight = FontWeight.SemiBold)
            else t.leftMs?.let { Text(Copy.left(it), color = Palette.Accent, fontWeight = FontWeight.SemiBold) }
        }
    }
    t.nextStep?.let { (day, min) ->
        Text(Copy.nextStep(day, min, pace), color = Palette.Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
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
        if (a.isSite) add(Copy.WEBSITE)
        add(Copy.usedOfLimit(a.usedMs, a.limitMin))
        a.maxOpens?.let { add(Copy.openedOf(a.opens, it)) }
        if (!a.counts && !a.isSite) add(Copy.kindName(Group.NotCounted)) else if (a.limitMin == null && a.maxOpens == null) add(Copy.NO_LIMIT)
    }.plus(listOfNotNull(a.emergencyMs.takeIf { it >= Time.MINUTE }?.let(Copy::inEmergency))).joinToString(" · ")
    UseRow(label, sub, a.limitMin, a.usedMs, onClick = { go(if (a.isSite) Route.Website(a.pkg) else Route.AppRules(a.pkg)) }) { AppIcon(a.pkg, 34.dp) }
}

@Composable
private fun GroupUseRow(g: GroupUse, go: (Route) -> Unit) {
    val id = g.id
    val used = Copy.usedOfLimit(if (g.limitMin != null) g.limitUsedMs else g.usedMs, g.limitMin)
    UseRow(g.name ?: Copy.NO_GROUP, "$used · ${Copy.appsUsed(g.apps.size)}", g.limitMin, g.limitUsedMs, onClick = if (id != null) ({ go(Route.Group(id)) }) else null, below = {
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
        Modifier.fillMaxWidth().clickableIf(onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Hint(sub)
            below()
        }
        limitMin?.let { lim ->
            val share = if (lim == 0) 1f else usedMs.toFloat() / (lim * Time.MINUTE)
            UsageBar(share, if (share >= 0.85f) Palette.Warn else Palette.Accent, Modifier.width(96.dp))
        }
    }
}
