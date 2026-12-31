package app.controlme.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.controlme.core.*
import app.controlme.core.State
import app.controlme.engine
import app.controlme.engine.Protection
import app.controlme.ui.*
import app.controlme.ui.theme.Palette
import app.controlme.update.Updater
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(protection: Protection.Status, go: (Route) -> Unit) {
    val context = LocalContext.current
    val state = rememberState()
    ScrollingScreen {
        ScreenTitle(Copy.SETTINGS)
        SectionLabel(Copy.PROTECTION)
        ProtectionCard(protection, state.rules.guardSettings, go)
        SectionLabel(Copy.RULES)
        RulesCard(state, go)
        SectionLabel(Copy.OVERRIDES)
        OverridesCard(state.rules.overrides, state.rules.emergencyHours) { context.edit(Edit.SetOverrides(it)) }
        WaitingChanges(state) { it !is Edit.SetApp && it !is Edit.SetAppPlan && it !is Edit.SetTotalPlan }
        SectionLabel(Copy.UPDATES)
        UpdateCard(protection.installUpdates)
        WaitNote(state)
        SectionLabel(Copy.START_OVER)
        ResetCard(state)
        Hint(Copy.LICENSE, Modifier.padding(8.dp), Palette.Dim)
    }
}

@Composable
private fun ProtectionCard(p: Protection.Status, guard: Boolean, go: (Route) -> Unit) {
    val context = LocalContext.current
    val open: (Intent) -> Unit = { context.startActivity(it) }
    RowsCard {
        StatusRow(Copy.ACCESSIBILITY, p.accessibility, Copy.NEEDED_TO_SEE_WHICH_APP) { Protection.openAccessibility(context) }
        StatusRow(Copy.DEVICE_ADMIN, p.admin, Copy.STOPS_CONTROLME_FROM_BEING_UNINSTALLED) { open(Protection.adminIntent(context)) }
        StatusRow(Copy.NOTIFICATIONS, p.notifications, Copy.FOR_BREAK_REMINDERS_AND_LOCKDOWN) { go(Route.Setup) }
        StatusRow(Copy.BATTERY, p.battery, Copy.KEEPS_ANDROID_FROM_STOPPING_CONTROLME) { open(Protection.batteryIntent(context)) }
        SwitchRow(Copy.GUARD_CONTROLME_IN_SETTINGS, Copy.COVERS_CONTROLME_S_PAGES_IN, guard) { context.edit(Edit.SetGuard(it)) }
    }
}

