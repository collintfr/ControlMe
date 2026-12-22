package app.controlme.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

private enum class Picker { Limit, Wait, Times, Opens, Break }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppRulesScreen(pkg: String, go: (Route) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val state = rememberState()
    val r = state.rules.app(pkg)
    val label = remember(pkg) { context.catalog.label(pkg) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    val set: (AppRules) -> Unit = { context.edit(Edit.SetApp(pkg, it)) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        ScreenTitle(label, groupLabel(r.group), onBack = back)
        val groups = listOf(Group.Normal, Group.Controlled, Group.Banned, Group.NotCounted, Group.Essential)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { g ->
                FilterChip(
                    selected = r.group == g,
                    onClick = { set(if (g == Group.Controlled) r.copy(group = g) else AppRules(group = g)) },
                    label = { Text(groupLabel(g)) },
                )
            }
        }
        Text(groupHelp(r.group), color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))

        if (r.group == Group.Controlled) {
            SectionLabel(Copy.RULES_TURN_ON_ANY_YOU)
            CardBox {
                RuleRow(Copy.DAILY_TIME_LIMIT, r.dailyLimitMin?.let { "${Copy.minutes(it.toLong())} a day" } ?: Copy.OFF, r.dailyLimitMin != null,
                    onToggle = { set(r.copy(dailyLimitMin = if (it) 60 else null)) }) { picker = Picker.Limit }
                LineDivider()
                RuleRow(Copy.WAIT_BEFORE_OPENING, r.breatherSec?.let { "$it seconds each time" } ?: Copy.OFF, r.breatherSec != null,
                    onToggle = { set(r.copy(breatherSec = if (it) 30 else null)) }) { picker = Picker.Wait }
                LineDivider()
                val w = r.allowedTimes.firstOrNull()
                RuleRow(Copy.ALLOWED_TIMES, w?.let { Copy.span(it.start, it.end) } ?: Copy.ANY_TIME, w != null,
                    onToggle = { set(r.copy(allowedTimes = if (it) listOf(TimeWindow(19 * 60, 21 * 60)) else emptyList())) }) { picker = Picker.Times }
                LineDivider()
                RuleRow(Copy.OPENS_PER_DAY, r.maxOpensPerDay?.let { "Up to $it times" } ?: Copy.OFF, r.maxOpensPerDay != null,
                    onToggle = { set(r.copy(maxOpensPerDay = if (it) 6 else null)) }) { picker = Picker.Opens }
                LineDivider()
                RuleRow(Copy.EARN_EVERY_OPEN, Copy.NEEDS_AN_OVERRIDE_EACH_TIME, r.overrideEveryOpen,
                    onToggle = { set(r.copy(overrideEveryOpen = it)) })
                LineDivider()
                RuleRow(Copy.BREAK_REMINDER, r.breakReminderMin?.let { Copy.every(it) } ?: Copy.OFF, r.breakReminderMin != null,
                    onToggle = { set(r.copy(breakReminderMin = if (it) 20 else null)) }) { picker = Picker.Break }
                LineDivider()
                RuleRow(Copy.COUNTS_TOWARD_DAILY_TOTAL, if (r.countsTowardTotal) Copy.ADDS_TO_YOUR_DAILY_TOTAL else Copy.DOESN_T_ADD_TO_YOUR, r.countsTowardTotal,
                    onToggle = { set(r.copy(countsTowardTotal = it)) })
            }
            Spacer(Modifier.height(12.dp))
            CardBox(onClick = { go(Route.AppPlan(pkg)) }) {
                Row2(Copy.STEP_DOWN_PLAN, if (pkg in state.rules.appPlans) Copy.ON_THIS_APP_S_LIMIT else Copy.OFF_LOWER_THIS_APP_S) {
                    Text("›", color = Palette.Dim)
                }
            }
        }

        val mine = state.pending.filter { it.edit.key == "app:$pkg" || it.edit.key == "appPlan:$pkg" }
        if (mine.isNotEmpty()) { Spacer(Modifier.height(12.dp)); PendingCards(mine) }
        Spacer(Modifier.height(12.dp))
        InfoNote(Copy.looserWait(state.rules.loosenDelayHours))
        if (r.group != Group.Normal) {
            TextButton({ set(AppRules()) }, Modifier.padding(top = 8.dp)) { Text(Copy.removeAllRules(label), color = Palette.Muted) }
        }
        Spacer(Modifier.height(24.dp))
    }

    when (picker) {
        Picker.Limit -> NumberDialog(Copy.DAILY_TIME_LIMIT, r.dailyLimitMin, 5..480, 5, { Copy.minutes(it.toLong()) }, Copy.OFF, { picker = null }) {
            set(r.copy(dailyLimitMin = it)); picker = null
        }
        Picker.Wait -> NumberDialog(Copy.WAIT_BEFORE_OPENING, r.breatherSec, 5..120, 5, { "$it seconds" }, Copy.OFF, { picker = null }) {
            set(r.copy(breatherSec = it)); picker = null
        }
        Picker.Opens -> NumberDialog(Copy.OPENS_PER_DAY, r.maxOpensPerDay, 1..30, 1, { "$it times" }, Copy.OFF, { picker = null }) {
            set(r.copy(maxOpensPerDay = it)); picker = null
        }
        Picker.Break -> NumberDialog(Copy.BREAK_REMINDER, r.breakReminderMin, 5..120, 5, { Copy.every(it) }, Copy.OFF, { picker = null }) {
            set(r.copy(breakReminderMin = it)); picker = null
        }
        Picker.Times -> {
            val w = r.allowedTimes.firstOrNull() ?: TimeWindow(19 * 60, 21 * 60)
            WindowDialog(Copy.ALLOWED_TIMES, w.start, w.end, { picker = null }) { s, e ->
                if (s != e) set(r.copy(allowedTimes = listOf(TimeWindow(s, e))))
                picker = null
            }
        }
        null -> {}
    }
}

@Composable
private fun RuleRow(title: String, sub: String, on: Boolean, onToggle: (Boolean) -> Unit, onClick: (() -> Unit)? = null) {
    Row2(title, sub, subColor = if (on) Palette.Accent else Palette.Dim, onClick = if (on) onClick else null) {
        Switch(on, onToggle)
    }
}

fun groupLabel(g: Group) = when (g) {
    Group.Normal -> Copy.NO_RULES
    Group.Controlled -> Copy.CONTROLLED
    Group.Banned -> Copy.BANNED
    Group.NotCounted -> Copy.NOT_COUNTED
    Group.Essential -> Copy.ESSENTIAL
}

fun groupHelp(g: Group) = when (g) {
    Group.Normal -> Copy.THIS_APP_HAS_NO_RULES
    Group.Controlled -> Copy.YOU_CHOOSE_HOW_THIS_APP
    Group.Banned -> Copy.CONTROLME_BLOCKS_THIS_APP_AND
    Group.NotCounted -> Copy.THIS_APP_S_TIME_DOESN
    Group.Essential -> Copy.THIS_APP_ALWAYS_OPENS_EVEN
}
