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
 * [now] is the rules in force, if a change to [r] still waits. [forGroup] changes the help text to talk about a group of apps.
 */
@Composable
fun RulesEditor(r: AppRules, forGroup: Boolean, now: AppRules = r, set: (AppRules) -> Unit) {
    Chips {
        for (g in Group.entries) Chip(Copy.kindName(g), r.group == g) { set(if (g == Group.Controlled) r.copy(group = g) else AppRules(group = g)) }
    }
    UntilHint(was(now.group, r.group, Copy::kindName), Modifier.padding(start = 8.dp))
    Hint(Copy.kindHelp(r.group, forGroup), Modifier.padding(8.dp))
    if (r.group == Group.Controlled) ControlledRules(r, now, site = false, set)
}

/** The same rules for a website or a category. [canBeNone] lets you turn its own rules off. */
@Composable
fun SiteRulesEditor(r: AppRules, canBeNone: Boolean, followsGroup: Boolean, now: AppRules = r, set: (AppRules) -> Unit) {
    val none = if (followsGroup) Copy.FOLLOW_GROUP else Copy.OFF
    Chips {
        if (canBeNone) Chip(none, r.group == Group.Normal) { set(AppRules()) }
        Chip(Copy.kindName(Group.Controlled), r.group == Group.Controlled) { set(r.copy(group = Group.Controlled)) }
        Chip(Copy.BLOCKED, r.group == Group.Banned) { set(AppRules(Group.Banned)) }
    }
    UntilHint(was(now.group, r.group) { if (it == Group.Normal) none else if (it == Group.Banned) Copy.BLOCKED else Copy.kindName(it) }, Modifier.padding(start = 8.dp))
    val help = when (r.group) {
        Group.Controlled -> Copy.SITE_CONTROLLED
        Group.Banned -> Copy.SITE_BLOCKED
        else -> if (followsGroup) Copy.FOLLOW_GROUP_HELP else Copy.SITE_NORMAL
    }
    Hint(help, Modifier.padding(8.dp))
    if (r.group == Group.Controlled) ControlledRules(r, now, site = true, set)
}

@Composable
private fun ControlledRules(r: AppRules, inForce: AppRules, site: Boolean, set: (AppRules) -> Unit) {
    // The kind of rule is changing, so the line under it already says what applies now.
    val now = if (inForce.group == r.group) inForce else r
    SectionLabel(Copy.RULES_TURN_ON_ANY_YOU)
    RowsCard {
        NumberRule(Copy.DAILY_TIME_LIMIT, r.dailyLimitMin, 60, 5..480, 5, Copy::aDay, Copy::minutes, now = now.dailyLimitMin) { set(r.copy(dailyLimitMin = it)) }
        NumberRule(if (site) Copy.WAIT_EVERY_VISIT else Copy.WAIT_BEFORE_OPENING, r.breatherSec, 30, 5..120, 5, Copy::secondsEachTime, Copy::seconds, now = now.breatherSec) { set(r.copy(breatherSec = it)) }
        AllowedTimesRule(r.allowedTimes.firstOrNull(), now.allowedTimes.firstOrNull()) { set(r.copy(allowedTimes = listOfNotNull(it))) }
        NumberRule(if (site) Copy.VISITS_PER_DAY else Copy.OPENS_PER_DAY, r.maxOpensPerDay, 6, 1..30, 1, Copy::upToTimes, Copy::times, now = now.maxOpensPerDay) { set(r.copy(maxOpensPerDay = it)) }
        RuleRow(if (site) Copy.EARN_EVERY_VISIT else Copy.EARN_EVERY_OPEN, Copy.NEEDS_AN_OVERRIDE_EACH_TIME, r.overrideEveryOpen, was = was(now.overrideEveryOpen, r.overrideEveryOpen, Copy::onOff)) { set(r.copy(overrideEveryOpen = it)) }
        NumberRule(Copy.BREAK_REMINDER, r.breakReminderMin, 20, 5..120, 5, Copy::every, now = now.breakReminderMin) { set(r.copy(breakReminderMin = it)) }
        // A website's time counts through its browser.
        if (!site) RuleRow(Copy.COUNTS_TOWARD_DAILY_TOTAL, if (r.countsTowardTotal) Copy.ADDS_TO_YOUR_DAILY_TOTAL else Copy.DOESN_T_ADD_TO_YOUR, r.countsTowardTotal, was = was(now.countsTowardTotal, r.countsTowardTotal, Copy::onOff)) {
            set(r.copy(countsTowardTotal = it))
        }
    }
    if (r.breatherSec != null) Hint(Copy.WAIT_GRACE, Modifier.padding(8.dp))
}

@Composable
private fun AllowedTimesRule(window: TimeWindow?, now: TimeWindow?, onSet: (TimeWindow?) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    fun say(w: TimeWindow?) = w?.let(Copy::span) ?: Copy.ANY_TIME
    RuleRow(Copy.ALLOWED_TIMES, say(window), window != null, { picking = true }, was = was(now, window, ::say)) { onSet(if (it) EVENING else null) }
    if (picking) WindowDialog(Copy.ALLOWED_TIMES, window ?: EVENING, { picking = false }, onSet)
}