@Composable
private fun StatusRow(title: String, on: Boolean, why: String, fix: () -> Unit) {
    SettingRow(title, why, onClick = if (on) null else fix) {
        Text(if (on) Copy.ON else Copy.TURN_ON, color = if (on) Palette.Ok else Palette.Warn, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun RulesCard(state: State, go: (Route) -> Unit) {
    val context = LocalContext.current
    val r = state.rules
    @Composable fun Link(title: String, sub: String, to: Route) = SettingRow(title, sub, Palette.Accent, { go(to) })
    RowsCard {
        DelayRow(r.loosenDelayMin) { context.edit(Edit.SetLoosenDelay(it)) }
        Core.graceEndsAt(state, rememberNow())?.let { ends ->
            SwitchRow(Copy.GRACE_PERIOD, Copy.graceUntil(ends, context.engine.env.zone), true) { context.edit(Edit.SetGrace(false)) }
        }
        val setBreak: (Int?) -> Unit = { context.edit(Edit.SetBreakReminder(it)) }
        NumberRow(Copy.BREAK_REMINDER_FOR_ALL_APPS, r.breakReminderMin, 5..120, 5, Copy::every, NoneChoice(Copy.OFF) { setBreak(null) }, onSet = setBreak)
        Link(Copy.SLEEP_LOCKDOWN, if (r.lockdown.enabled) Copy.span(r.lockdown.window) else Copy.OFF, Route.Lockdown)
        val parts = (Feed.entries + null).count { Feeds.rules(r, it).active }
        Link(Copy.PARTS, if (parts == 0) Copy.OFF else Copy.ruleCount(parts), Route.Parts)
        Link(Copy.ESSENTIAL_APPS, Copy.appCount((r.appsTreatedAs(Group.Essential) - context.systemApps).filterNot(Sites::isSite).size), Route.Lockdown)
        Link(Copy.SYSTEM_APPS, Copy.SYSTEM_APPS_SUB, Route.SystemApps)
    }
}

@Composable
private fun DelayRow(delayMin: Int, onSet: (Int) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val title = Copy.WAIT_BEFORE_LOOSER_RULES_START
    SettingRow(title, Copy.minutes(delayMin), Palette.Accent, { picking = true })
    if (picking) ChoiceDialog(title, Core.DELAY_CHOICES, delayMin, Copy::minutes, { picking = false }, onSet)
}

@Composable
private fun OverridesCard(o: OverrideSettings, emergencyHours: Int, onSet: (OverrideSettings) -> Unit) {
    val context = LocalContext.current
    RowsCard {
        for (b in Bank.entries) BudgetRow(b, o.budget(b)) { onSet(o.withBudget(b, it)) }
        Column(Modifier.padding(16.dp)) {
            Text(Copy.WAYS_TO_EARN_ONE)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in ChallengeKind.entries) {
                    Chip(Copy.challengeName(k).substringBefore(" "), k in o.kinds) { onSet(o.copy(kinds = o.kinds.toggle(k))) }
                }
            }
        }
        NumberRow(Copy.SLIDER_ROUNDS, o.sliderRounds, 1..15, 1, Copy::rounds, sub = "${o.sliderRounds}") { onSet(o.copy(sliderRounds = it)) }
        NumberRow(Copy.TAP_IN_ORDER_ROUNDS, o.tapRounds, 1..8, 1, Copy::rounds, sub = "${o.tapRounds}") { onSet(o.copy(tapRounds = it)) }
        NumberRow(Copy.REASON_LENGTH, o.reasonWords, 50..400, 10, Copy::words) { onSet(o.copy(reasonWords = it)) }
        NumberRow(Copy.EMERGENCY_LENGTH, emergencyHours, Emergency.HOURS, 1, Copy::hours) { context.edit(Edit.SetEmergencyHours(it)) }
    }
}

@Composable
private fun BudgetRow(bank: Bank, budget: Int?, onSet: (Int?) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    SettingRow(Copy.eachWeek(bank), Copy.bankHelp(bank), onClick = { picking = true }) {
        Text(budget?.toString() ?: Copy.NO_LIMIT, color = Palette.Accent, style = MaterialTheme.typography.titleMedium)
    }
    if (picking) NumberDialog(Copy.eachWeek(bank), budget, 0..14, 1, Int::toString, NoneChoice(Copy.NO_LIMIT) { onSet(null) }, { picking = false }, onSet)
}

@Composable
private fun UpdateCard(canInstall: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by Updater.status.collectAsState()
    val title = when (val s = status) {
        is Updater.Status.Available -> Copy.updateReady(s.d.version)
        Updater.Status.Checking -> Copy.CHECKING
        Updater.Status.Downloading -> Copy.DOWNLOADING
        Updater.Status.UpToDate -> Copy.UP_TO_DATE
        Updater.Status.CantCheck -> Copy.CANT_CHECK
        is Updater.Status.Failed -> s.message
        Updater.Status.Idle -> Copy.version(Updater.current)
    }
    CardBox {
        SettingRow(title, if (status == Updater.Status.Idle) Copy.CONTROLME_CHECKS_ONCE_A_DAY else Copy.youHave(Updater.current)) {
            when (val s = status) {
                is Updater.Status.Available -> Button({
                    if (canInstall) scope.launch { Updater.install(context, s.d) } else context.startActivity(Protection.installIntent(context))
                }) { Text(Copy.UPDATE) }
                else -> {
                    val busy = s == Updater.Status.Checking || s == Updater.Status.Downloading
                    TextButton({ scope.launch { Updater.check() } }, enabled = !busy) { Text(Copy.CHECK_NOW) }
                }
            }
        }
    }
}

@Composable
private fun ResetCard(state: State) {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    LinkCard(Copy.RESET_TITLE, Copy.RESET_SUB) { asking = true }
    if (asking) {
        val startsNow = Core.changesStartNow(state, rememberNow())
        val body = if (startsNow) Copy.RESET_NOW_BODY else Copy.resetWaitBody(state.rules.loosenDelayMin)
        AppDialog(Copy.RESET_CONFIRM_TITLE, { asking = false }, Copy.RESET, { context.edit(Edit.ResetAll) }, actionColor = Palette.Bad) { Text(body) }
    }
}
