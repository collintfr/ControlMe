package app.controlme.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
    val inForce = rememberState().rules
    val state = rememberPlanned()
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
    val shown = g.without(context.systemApps)
    val groupAvg = Clusters.groupAvgMs(shown, avg)

    ScrollingScreen {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                ScreenTitle(g.name, Copy.appCount(shown.apps.size) + if (groupAvg > 0) " · ${Copy.perDay(groupAvg)}" else "", onBack = back)
            }
            TextButton({ renaming = true }) { Text(Copy.RENAME) }
        }
        val now = inForce.groups[id] ?: g
        val mine = { e: Edit -> e.key == "group:$id" }
        Starts(state, mine) { RulesEditor(g.rules, forGroup = true, now = now.rules) { set(g.copy(rules = it)) } }

        if (g.rules.group == Group.Controlled) {
            SectionLabel(Copy.HOW_THE_LIMIT_WORKS)
            Starts(state, mine) { RowsCard {
                val was = was(now.mode, g.mode) { if (it == GroupMode.Shared) Copy.SHARED else Copy.EACH_APP }
                RadioRow(Copy.SHARED, Copy.SHARED_HELP, g.mode == GroupMode.Shared, was.takeIf { g.mode == GroupMode.Shared }) { set(g.copy(mode = GroupMode.Shared)) }
                RadioRow(Copy.EACH_APP, Copy.EACH_APP_HELP, g.mode == GroupMode.EachApp, was.takeIf { g.mode == GroupMode.EachApp }) { set(g.copy(mode = GroupMode.EachApp)) }
            } }
        }

        SectionLabel(Copy.APPS_IN_GROUP)
        RowsCard {
            // Apps in the group may not be installed, but they still belong on the list.
            val members = apps.filter { it.pkg in shown.apps } + (shown.apps - apps.map { it.pkg }.toSet()).map { AppInfo(it, context.catalog.label(it)) }
            if (members.isEmpty()) Text(Copy.NO_APPS_IN_GROUP, color = Palette.Muted, modifier = Modifier.padding(16.dp))
            for (app in members) {
                MemberRow(app, avg[app.pkg], ownRules = state.rules.app(app.pkg).group != Group.Normal) { set(g.copy(apps = g.apps - app.pkg)) }
            }
            TextButton({ adding = true }, Modifier.padding(horizontal = 8.dp)) { Text(Copy.ADD_APPS) }
        }

        val leaving = (now.apps - g.apps - context.systemApps).map(context.catalog::label).sorted()
        if (leaving.isNotEmpty()) Starts(state, mine) { UntilHint(Copy.stillInGroup(leaving), Modifier.padding(8.dp)) }

        WaitingChanges(state, mine)
        Gap()
        WaitNote()
        TextButton({ deleting = true }, Modifier.padding(top = 8.dp)) { Text(Copy.DELETE_GROUP, color = Palette.Muted) }
    }

    if (renaming) RenameDialog(g.name, { renaming = false }) { set(g.copy(name = it)) }
    if (adding) AddAppsDialog(apps, state.rules, id, { adding = false }) { set(g.copy(apps = g.apps + it)) }
    if (deleting) AppDialog(Copy.DELETE_GROUP_TITLE, { deleting = false }, Copy.DELETE, { context.edit(Edit.SetGroup(id, null)); back() }) {
        Text(Copy.DELETE_GROUP_BODY)
    }
}

@Composable
private fun MemberRow(app: AppInfo, avgMs: Long?, ownRules: Boolean, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(app.pkg)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(app.label, fontWeight = FontWeight.SemiBold)
            val sub = listOfNotNull(avgMs?.takeIf { it > 0 }?.let(Copy::perDay), Copy.HAS_OWN_RULES.takeIf { ownRules })
            if (sub.isNotEmpty()) Hint(sub.joinToString(" · "))
        }
        TextButton(onRemove) { Text(Copy.REMOVE, color = Palette.Muted) }
    }
}

/** Asks for a group's name. */
@Composable
fun RenameDialog(name: String, onDismiss: () -> Unit, title: String = Copy.RENAME, onSet: (String) -> Unit) {
    var text by remember { mutableStateOf(name) }
    AppDialog(title, onDismiss, Copy.SAVE, { onSet(text.trim()) }, enabled = text.isNotBlank()) {
        OutlinedTextField(text, { text = it }, label = { Text(Copy.GROUP_NAME) }, singleLine = true)
    }
}

/**
 * Picks apps to add to group [groupId]. It lists apps in no group. Tick the box to also list apps in other groups;
 * picking one moves it, and the dialog says so.
 */
@Composable
private fun AddAppsDialog(apps: List<AppInfo>, rules: Rules, groupId: String, onDismiss: () -> Unit, onAdd: (Set<String>) -> Unit) {
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var query by remember { mutableStateOf("") }
    var others by remember { mutableStateOf(false) }
    val choices = rules.addChoices(apps.map { it.pkg }, groupId, others).toSet()
    val shown = apps.filter { it.pkg in choices }.matching(query)
    val moving = chosen.count { rules.groupOf(it) != null }
    AppDialog(Copy.ADD_APPS.removePrefix("+ "), onDismiss, Copy.ADD, { onAdd(chosen) }, enabled = chosen.isNotEmpty()) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(Copy.SEARCH) }, singleLine = true)
        CheckRow(Copy.SHOW_APPS_IN_OTHER_GROUPS, others, Modifier.padding(vertical = 4.dp)) { others = it }
        if (shown.isEmpty()) Hint(if (query.isBlank()) Copy.NO_APPS_TO_ADD else Copy.NO_MATCHES, Modifier.padding(vertical = 12.dp))
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            items(shown, key = { it.pkg }) { a ->
                val toggle = { chosen = chosen.toggle(a.pkg) }
                Row(Modifier.fillMaxWidth().clickable(onClick = toggle).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(a.pkg in chosen, { toggle() })
                    AppIcon(a.pkg, 28.dp)
                    Column(Modifier.padding(start = 8.dp)) {
                        Text(a.label)
                        rules.groupOf(a.pkg)?.let { (_, from) -> Hint(Copy.movesFrom(from.name), color = Palette.Warn) }
                    }
                }
            }
        }
        if (moving > 0) Hint(Copy.willMove(moving), Modifier.padding(top = 8.dp), Palette.Warn)
    }
}

/** The apps whose name contains [query]. */
fun List<AppInfo>.matching(query: String) = filter { it.label.contains(query.trim(), ignoreCase = true) }
