package app.controlme.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.controlme.core.*
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

private enum class Picker { Limit, Wait, Times, Opens, Break }

/**
 * Picks how an app or a group is treated, and its optional rules.
 * [forGroup] changes the help text to talk about a group of apps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RulesEditor(r: AppRules, forGroup: Boolean, set: (AppRules) -> Unit) {
    var picker by remember { mutableStateOf<Picker?>(null) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Group.Normal, Group.Controlled, Group.Banned, Group.NotCounted, Group.Essential).forEach { g ->
            FilterChip(
                selected = r.group == g,
                onClick = { set(if (g == Group.Controlled) r.copy(group = g) else AppRules(group = g)) },
                label = { Text(groupLabel(g)) },
            )
        }
    }
    Text(if (forGroup) groupKindHelp(r.group) else groupHelp(r.group), color = Palette.Muted,
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))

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
    }

    val close = { picker = null }
    when (picker) {
        Picker.Limit -> NumberDialog(Copy.DAILY_TIME_LIMIT, r.dailyLimitMin, 5..480, 5, { Copy.minutes(it.toLong()) }, Copy.OFF, close) {
            set(r.copy(dailyLimitMin = it)); close()
        }
        Picker.Wait -> NumberDialog(Copy.WAIT_BEFORE_OPENING, r.breatherSec, 5..120, 5, { "$it seconds" }, Copy.OFF, close) {
            set(r.copy(breatherSec = it)); close()
        }
        Picker.Opens -> NumberDialog(Copy.OPENS_PER_DAY, r.maxOpensPerDay, 1..30, 1, { "$it times" }, Copy.OFF, close) {
            set(r.copy(maxOpensPerDay = it)); close()
        }
        Picker.Break -> NumberDialog(Copy.BREAK_REMINDER, r.breakReminderMin, 5..120, 5, { Copy.every(it) }, Copy.OFF, close) {
            set(r.copy(breakReminderMin = it)); close()
        }
        Picker.Times -> {
            val w = r.allowedTimes.firstOrNull() ?: TimeWindow(19 * 60, 21 * 60)
            WindowDialog(Copy.ALLOWED_TIMES, w.start, w.end, close) { s, e ->
                if (s != e) set(r.copy(allowedTimes = listOf(TimeWindow(s, e))))
                close()
            }
        }
        null -> {}
    }
}

@Composable
internal fun RuleRow(title: String, sub: String, on: Boolean, onToggle: (Boolean) -> Unit, onClick: (() -> Unit)? = null) {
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

fun groupKindHelp(g: Group) = when (g) {
    Group.Normal -> Copy.GROUP_HELP_NORMAL
    Group.Controlled -> Copy.GROUP_HELP_CONTROLLED
    Group.Banned -> Copy.GROUP_HELP_BANNED
    Group.NotCounted -> Copy.GROUP_HELP_NOT_COUNTED
    Group.Essential -> Copy.GROUP_HELP_ESSENTIAL
}
