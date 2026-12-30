package app.controlme.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.controlme.core.*
import app.controlme.ui.*

private val KINDS = listOf(Group.Normal, Group.Controlled, Group.Banned, Group.NotCounted, Group.Essential)
private val EVENING = TimeWindow(19 * 60, 21 * 60)

/**
 * Picks how an app or a group is treated, and its optional rules.
 * [forGroup] changes the help text to talk about a group of apps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RulesEditor(r: AppRules, forGroup: Boolean, set: (AppRules) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (g in KINDS) FilterChip(
            selected = r.group == g,
            onClick = { set(if (g == Group.Controlled) r.copy(group = g) else AppRules(group = g)) },
            label = { Text(groupLabel(g)) },
        )
    }
    Hint(if (forGroup) groupKindHelp(r.group) else groupHelp(r.group), Modifier.padding(8.dp))
    if (r.group != Group.Controlled) return

    SectionLabel(Copy.RULES_TURN_ON_ANY_YOU)
    CardBox {
        NumberRule(Copy.DAILY_TIME_LIMIT, r.dailyLimitMin, 60, 5..480, 5, Copy::aDay, Copy::minutes) { set(r.copy(dailyLimitMin = it)) }
        LineDivider()
        NumberRule(Copy.WAIT_BEFORE_OPENING, r.breatherSec, 30, 5..120, 5, Copy::secondsEachTime, Copy::seconds) { set(r.copy(breatherSec = it)) }
        LineDivider()
        AllowedTimesRule(r.allowedTimes.firstOrNull()) { set(r.copy(allowedTimes = listOfNotNull(it))) }
        LineDivider()
        NumberRule(Copy.OPENS_PER_DAY, r.maxOpensPerDay, 6, 1..30, 1, Copy::upToTimes, Copy::times) { set(r.copy(maxOpensPerDay = it)) }
        LineDivider()
        RuleRow(Copy.EARN_EVERY_OPEN, Copy.NEEDS_AN_OVERRIDE_EACH_TIME, r.overrideEveryOpen) { set(r.copy(overrideEveryOpen = it)) }
        LineDivider()
        NumberRule(Copy.BREAK_REMINDER, r.breakReminderMin, 20, 5..120, 5, Copy::every) { set(r.copy(breakReminderMin = it)) }
        LineDivider()
        RuleRow(Copy.COUNTS_TOWARD_DAILY_TOTAL, if (r.countsTowardTotal) Copy.ADDS_TO_YOUR_DAILY_TOTAL else Copy.DOESN_T_ADD_TO_YOUR, r.countsTowardTotal) {
            set(r.copy(countsTowardTotal = it))
        }
    }
}

@Composable
private fun AllowedTimesRule(window: TimeWindow?, onSet: (TimeWindow?) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    RuleRow(Copy.ALLOWED_TIMES, window?.let(Copy::span) ?: Copy.ANY_TIME, window != null, { picking = true }) { onSet(if (it) EVENING else null) }
    if (picking) WindowDialog(Copy.ALLOWED_TIMES, window ?: EVENING, { picking = false }, onSet)
}

fun groupLabel(g: Group) = when (g) {
    Group.Normal -> Copy.NO_RULES
    Group.Controlled -> Copy.CONTROLLED
    Group.Banned -> Copy.BANNED
    Group.NotCounted -> Copy.NOT_COUNTED
    Group.Essential -> Copy.ESSENTIAL
}

private fun groupHelp(g: Group) = when (g) {
    Group.Normal -> Copy.THIS_APP_HAS_NO_RULES
    Group.Controlled -> Copy.YOU_CHOOSE_HOW_THIS_APP
    Group.Banned -> Copy.CONTROLME_BLOCKS_THIS_APP_AND
    Group.NotCounted -> Copy.THIS_APP_S_TIME_DOESN
    Group.Essential -> Copy.THIS_APP_ALWAYS_OPENS_EVEN
}

private fun groupKindHelp(g: Group) = when (g) {
    Group.Normal -> Copy.GROUP_HELP_NORMAL
    Group.Controlled -> Copy.GROUP_HELP_CONTROLLED
    Group.Banned -> Copy.GROUP_HELP_BANNED
    Group.NotCounted -> Copy.GROUP_HELP_NOT_COUNTED
    Group.Essential -> Copy.GROUP_HELP_ESSENTIAL
}
