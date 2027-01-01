package app.controlme.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
    val now = rememberState().rules
    val state = rememberPlanned()
    val own = state.rules.app(pkg)
    val label = remember(pkg) { context.catalog.label(pkg) }
    val set: (AppRules) -> Unit = { context.edit(Edit.SetApp(pkg, it)) }
    val mine = { e: Edit -> e.key == "app:$pkg" || e.key == "appPlan:$pkg" }
    val inGroup = state.rules.groupOf(pkg)

    ScrollingScreen {
        ScreenTitle(label, Copy.kindName(state.rules.effective(pkg).group), onBack = back)
        inGroup?.let { (id, g) ->
            LinkCard(
                Copy.inGroup(g.name), if (own.group == Group.Normal) Copy.followsGroup(g.name) else Copy.ownRulesReplace(g.name),
                Modifier.padding(bottom = 12.dp),
            ) { go(Route.Group(id)) }
        }
        Feed.of(pkg)?.let { feed ->
            LinkCard(Copy.partCardTitle(feed), Copy.partCardSub(feed, Feeds.rules(state.rules, feed)), Modifier.padding(bottom = 12.dp), Palette.Accent) {
                go(Route.Part(feed))
            }
        }
        if (inGroup != null) SectionLabel(Copy.OWN_RULES)
        Starts(state, mine) { RulesEditor(own, forGroup = false, now = now.app(pkg), set = set) }
        if (own.group == Group.Controlled) {
            Gap()
            LinkCard(Copy.STEP_DOWN_PLAN, if (pkg in state.rules.appPlans) Copy.ON_THIS_APP_S_LIMIT else Copy.OFF_LOWER_THIS_APP_S) { go(Route.AppPlan(pkg)) }
        }
        Gap()
        LinkCard(Copy.SEE_TRENDS) { go(Route.Trends(pkg)) }

        WaitingChanges(state, mine)
        Gap()
        val newUntil = Core.newAppGraceEndsAt(state, pkg, rememberNow())
        if (newUntil != null) InfoNote(Copy.newAppGrace(newUntil, context.engine.env.zone)) else WaitNote()
        if (own.group != Group.Normal) {
            TextButton({ set(AppRules()) }, Modifier.padding(top = 8.dp)) { Text(Copy.removeAllRules(label), color = Palette.Muted) }
        }
    }
}
