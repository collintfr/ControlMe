package app.controlme.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.engine.AppInfo
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

/** Edits one group: its rules, how its limit works, and its apps. [avg] is average daily use per app, if known. */
@Composable
fun GroupScreen(id: String, back: () -> Unit, avg: Map<String, Long> = emptyMap()) {
    val context = LocalContext.current
    val state = rememberState()
    val apps = rememberApps()
    val g = state.rules.groups[id]
    var seen by remember { mutableStateOf(false) }
    if (g == null) {
        // A new group shows up a moment after you add it. Go back only if it was here and got deleted.
        if (seen) LaunchedEffect(id) { back() }
        return
    }
    seen = true
    val set: (AppGroup) -> Unit = { context.edit(Edit.SetGroup(id, it)) }
    var renaming by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val groupAvg = Clusters.groupAvgMs(g, avg)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                ScreenTitle(g.name, Copy.appCount(g.apps.size) + if (groupAvg > 0) " · ${Copy.perDay(groupAvg)}" else "", onBack = back)
            }
            TextButton({ renaming = true }) { Text(Copy.RENAME) }
        }
        RulesEditor(g.rules, forGroup = true) { set(g.copy(rules = it)) }

        if (g.rules.group == Group.Controlled) {
            SectionLabel(Copy.HOW_THE_LIMIT_WORKS)
            CardBox {
                ModeRow(Copy.SHARED, Copy.SHARED_HELP, g.mode == GroupMode.Shared) { set(g.copy(mode = GroupMode.Shared)) }
                LineDivider()
                ModeRow(Copy.EACH_APP, Copy.EACH_APP_HELP, g.mode == GroupMode.EachApp) { set(g.copy(mode = GroupMode.EachApp)) }
            }
        }

        SectionLabel(Copy.APPS_IN_GROUP)
        CardBox {
            val members = apps.filter { it.pkg in g.apps } + g.apps.filter { p -> apps.none { it.pkg == p } }.map { AppInfo(it, it) }
            if (members.isEmpty()) Text(Copy.NO_APPS_IN_GROUP, color = Palette.Muted, modifier = Modifier.padding(16.dp))
            members.forEachIndexed { i, a ->
                if (i > 0) LineDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(a.pkg)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(a.label, fontWeight = FontWeight.SemiBold)
                        val sub = listOfNotNull(
                            avg[a.pkg]?.takeIf { it > 0 }?.let { Copy.perDay(it) },
                            Copy.HAS_OWN_RULES.takeIf { state.rules.app(a.pkg).group != Group.Normal },
                        )
                        if (sub.isNotEmpty()) Text(sub.joinToString(" · "), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton({ set(g.copy(apps = g.apps - a.pkg)) }) { Text(Copy.REMOVE, color = Palette.Muted) }
                }
            }
            LineDivider()
            TextButton({ adding = true }, Modifier.padding(horizontal = 8.dp)) { Text(Copy.ADD_APPS) }
        }

        val mine = state.pending.filter { it.edit.key == "group:$id" }
        if (mine.isNotEmpty()) { Spacer(Modifier.height(12.dp)); PendingCards(mine) }
        Spacer(Modifier.height(12.dp))
        WaitNote(state)
        TextButton({ deleting = true }, Modifier.padding(top = 8.dp)) { Text(Copy.DELETE_GROUP, color = Palette.Muted) }
        Spacer(Modifier.height(24.dp))
    }

    if (renaming) RenameDialog(g.name, { renaming = false }) { set(g.copy(name = it)); renaming = false }
    if (adding) AddAppsDialog(apps, state.rules, id, { adding = false }) {
        set(g.copy(apps = g.apps + it)); adding = false
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(Copy.DELETE_GROUP_TITLE) },
        text = { Text(Copy.DELETE_GROUP_BODY) },
        confirmButton = { TextButton({ context.edit(Edit.SetGroup(id, null)); deleting = false; back() }) { Text(Copy.DELETE) } },
        dismissButton = { TextButton({ deleting = false }) { Text(Copy.CANCEL) } },
    )
}

@Composable
private fun ModeRow(title: String, help: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        Column(Modifier.padding(start = 4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(help, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun RenameDialog(name: String, onDismiss: () -> Unit, title: String = Copy.RENAME, onSet: (String) -> Unit) {
    var text by remember { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, label = { Text(Copy.GROUP_NAME) }, singleLine = true) },
        confirmButton = { TextButton({ onSet(text.trim()) }, enabled = text.isNotBlank()) { Text(Copy.SAVE) } },
        dismissButton = { TextButton(onDismiss) { Text(Copy.CANCEL) } },
    )
}

/**
 * Picks apps to add to group [groupId]. It lists apps in no group. Tick the box to also list apps in other groups;
 * picking one moves it, and the dialog says so.
 */
@Composable
fun AddAppsDialog(apps: List<AppInfo>, rules: Rules, groupId: String, onDismiss: () -> Unit, onAdd: (Set<String>) -> Unit) {
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var query by remember { mutableStateOf("") }
    var others by remember { mutableStateOf(false) }
    val byPkg = apps.associateBy { it.pkg }
    val shown = rules.addChoices(apps.map { it.pkg }, groupId, others).mapNotNull { byPkg[it] }
        .filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
    val moving = chosen.count { rules.groupOf(it)?.first.let { g -> g != null && g != groupId } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Copy.ADD_APPS.removePrefix("+ ")) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(Copy.SEARCH) }, singleLine = true)
                Row(Modifier.fillMaxWidth().clickable { others = !others }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(others, { others = it })
                    Text(Copy.SHOW_APPS_IN_OTHER_GROUPS, style = MaterialTheme.typography.bodyMedium)
                }
                if (shown.isEmpty()) {
                    Text(if (query.isBlank()) Copy.NO_APPS_TO_ADD else Copy.NO_MATCHES, color = Palette.Muted,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp))
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it.pkg }) { a ->
                        val on = a.pkg in chosen
                        val from = rules.groupOf(a.pkg)?.second?.name
                        Row(Modifier.fillMaxWidth().clickable { chosen = if (on) chosen - a.pkg else chosen + a.pkg }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(on, { chosen = if (on) chosen - a.pkg else chosen + a.pkg })
                            AppIcon(a.pkg, 28.dp)
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(a.label)
                                if (from != null) Text(Copy.movesFrom(from), color = Palette.Warn, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if (moving > 0) Text(Copy.willMove(moving), color = Palette.Warn, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton({ onAdd(chosen) }, enabled = chosen.isNotEmpty()) { Text(Copy.ADD) } },
        dismissButton = { TextButton(onDismiss) { Text(Copy.CANCEL) } },
    )
}
