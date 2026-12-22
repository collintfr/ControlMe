package app.controlme.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
    val l = state.rules.lockdown
    val set: (Lockdown) -> Unit = { context.edit(Edit.SetLockdown(it)) }
    var editTimes by remember { mutableStateOf(false) }
    var remind by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        ScreenTitle(Copy.SLEEP_LOCKDOWN, onBack = back)
        CardBox { Row2(Copy.TURN_ON_SLEEP_LOCKDOWN, Copy.ONLY_ESSENTIAL_APPS_OPEN_DURING) { Switch(l.enabled, { set(l.copy(enabled = it)) }) } }

        SectionLabel(Copy.DAYS)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (d in 1..7) {
                val on = d in l.days
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(if (on) Palette.AccentDark else Palette.Surface)
                        .clickable { set(l.copy(days = if (on) l.days - d else l.days + d)) },
                    contentAlignment = Alignment.Center,
                ) { Text(Copy.dayLetters[d - 1], color = if (on) Palette.Text else Palette.Muted) }
            }
        }
        Text(Copy.THE_DAYS_LOCKDOWN_STARTS_ON, color = Palette.Dim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))

        SectionLabel(Copy.TIMES)
        CardBox(onClick = { editTimes = true }) {
            Row(Modifier.padding(16.dp)) {
                Column(Modifier.weight(1f)) { Text(Copy.STARTS, color = Palette.Muted); Text(Copy.hm(l.window.start), style = MaterialTheme.typography.headlineMedium) }
                Column(Modifier.weight(1f)) { Text(Copy.ENDS, color = Palette.Muted); Text(Copy.hm(l.window.end), style = MaterialTheme.typography.headlineMedium) }
            }
        }
        Spacer(Modifier.height(12.dp))
        CardBox {
            Row2(
                Copy.REMIND_ME_BEFORE,
                l.remindBeforeMin?.let { Copy.remindBefore(it) } ?: Copy.NO_REMINDER,
                onClick = if (l.remindBeforeMin != null) ({ remind = true }) else null,
            ) { Switch(l.remindBeforeMin != null, { set(l.copy(remindBeforeMin = if (it) 30 else null)) }) }
        }

        SectionLabel(Copy.APPS_THAT_STILL_OPEN)
        val essential = state.rules.apps.filterValues { it.group == Group.Essential }.keys.sortedBy { context.catalog.label(it) }
        CardBox {
            if (essential.isEmpty()) Text(Copy.NO_ESSENTIAL_APPS_YET_YOUR, color = Palette.Muted, modifier = Modifier.padding(16.dp))
            essential.forEachIndexed { i, p ->
                if (i > 0) LineDivider()
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(p, 28.dp); Text(context.catalog.label(p), Modifier.padding(start = 12.dp))
                }
            }
        }
        TextButton({ adding = true }) { Text(Copy.ADD_AN_APP) }
        Text(Copy.EMERGENCY, color = Palette.Ok, modifier = Modifier.padding(8.dp))
        PendingCards(state.pending.filter { it.edit is Edit.SetLockdown || (it.edit as? Edit.SetApp)?.rules?.group == Group.Essential })
        InfoNote(Copy.lockdownDelayNote(state.rules.loosenDelayHours))
        Spacer(Modifier.height(24.dp))
    }

    if (editTimes) WindowDialog(Copy.LOCKDOWN_TIMES, l.window.start, l.window.end, { editTimes = false }) { s, e ->
        if (s != e) set(l.copy(window = TimeWindow(s, e)))
        editTimes = false
    }
    if (remind) NumberDialog(Copy.REMIND_ME_BEFORE, l.remindBeforeMin, 5..120, 5, { Copy.minutes(it.toLong()) }, Copy.OFF, { remind = false }) {
        set(l.copy(remindBeforeMin = it)); remind = false
    }
    if (adding) {
        val apps = rememberApps()
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(Copy.ADD_AN_ESSENTIAL_APP) },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(apps.filter { state.rules.app(it.pkg).group != Group.Essential }) { a ->
                        Row(Modifier.fillMaxWidth().clickable {
                            context.edit(Edit.SetApp(a.pkg, AppRules(group = Group.Essential))); adding = false
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(a.pkg, 28.dp); Text(a.label, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton({ adding = false }) { Text(Copy.CANCEL) } },
        )
    }
}
