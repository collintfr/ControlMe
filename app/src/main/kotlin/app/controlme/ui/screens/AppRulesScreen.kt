package app.controlme.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.engine
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

@Composable
fun AppRulesScreen(pkg: String, go: (Route) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val state = rememberState()
    val r = state.rules.app(pkg)
    val label = remember(pkg) { context.catalog.label(pkg) }
    val set: (AppRules) -> Unit = { context.edit(Edit.SetApp(pkg, it)) }
    val inGroup = state.rules.groupOf(pkg)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        ScreenTitle(label, groupLabel(state.rules.effective(pkg).group), onBack = back)
        if (inGroup != null) {
            val (id, g) = inGroup
            CardBox(Modifier.padding(bottom = 12.dp), onClick = { go(Route.Group(id)) }) {
                Row2(Copy.inGroup(g.name), if (r.group == Group.Normal) Copy.followsGroup(g.name) else Copy.ownRulesReplace(g.name)) {
                    Text("›", color = Palette.Dim)
                }
            }
        }
        val feed = Feed.of(pkg)
        if (feed != null) {
            CardBox(Modifier.padding(bottom = 12.dp), onClick = { go(Route.Part(feed)) }) {
                Row2(Copy.partCardTitle(feed), Copy.partCardSub(feed, Feeds.rules(state.rules, feed)), Palette.Accent) { Text("›", color = Palette.Dim) }
            }
        }
        if (inGroup != null) SectionLabel(Copy.OWN_RULES)
        RulesEditor(r, forGroup = false, set = set)
        if (r.group == Group.Controlled) {
            Spacer(Modifier.height(12.dp))
            CardBox(onClick = { go(Route.AppPlan(pkg)) }) {
                Row2(Copy.STEP_DOWN_PLAN, if (pkg in state.rules.appPlans) Copy.ON_THIS_APP_S_LIMIT else Copy.OFF_LOWER_THIS_APP_S) {
                    Text("›", color = Palette.Dim)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        CardBox(onClick = { go(Route.Trends(pkg)) }) { Row2(Copy.SEE_TRENDS) { Text("›", color = Palette.Dim) } }

        val mine = state.pending.filter { it.edit.key == "app:$pkg" || it.edit.key == "appPlan:$pkg" }
        if (mine.isNotEmpty()) { Spacer(Modifier.height(12.dp)); PendingCards(mine) }
        Spacer(Modifier.height(12.dp))
        val newUntil = Core.newAppGraceEndsAt(state, pkg, rememberNow())
        if (newUntil != null) InfoNote(Copy.newAppGrace(newUntil, context.engine.env.zone)) else WaitNote(state)
        if (r.group != Group.Normal) {
            TextButton({ set(AppRules()) }, Modifier.padding(top = 8.dp)) { Text(Copy.removeAllRules(label), color = Palette.Muted) }
        }
        Spacer(Modifier.height(24.dp))
    }
}
