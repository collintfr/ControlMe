package app.controlme.ui.screens

import app.controlme.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.controlme.core.*
import app.controlme.engine.Protection
import app.controlme.ui.*
import app.controlme.ui.theme.Palette
import app.controlme.update.Updater
import kotlinx.coroutines.launch

private enum class SPick { Delay, Break, Budget, RuleBudget, Slider, Tap, Words }

@Composable
fun SettingsScreen(protection: Protection.Status, go: (Route) -> Unit) {
    val context = LocalContext.current
    val state = rememberState()
    val r = state.rules
    val o = r.overrides
    val now = rememberNow()
    var pick by remember { mutableStateOf<SPick?>(null) }
    var resetting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val update by Updater.status.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        ScreenTitle(Copy.SETTINGS)

        SectionLabel(Copy.PROTECTION)
        CardBox {
            StatusRow(Copy.ACCESSIBILITY, protection.accessibility, Copy.NEEDED_TO_SEE_WHICH_APP) { Protection.openAccessibility(context) }
            LineDivider()
            StatusRow(Copy.DEVICE_ADMIN, protection.admin, Copy.STOPS_CONTROLME_FROM_BEING_UNINSTALLED) { context.startActivity(Protection.adminIntent(context)) }
            LineDivider()
            StatusRow(Copy.NOTIFICATIONS, protection.notifications, Copy.FOR_BREAK_REMINDERS_AND_LOCKDOWN) { go(Route.Setup) }
            LineDivider()
            StatusRow(Copy.BATTERY, protection.battery, Copy.KEEPS_ANDROID_FROM_STOPPING_CONTROLME) { context.startActivity(Protection.batteryIntent(context)) }
            LineDivider()
            Row2(Copy.GUARD_CONTROLME_IN_SETTINGS, Copy.COVERS_CONTROLME_S_PAGES_IN) {
                Switch(r.guardSettings, { context.edit(Edit.SetGuard(it)) })
            }
        }

        SectionLabel(Copy.RULES)
        CardBox {
            Row2(Copy.WAIT_BEFORE_LOOSER_RULES_START, Copy.minutes(r.loosenDelayMin.toLong()), Palette.Accent, onClick = { pick = SPick.Delay })
            val graceEnds = Core.graceEndsAt(state, now)
            if (graceEnds != null) {
                LineDivider()
                Row2(Copy.GRACE_PERIOD, Copy.graceUntil(graceEnds, context.engine.env.zone)) {
                    Switch(true, { context.edit(Edit.SetGrace(false)) })
                }
            }
            LineDivider()
            Row2(Copy.BREAK_REMINDER_FOR_ALL_APPS, r.breakReminderMin?.let { Copy.every(it) } ?: Copy.OFF, Palette.Accent, onClick = { pick = SPick.Break })
            LineDivider()
            Row2(Copy.SLEEP_LOCKDOWN, if (r.lockdown.enabled) Copy.span(r.lockdown.window.start, r.lockdown.window.end) else Copy.OFF, Palette.Accent,
                onClick = { go(Route.Lockdown) })
            LineDivider()
            val parts = Feed.entries.count { Feeds.rules(r, it).active } + if (r.allFeeds.active) 1 else 0
            Row2(Copy.PARTS, if (parts == 0) Copy.OFF else Copy.ruleCount(parts), Palette.Accent, onClick = { go(Route.Parts) })
            LineDivider()
            val essential = (r.apps.keys + r.groups.values.flatMap { it.apps }).count { r.effective(it).group == Group.Essential }
            Row2(Copy.ESSENTIAL_APPS, Copy.appCount(essential), Palette.Accent, onClick = { go(Route.Lockdown) })
        }

        SectionLabel(Copy.OVERRIDES)
        CardBox {
            for (b in Bank.entries) {
                Row2(Copy.eachWeek(b), Copy.bankHelp(b), onClick = { pick = if (b == Bank.Apps) SPick.Budget else SPick.RuleBudget }) {
                    Text(o.budget(b)?.toString() ?: Copy.NO_LIMIT, color = Palette.Accent, style = MaterialTheme.typography.titleMedium)
                }
                if (b != Bank.entries.last()) LineDivider()
            }
            LineDivider()
            Column(Modifier.padding(16.dp)) {
                Text(Copy.WAYS_TO_EARN_ONE)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (k in ChallengeKind.entries) {
                        FilterChip(k in o.kinds, {
                            val kinds = if (k in o.kinds) o.kinds - k else o.kinds + k
                            context.edit(Edit.SetOverrides(o.copy(kinds = kinds)))
                        }, { Text(Copy.challengeName(k).substringBefore(" ")) })
                    }
                }
            }
            LineDivider()
            Row2(Copy.SLIDER_ROUNDS, "${o.sliderRounds}", Palette.Accent, onClick = { pick = SPick.Slider })
            LineDivider()
            Row2(Copy.TAP_IN_ORDER_ROUNDS, "${o.tapRounds}", Palette.Accent, onClick = { pick = SPick.Tap })
            LineDivider()
            Row2(Copy.REASON_LENGTH, "${o.reasonWords} words", Palette.Accent, onClick = { pick = SPick.Words })
        }
        val waiting = state.pending.filter { it.edit !is Edit.SetApp && it.edit !is Edit.SetAppPlan && it.edit !is Edit.SetTotalPlan }
        if (waiting.isNotEmpty()) { Spacer(Modifier.height(12.dp)); PendingCards(waiting) }

        SectionLabel(Copy.UPDATES)
        CardBox {
            val s = update
            val (title, sub) = when (s) {
                is Updater.Status.Available -> Copy.updateReady(s.d.version.toString()) to Copy.youHave(Updater.current)
                Updater.Status.Checking -> Copy.CHECKING to Copy.youHave(Updater.current)
                Updater.Status.Downloading -> Copy.DOWNLOADING to Copy.youHave(Updater.current)
                Updater.Status.UpToDate -> Copy.UP_TO_DATE to Copy.youHave(Updater.current)
                Updater.Status.CantCheck -> Copy.CANT_CHECK to Copy.youHave(Updater.current)
                is Updater.Status.Failed -> s.message to Copy.youHave(Updater.current)
                Updater.Status.Idle -> Copy.version(Updater.current.toString()) to Copy.CONTROLME_CHECKS_ONCE_A_DAY
            }
            Row2(title, sub) {
                if (s is Updater.Status.Available) {
                    Button({
                        if (!protection.installUpdates) context.startActivity(Protection.installIntent(context))
                        else scope.launch { Updater.install(context, s.d) }
                    }) { Text(Copy.UPDATE) }
                } else {
                    TextButton({ scope.launch { Updater.check() } }, enabled = s != Updater.Status.Checking && s != Updater.Status.Downloading) { Text(Copy.CHECK_NOW) }
                }
            }
        }
        WaitNote(state)

        SectionLabel(Copy.START_OVER)
        CardBox {
            Row2(Copy.RESET_TITLE, Copy.RESET_SUB, onClick = { resetting = true }) { Text("›", color = Palette.Dim) }
        }
        Text(Copy.LICENSE, color = Palette.Dim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
        Spacer(Modifier.height(24.dp))
    }

    if (resetting) {
        val now = Core.changesStartNow(state, rememberNow())
        AlertDialog(
            onDismissRequest = { resetting = false },
            title = { Text(Copy.RESET_CONFIRM_TITLE) },
            text = { Text(if (now) Copy.RESET_NOW_BODY else Copy.resetWaitBody(r.loosenDelayMin)) },
            confirmButton = { TextButton({ context.edit(Edit.ResetAll); resetting = false }) { Text(Copy.RESET, color = Palette.Bad) } },
            dismissButton = { TextButton({ resetting = false }) { Text(Copy.CANCEL) } },
        )
    }

    val close = { pick = null }
    when (pick) {
        SPick.Delay -> ChoiceDialog(Copy.WAIT_BEFORE_LOOSER_RULES_START, Core.DELAY_CHOICES, r.loosenDelayMin, { Copy.minutes(it.toLong()) }, close) {
            context.edit(Edit.SetLoosenDelay(it)); close()
        }
        SPick.Break -> NumberDialog(Copy.BREAK_REMINDER_FOR_ALL_APPS, r.breakReminderMin, 5..120, 5, { Copy.every(it) }, Copy.OFF, close) {
            context.edit(Edit.SetBreakReminder(it)); close()
        }
        SPick.Budget -> NumberDialog(Copy.eachWeek(Bank.Apps), o.weeklyBudget, 0..14, 1, { "$it" }, Copy.NO_LIMIT, close) {
            context.edit(Edit.SetOverrides(o.copy(weeklyBudget = it))); close()
        }
        SPick.RuleBudget -> NumberDialog(Copy.eachWeek(Bank.Rules), o.ruleBudget, 0..14, 1, { "$it" }, Copy.NO_LIMIT, close) {
            context.edit(Edit.SetOverrides(o.copy(ruleBudget = it))); close()
        }
        SPick.Slider -> NumberDialog(Copy.SLIDER_ROUNDS, o.sliderRounds, 1..15, 1, { "$it rounds" }, null, close) {
            context.edit(Edit.SetOverrides(o.copy(sliderRounds = it!!))); close()
        }
        SPick.Tap -> NumberDialog(Copy.TAP_IN_ORDER_ROUNDS, o.tapRounds, 1..8, 1, { "$it rounds" }, null, close) {
            context.edit(Edit.SetOverrides(o.copy(tapRounds = it!!))); close()
        }
        SPick.Words -> NumberDialog(Copy.REASON_LENGTH, o.reasonWords, 50..400, 10, { "$it words" }, null, close) {
            context.edit(Edit.SetOverrides(o.copy(reasonWords = it!!))); close()
        }
        null -> {}
    }
}

@Composable
private fun StatusRow(title: String, on: Boolean, why: String, fix: () -> Unit) {
    Row2(title, why, onClick = if (on) null else fix) {
        Text(if (on) Copy.ON else Copy.TURN_ON, color = if (on) Palette.Ok else Palette.Warn, style = MaterialTheme.typography.labelLarge)
    }
}
