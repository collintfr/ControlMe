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
    if (r.group != Group.Controlled) return

    SectionLabel(Copy.RULES_TURN_ON_ANY_YOU)
    RowsCard {
        NumberRule(Copy.DAILY_TIME_LIMIT, r.dailyLimitMin, 60, 5..480, 5, Copy::aDay, Copy::minutes) { set(r.copy(dailyLimitMin = it)) }
        NumberRule(Copy.WAIT_BEFORE_OPENING, r.breatherSec, 30, 5..120, 5, Copy::secondsEachTime, Copy::seconds) { set(r.copy(breatherSec = it)) }
        AllowedTimesRule(r.allowedTimes.firstOrNull()) { set(r.copy(allowedTimes = listOfNotNull(it))) }
        NumberRule(Copy.OPENS_PER_DAY, r.maxOpensPerDay, 6, 1..30, 1, Copy::upToTimes, Copy::times) { set(r.copy(maxOpensPerDay = it)) }
        RuleRow(Copy.EARN_EVERY_OPEN, Copy.NEEDS_AN_OVERRIDE_EACH_TIME, r.overrideEveryOpen) { set(r.copy(overrideEveryOpen = it)) }
        NumberRule(Copy.BREAK_REMINDER, r.breakReminderMin, 20, 5..120, 5, Copy::every) { set(r.copy(breakReminderMin = it)) }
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
