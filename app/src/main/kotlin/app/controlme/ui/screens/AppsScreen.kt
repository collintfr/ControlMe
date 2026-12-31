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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.controlme.core.Copy
import app.controlme.core.Feed
import app.controlme.core.Feeds
import app.controlme.core.GROUP_ORDER
import app.controlme.core.Group
import app.controlme.core.Rules
import app.controlme.core.Sites
import app.controlme.engine.AppInfo
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

/** Your groups and your apps, in 2 separate views. [avg] is average daily use per app, if known. */
@Composable
fun AppsScreen(go: (Route) -> Unit, avg: Map<String, Long> = emptyMap(), startView: Int = 0) {
    var view by rememberSaveable { mutableIntStateOf(startView) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        ScreenTitle(Copy.APPS)
        Tabs(listOf(Copy.GROUPS, Copy.APPS), view) { view = it }
        if (view == 0) GroupsView(go, avg) else SingleAppsView(go)
    }
}

@Composable
private fun GroupsView(go: (Route) -> Unit, avg: Map<String, Long>) {
    val context = LocalContext.current
    val groups = rememberState().rules.groupsByRule()
    LazyColumn(Modifier.fillMaxSize()) {
        for ((kind, list) in groups) {
            item(key = "h$kind") { KindHeader(kind, list.size) }
            items(list, key = { it.first }) { (id, g) -> GroupCard(g.without(context.systemApps), avg, { go(Route.Group(id)) }) }
        }
        item(key = "add") {
            OutlinedButton({ go(Route.Group(context.addGroup(Copy.NEW_GROUP))) }, Modifier.padding(vertical = 20.dp)) { Text(Copy.ADD_A_GROUP) }
        }
    }
}

@Composable
private fun SingleAppsView(go: (Route) -> Unit) {
    val rules = rememberState().rules
    val apps = rememberApps()
    val system = LocalContext.current.systemApps
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<Group?>(null) }
    // Banned apps may not be installed, but they still belong on the list.
    val all = remember(apps, rules.apps) { apps + (rules.apps.keys.filterNot(Sites::isSite).toSet() - system - apps.map { it.pkg }.toSet()).map { AppInfo(it, it) } }
    fun byKind(list: List<AppInfo>) = list.groupBy { rules.effective(it.pkg).group }
    val counts = byKind(all).mapValues { it.value.size }
    val shown = byKind(all.matching(query)).filterKeys { filter == null || it == filter }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(top = 12.dp), placeholder = { Text(Copy.SEARCH_APPS) },
                singleLine = true, shape = RoundedCornerShape(24.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(Copy.ALL, filter == null) { filter = null }
                for (g in GROUP_ORDER) Chip("${Copy.kindName(g)} ${counts[g] ?: 0}", filter == g) { filter = g.takeIf { filter != g } }
            }
        }
        for (g in GROUP_ORDER) {
            val list = shown[g] ?: continue
            item(key = "h$g") { KindHeader(g, list.size) }
            items(list, key = { "${g}_${it.pkg}" }) { a -> AppRow(a, rules) { go(Route.AppRules(a.pkg)) } }
        }
        item { Gap(24.dp) }
    }
}

@Composable
private fun AppRow(app: AppInfo, rules: Rules, onClick: () -> Unit) {
    val r = rules.effective(app.pkg)
    val inGroup = rules.groupOf(app.pkg)?.second?.name
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Palette.Bg),
        leadingContent = { AppIcon(app.pkg) },
        headlineContent = { Text(app.label, fontWeight = FontWeight.SemiBold) },
        supportingContent = {
            Column {
                Hint(
                    listOfNotNull(inGroup?.let(Copy::inGroup), Copy.rulesSummary(r, app.pkg in rules.appPlans)).joinToString(" · "),
                    color = if (r.group == Group.Banned) Palette.Bad else Palette.Muted,
                )
                Feed.of(app.pkg)?.let { FeedMark(it, Feeds.rules(rules, it)) }
            }
        },
        trailingContent = { Chevron() },
    )
}
