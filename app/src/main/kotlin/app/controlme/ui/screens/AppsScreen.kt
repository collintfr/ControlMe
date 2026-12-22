package app.controlme.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.Copy
import app.controlme.core.AppGroup
import app.controlme.core.Clusters
import app.controlme.core.Edit
import app.controlme.core.Group
import app.controlme.engine.AppInfo
import app.controlme.ui.AppIcon
import app.controlme.ui.Route
import app.controlme.ui.SectionLabel
import app.controlme.ui.edit
import app.controlme.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val groupNames = linkedMapOf(
    Group.Controlled to Copy.CONTROLLED,
    Group.Banned to Copy.BANNED,
    Group.NotCounted to Copy.NOT_COUNTED,
    Group.Essential to Copy.ESSENTIAL,
    Group.Normal to Copy.NO_RULES,
)

@Composable
fun rememberApps(): List<AppInfo> {
    val context = LocalContext.current
    val apps by produceState(emptyList<AppInfo>()) { value = withContext(Dispatchers.IO) { context.catalog.launchable() } }
    return apps
}

@Composable
fun AppsScreen(go: (Route) -> Unit) {
    val context = LocalContext.current
    val state = rememberState()
    val apps = rememberApps()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<Group?>(null) }
    // Banned apps may not be installed, but they still belong on the list.
    val all = remember(apps, state.rules.apps) {
        val known = apps.associateBy { it.pkg }
        apps + state.rules.apps.keys.filter { it !in known }.map { AppInfo(it, it) }
    }
    val shown = all.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
        .filter { filter == null || state.rules.effective(it.pkg).group == filter }
        .groupBy { state.rules.effective(it.pkg).group }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            ScreenTitle(Copy.APPS)
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(Copy.SEARCH_APPS) },
                singleLine = true, shape = RoundedCornerShape(24.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter == null, { filter = null }, { Text(Copy.ALL) })
                for ((g, name) in groupNames) {
                    val n = all.count { state.rules.effective(it.pkg).group == g }
                    FilterChip(filter == g, { filter = if (filter == g) null else g }, { Text("$name $n") })
                }
            }
        }
        if (filter == null && query.isBlank()) {
            item(key = "groups") {
                SectionLabel(Copy.GROUPS)
                for ((kind, list) in state.rules.groupsByRule()) {
                Text(groupLabel(kind), color = Palette.Muted, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                for ((id, grp) in list) {
                    ListItem(
                        modifier = Modifier.clickable { go(Route.Group(id)) },
                        colors = ListItemDefaults.colors(containerColor = Palette.Bg),
                        headlineContent = { Text(grp.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = {
                            Text(Copy.groupSummary(grp.rules, grp.mode, grp.apps.size), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                        },
                        trailingContent = { Text("›", color = Palette.Dim) },
                    )
                }
                }
                TextButton({
                    val id = Clusters.newId(state.rules.groups.keys)
                    context.edit(Edit.SetGroup(id, AppGroup(Copy.NEW_GROUP)))
                    go(Route.Group(id))
                }) { Text(Copy.ADD_A_GROUP) }
            }
        }
        for ((g, name) in groupNames) {
            val list = shown[g].orEmpty()
            if (list.isEmpty()) continue
            item(key = "h$g") { SectionLabel(name) }
            items(list, key = { "${g}_${it.pkg}" }) { a ->
                val r = state.rules.effective(a.pkg)
                val inGroup = state.rules.groupOf(a.pkg)?.second?.name
                ListItem(
                    modifier = Modifier.clickable { go(Route.AppRules(a.pkg)) },
                    colors = ListItemDefaults.colors(containerColor = Palette.Bg),
                    leadingContent = { AppIcon(a.pkg) },
                    headlineContent = { Text(a.label, fontWeight = FontWeight.SemiBold) },
                    supportingContent = {
                        Text(
                            (inGroup?.let { "${Copy.inGroup(it)} · " } ?: "") + Copy.rulesSummary(r, a.pkg in state.rules.appPlans),
                            color = if (g == Group.Banned) Palette.Bad else Palette.Muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    trailingContent = { Text("›", color = Palette.Dim) },
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
