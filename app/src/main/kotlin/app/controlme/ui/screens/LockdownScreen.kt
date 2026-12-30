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
    val state = rememberState()
    val rules = state.rules
    val lockdown = rules.lockdown
    val set: (Lockdown) -> Unit = { context.edit(Edit.SetLockdown(it)) }
    var editTimes by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }

    ScrollingScreen {
        ScreenTitle(Copy.SLEEP_LOCKDOWN, onBack = back)
        CardBox { LockdownSwitch(lockdown, set) }

        SectionLabel(Copy.DAYS)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (d in 1..7) DayButton(d, d in lockdown.days) { set(lockdown.copy(days = lockdown.days.toggle(d))) }
        }
        Hint(Copy.THE_DAYS_LOCKDOWN_STARTS_ON, Modifier.padding(8.dp), Palette.Dim)

        SectionLabel(Copy.TIMES)
        CardBox(onClick = { editTimes = true }) {
            Row(Modifier.padding(16.dp)) {
                TimeOfDay(Copy.STARTS, lockdown.window.start, Modifier.weight(1f))
                TimeOfDay(Copy.ENDS, lockdown.window.end, Modifier.weight(1f))
            }
        }
        Gap()
        CardBox { ReminderRow(lockdown.remindBeforeMin) { set(lockdown.copy(remindBeforeMin = it)) } }

        SectionLabel(Copy.APPS_THAT_STILL_OPEN)
        val essential = rules.apps.filterValues { it.group == Group.Essential }.keys.sortedBy(context.catalog::label)
        CardBox {
            if (essential.isEmpty()) Text(Copy.NO_ESSENTIAL_APPS_YET_YOUR, color = Palette.Muted, modifier = Modifier.padding(16.dp))
            Divided(essential) { AppName(it, Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
        }
        TextButton({ adding = true }) { Text(Copy.ADD_AN_APP) }
        Text(Copy.EMERGENCY, color = Palette.Ok, modifier = Modifier.padding(8.dp))
        WaitingChanges(state) { it is Edit.SetLockdown || (it as? Edit.SetApp)?.rules?.group == Group.Essential }
        InfoNote(Copy.lockdownDelayNote(rules.loosenDelayMin))
    }

    if (editTimes) WindowDialog(Copy.LOCKDOWN_TIMES, lockdown.window, { editTimes = false }) { set(lockdown.copy(window = it)) }
    if (adding) {
        val choices = rememberApps().map { it.pkg }.filter { rules.app(it).group != Group.Essential }
        AddEssentialDialog(choices, { adding = false }) { context.edit(Edit.SetApp(it, AppRules(group = Group.Essential))) }
    }
}

@Composable
fun LockdownSwitch(lockdown: Lockdown, onSet: (Lockdown) -> Unit) =
    SwitchRow(Copy.TURN_ON_SLEEP_LOCKDOWN, Copy.ONLY_ESSENTIAL_APPS_OPEN_DURING, lockdown.enabled) { onSet(lockdown.copy(enabled = it)) }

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
private fun ReminderRow(minutes: Int?, onSet: (Int?) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val on = minutes != null
    SwitchRow(Copy.REMIND_ME_BEFORE, minutes?.let(Copy::remindBefore) ?: Copy.NO_REMINDER, on, onClick = if (on) ({ picking = true }) else null) {
        onSet(if (it) 30 else null)
    }
    if (picking) NumberDialog(Copy.REMIND_ME_BEFORE, minutes, 5..120, 5, Copy::minutes, NoneChoice(Copy.OFF) { onSet(null) }, { picking = false }, onSet)
}

@Composable
private fun AppName(pkg: String, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AppIcon(pkg, 28.dp)
        Text(LocalContext.current.catalog.label(pkg), Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun AddEssentialDialog(choices: List<String>, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Copy.ADD_AN_ESSENTIAL_APP) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(choices) { pkg ->
                    AppName(pkg, Modifier.fillMaxWidth().clickable { onDismiss(); onAdd(pkg) }.padding(vertical = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(Copy.CANCEL) } },
    )
}
