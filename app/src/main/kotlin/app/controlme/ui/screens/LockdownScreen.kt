package app.controlme.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

@Composable
fun LockdownScreen(back: () -> Unit) {
    val context = LocalContext.current
    val inForce = rememberState().rules
    val state = rememberPlanned()
    val rules = state.rules
    val now = inForce.lockdown
    val lockdown = rules.lockdown
    val set: (Lockdown) -> Unit = { context.edit(Edit.SetLockdown(it)) }
    var editTimes by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }

    Starts(state, { it is Edit.SetLockdown }) { ScrollingScreen {
        ScreenTitle(Copy.SLEEP_LOCKDOWN, onBack = back)
        CardBox { LockdownSwitch(lockdown, was(now.enabled, lockdown.enabled, Copy::onOff), set) }

        SectionLabel(Copy.DAYS)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (d in 1..7) DayButton(d, d in lockdown.days) { set(lockdown.copy(days = lockdown.days.toggle(d))) }
        }
        UntilHint(was(now.days, lockdown.days, Copy::dayList), Modifier.padding(start = 8.dp, top = 8.dp))
        Hint(Copy.THE_DAYS_LOCKDOWN_STARTS_ON, Modifier.padding(8.dp), Palette.Dim)

        SectionLabel(Copy.TIMES)
        CardBox(onClick = { editTimes = true }) {
            Row(Modifier.padding(16.dp)) {
                TimeOfDay(Copy.STARTS, lockdown.window.start, Modifier.weight(1f))
                TimeOfDay(Copy.ENDS, lockdown.window.end, Modifier.weight(1f))
            }
            UntilHint(was(now.window, lockdown.window, Copy::span), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
        }
        Gap()
        CardBox {
            NumberRule(
                Copy.REMIND_ME_BEFORE, lockdown.remindBeforeMin, 30, 5..120, 5, Copy::remindBefore, Copy::minutes, off = Copy.NO_REMINDER, subColor = Palette.Muted,
                now = now.remindBeforeMin,
            ) { set(lockdown.copy(remindBeforeMin = it)) }
        }

        SectionLabel(Copy.APPS_THAT_STILL_OPEN)
        val essential = (rules.appsTreatedAs(Group.Essential) - context.systemApps).filterNot(Sites::isSite).sortedBy(context.catalog::label)
        RowsCard {
            if (essential.isEmpty()) Text(Copy.NO_ESSENTIAL_APPS_YET_YOUR, color = Palette.Muted, modifier = Modifier.padding(16.dp))
            for (pkg in essential) Column {
                AppName(pkg, Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                if (inForce.effective(pkg).group != Group.Essential) Starts(state, { it is Edit.SetApp && it.pkg == pkg || it is Edit.SetGroup && pkg in it.group?.apps.orEmpty() }) {
                    UntilHint(Copy.OPENS_IN_LOCKDOWN_NOT_YET, Modifier.padding(start = 56.dp, bottom = 10.dp))
                }
            }
        }
        TextButton({ adding = true }) { Text(Copy.ADD_AN_APP) }
        Text(Copy.CALLS_ALWAYS_WORK, color = Palette.Ok, modifier = Modifier.padding(8.dp))
        WaitingChanges(state) { it is Edit.SetLockdown || (it as? Edit.SetApp)?.rules?.group == Group.Essential }
        InfoNote(Copy.lockdownDelayNote(inForce.loosenDelayMin))
    } }

    if (editTimes) WindowDialog(Copy.LOCKDOWN_TIMES, lockdown.window, { editTimes = false }) { set(lockdown.copy(window = it)) }
    if (adding) {
        val choices = rememberApps().map { it.pkg }.filter { rules.effective(it).group != Group.Essential }
        AppDialog(Copy.ADD_AN_ESSENTIAL_APP, { adding = false }) {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(choices) { pkg ->
                    val add = { adding = false; context.edit(Edit.SetApp(pkg, AppRules(group = Group.Essential))) }
                    AppName(pkg, Modifier.fillMaxWidth().clickable(onClick = add).padding(vertical = 8.dp))
                }
            }
        }
    }
}

@Composable
fun LockdownSwitch(lockdown: Lockdown, was: String? = null, onSet: (Lockdown) -> Unit) =
    SwitchRow(Copy.TURN_ON_SLEEP_LOCKDOWN, Copy.ONLY_ESSENTIAL_APPS_OPEN_DURING, lockdown.enabled, was = was) { onSet(lockdown.copy(enabled = it)) }

@Composable
private fun DayButton(day: Int, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(if (on) Palette.AccentDark else Palette.Surface).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(Copy.dayLetters[day - 1], color = if (on) Palette.Text else Palette.Muted) }
}

@Composable
private fun TimeOfDay(label: String, minute: Int, modifier: Modifier) = Column(modifier) {
    Text(label, color = Palette.Muted)
    Text(Copy.hm(minute), style = MaterialTheme.typography.headlineMedium)
}

@Composable
private fun AppName(pkg: String, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AppIcon(pkg, 28.dp)
        Text(LocalContext.current.catalog.label(pkg), Modifier.padding(start = 12.dp))
    }
}
