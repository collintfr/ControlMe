package app.controlme.ui

import app.controlme.core.Copy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.controlme.core.Edit
import app.controlme.core.Event
import app.controlme.engine
import app.controlme.engine.Protection
import app.controlme.ui.screens.*
import app.controlme.ui.setup.Walkthrough
import app.controlme.ui.setup.SortNewAppsScreen
import androidx.compose.foundation.background
import app.controlme.ui.theme.ControlMeTheme
import app.controlme.ui.theme.Palette

sealed interface Route {
    data object Today : Route
    data object Apps : Route
    data object Plan : Route
    data object Settings : Route
    data class AppRules(val pkg: String) : Route
    data class AppPlan(val pkg: String) : Route
    data object Lockdown : Route
    data object Setup : Route
    data object SortNewApps : Route
    data class Group(val id: String) : Route
    /** Every part of an app that ControlMe can block. */
    data object Parts : Route
    /** Rules for one feed, or for all feeds if [feed] is null. */
    data class Part(val feed: app.controlme.core.Feed?) : Route
    /** Use over time, for every app that counts or for one app. */
    data class Trends(val pkg: String?) : Route
}

/** Sends a rule change. The core decides if it starts now or waits. */
fun android.content.Context.edit(e: Edit) = engine.send { Event.EditRules(e, it) }

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_SORT_NEW = "sort_new_apps"
        /** Set when a "new app" notification opens ControlMe. */
        val sortRequest = kotlinx.coroutines.flow.MutableStateFlow(false)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_SORT_NEW, false)) sortRequest.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(EXTRA_SORT_NEW, false)) sortRequest.value = true
        Palette.load(this)
        enableEdgeToEdge()
        setContent { ControlMeTheme { App() } }
    }
}

private val tabLooks = listOf(
    Copy.TODAY to NavIcons.Today, Copy.APPS to NavIcons.Apps, Copy.PLAN to NavIcons.Plan, Copy.SETTINGS to NavIcons.Settings,
)

@Composable
fun BottomMenu(selected: Int, onPick: (Int) -> Unit) {
    NavigationBar(containerColor = Palette.Surface) {
        tabLooks.forEachIndexed { i, (label, icon) ->
            NavigationBarItem(
                selected = selected == i,
                onClick = { onPick(i) },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun App() {
    val context = LocalContext.current
    var protection by remember { mutableStateOf(Protection.status(context)) }
    LifecycleResumeEffect(Unit) {
        protection = Protection.status(context)
        onPauseOrDispose { }
    }
    val state = rememberState()
    if (state.setupDoneAt == null) {
        Box(Modifier.fillMaxSize().background(Palette.Bg).systemBarsPadding()) {
            Walkthrough(protection, onRefresh = { protection = Protection.status(context) })
        }
        return
    }
    val avg = rememberUsageAverages()
    var stack by remember { mutableStateOf(listOf<Route>(if (protection.ready) Route.Today else Route.Setup)) }
    val go: (Route) -> Unit = { stack = stack + it }
    val back: () -> Unit = { if (stack.size > 1) stack = stack.dropLast(1) }
    BackHandler(stack.size > 1, back)
    val wantsSort by MainActivity.sortRequest.collectAsState()
    LaunchedEffect(wantsSort) {
        if (wantsSort) { MainActivity.sortRequest.value = false; if (state.newApps.isNotEmpty()) stack = listOf(Route.Today, Route.SortNewApps) }
    }
    val tabs = listOf(Route.Today, Route.Apps, Route.Plan, Route.Settings)
    val top = stack.last()
    // Keeps each tab's place (scroll and chosen view) while you open a screen on top of it.
    val saved = rememberSaveableStateHolder()

    Scaffold(
        containerColor = Palette.Bg,
        bottomBar = {
            if (top in tabs) BottomMenu(tabs.indexOf(top)) { stack = listOf(tabs[it]) }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (val r = top) {
                Route.Today -> saved.SaveableStateProvider("today") { TodayScreen(protection, go) }
                Route.Apps -> saved.SaveableStateProvider("apps") { AppsScreen(go, avg) }
                Route.Plan -> saved.SaveableStateProvider("plan") { PlanScreen(null, go, back) }
                Route.Settings -> SettingsScreen(protection, go)
                is Route.AppRules -> AppRulesScreen(r.pkg, go, back)
                is Route.AppPlan -> PlanScreen(r.pkg, go, back)
                Route.Lockdown -> LockdownScreen(back)
                is Route.Group -> GroupScreen(r.id, back, avg)
                is Route.Trends -> key(r) { TrendsScreen(r.pkg, go, back) }
                Route.Parts -> PartsScreen(go, back)
                is Route.Part -> FeedScreen(r.feed, back)
                Route.SortNewApps -> SortNewAppsScreen(avg, back)
                Route.Setup -> SetupScreen(protection, onRefresh = { protection = Protection.status(context) }) { stack = listOf(Route.Today) }
            }
        }
    }
}
