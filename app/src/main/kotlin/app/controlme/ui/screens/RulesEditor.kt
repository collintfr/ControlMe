package app.controlme.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.controlme.core.*
import app.controlme.ui.*

private val EVENING = TimeWindow(19 * 60, 21 * 60)

/**
 * Picks how an app or a group is treated, and its optional rules.
 * [forGroup] changes the help text to talk about a group of apps.
 */
@Composable
fun RulesEditor(r: AppRules, forGroup: Boolean, set: (AppRules) -> Unit) {
    Chips {
        for (g in Group.entries) Chip(Copy.kindName(g), r.group == g) { set(if (g == Group.Controlled) r.copy(group = g) else AppRules(group = g)) }
    }
    Hint(Copy.kindHelp(r.group, forGroup), Modifier.padding(8.dp))
    if (r.group == Group.Controlled) ControlledRules(r, site = false, set)
}

/** The same rules for a website or a category. [canBeNone] lets you turn its own rules off. */
@Composable
fun SiteRulesEditor(r: AppRules, canBeNone: Boolean, followsGroup: Boolean, set: (AppRules) -> Unit) {
    val none = if (followsGroup) Copy.FOLLOW_GROUP else Copy.OFF
    Chips {
        if (canBeNone) Chip(none, r.group == Group.Normal) { set(AppRules()) }
        Chip(Copy.kindName(Group.Controlled), r.group == Group.Controlled) { set(r.copy(group = Group.Controlled)) }
        Chip(Copy.BLOCKED, r.group == Group.Banned) { set(AppRules(Group.Banned)) }
    }
    val help = when (r.group) {
        Group.Controlled -> Copy.SITE_CONTROLLED
        Group.Banned -> Copy.SITE_BLOCKED
        else -> if (followsGroup) Copy.FOLLOW_GROUP_HELP else Copy.SITE_NORMAL
    }
    Hint(help, Modifier.padding(8.dp))
    if (r.group == Group.Controlled) ControlledRules(r, site = true, set)
}

@Composable
private fun ControlledRules(r: AppRules, site: Boolean, set: (AppRules) -> Unit) {
    SectionLabel(Copy.RULES_TURN_ON_ANY_YOU)
    RowsCard {
        NumberRule(Copy.DAILY_TIME_LIMIT, r.dailyLimitMin, 60, 5..480, 5, Copy::aDay, Copy::minutes) { set(r.copy(dailyLimitMin = it)) }
        NumberRule(if (site) Copy.WAIT_EVERY_VISIT else Copy.WAIT_BEFORE_OPENING, r.breatherSec, 30, 5..120, 5, Copy::secondsEachTime, Copy::seconds) { set(r.copy(breatherSec = it)) }
        AllowedTimesRule(r.allowedTimes.firstOrNull()) { set(r.copy(allowedTimes = listOfNotNull(it))) }
        NumberRule(if (site) Copy.VISITS_PER_DAY else Copy.OPENS_PER_DAY, r.maxOpensPerDay, 6, 1..30, 1, Copy::upToTimes, Copy::times) { set(r.copy(maxOpensPerDay = it)) }
        RuleRow(if (site) Copy.EARN_EVERY_VISIT else Copy.EARN_EVERY_OPEN, Copy.NEEDS_AN_OVERRIDE_EACH_TIME, r.overrideEveryOpen) { set(r.copy(overrideEveryOpen = it)) }
        NumberRule(Copy.BREAK_REMINDER, r.breakReminderMin, 20, 5..120, 5, Copy::every) { set(r.copy(breakReminderMin = it)) }
        // A website's time counts through its browser.
        if (!site) RuleRow(Copy.COUNTS_TOWARD_DAILY_TOTAL, if (r.countsTowardTotal) Copy.ADDS_TO_YOUR_DAILY_TOTAL else Copy.DOESN_T_ADD_TO_YOUR, r.countsTowardTotal) {
            set(r.copy(countsTowardTotal = it))
        }
    }
}

@Composable
private fun AllowedTimesRule(window: TimeWindow?, onSet: (TimeWindow?) -> Unit) {
    if (r.breatherSec != null) Hint(Copy.WAIT_GRACE, Modifier.padding(8.dp))
    var picking by remember { mutableStateOf(false) }
    RuleRow(Copy.ALLOWED_TIMES, window?.let(Copy::span) ?: Copy.ANY_TIME, window != null, { picking = true }) { onSet(if (it) EVENING else null) }
    if (picking) WindowDialog(Copy.ALLOWED_TIMES, window ?: EVENING, { picking = false }, onSet)
}
