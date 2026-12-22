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
import androidx.compose.runtime.saveable.rememberSaveable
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
import app.controlme.core.Feed
import app.controlme.core.Feeds
import app.controlme.core.GROUP_ORDER
import app.controlme.core.Group
import app.controlme.engine.AppInfo
import app.controlme.ui.AppIcon
import app.controlme.ui.Route
import app.controlme.ui.edit
import app.controlme.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun rememberApps(): List<AppInfo> {
    val context = LocalContext.current
    val apps by produceState(emptyList<AppInfo>()) { value = withContext(Dispatchers.IO) { context.catalog.launchable() } }
    return apps
}

/** Your groups and your apps, in 2 separate views. [avg] is average daily use per app, if known. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(go: (Route) -> Unit, avg: Map<String, Long> = emptyMap(), startView: Int = 0) {
    var view by rememberSaveable { mutableIntStateOf(startView) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        ScreenTitle(Copy.APPS)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf(Copy.GROUPS, Copy.APPS).forEachIndexed { i, t ->
                SegmentedButton(view == i, { view = i }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(t) }
            }
        }
        if (view == 0) GroupsView(go, avg) else SingleAppsView(go)
    }
}

@Composable
private fun GroupsView(go: (Route) -> Unit, avg: Map<String, Long>) {
    val context = LocalContext.current
    val state = rememberState()
    LazyColumn(Modifier.fillMaxSize()) {
        for ((kind, list) in state.rules.groupsByRule()) {
            item(key = "h$kind") { KindHeader(kind, list.size) }
            items(list, key = { it.first }) { (id, g) -> GroupCard(g, avg, { go(Route.Group(id)) }) }
        }
        item(key = "add") {
            OutlinedButton({
                val id = Clusters.newId(state.rules.groups.keys)
                context.edit(Edit.SetGroup(id, AppGroup(Copy.NEW_GROUP)))
                go(Route.Group(id))
            }, Modifier.padding(vertical = 20.dp)) { Text(Copy.ADD_A_GROUP) }
        }
    }
}

@Composable
private fun SingleAppsView(go: (Route) -> Unit) {
    val state = rememberState()
    val apps = rememberApps()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<Group?>(null) }
    // Banned apps may not be installed, but they still belong on the list.
    val all = remember(apps, state.rules.apps) {
        val known = apps.associateBy { it.pkg }
        apps + state.rules.apps.keys.filter { it !in known }.map { AppInfo(it, it) }
    }
    val shown = all.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
        .filter { filter == null || state.rules.effective(it.pkg).group == filter }
        .groupBy { state.rules.effective(it.pkg).group }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(top = 12.dp), placeholder = { Text(Copy.SEARCH_APPS) },
                singleLine = true, shape = RoundedCornerShape(24.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter == null, { filter = null }, { Text(Copy.ALL) })
                for (g in GROUP_ORDER) {
                    val n = all.count { state.rules.effective(it.pkg).group == g }
                    FilterChip(filter == g, { filter = if (filter == g) null else g }, { Text("${groupLabel(g)} $n") })
                }
            }
        }
        for (g in GROUP_ORDER) {
            val list = shown[g].orEmpty()
            if (list.isEmpty()) continue
            item(key = "h$g") { KindHeader(g, list.size) }
            items(list, key = { "${g}_${it.pkg}" }) { a ->
                val r = state.rules.effective(a.pkg)
                val inGroup = state.rules.groupOf(a.pkg)?.second?.name
                ListItem(
                    modifier = Modifier.clickable { go(Route.AppRules(a.pkg)) },
                    colors = ListItemDefaults.colors(containerColor = Palette.Bg),
                    leadingContent = { AppIcon(a.pkg) },
                    headlineContent = { Text(a.label, fontWeight = FontWeight.SemiBold) },
                    supportingContent = {
                        Column {
                        Text(
                            (inGroup?.let { "${Copy.inGroup(it)} · " } ?: "") + Copy.rulesSummary(r, a.pkg in state.rules.appPlans),
                            color = if (g == Group.Banned) Palette.Bad else Palette.Muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Feed.of(a.pkg)?.let { FeedMark(it, Feeds.rules(state.rules, it)) }
                        }
                    },
                    trailingContent = { Text("›", color = Palette.Dim) },
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
