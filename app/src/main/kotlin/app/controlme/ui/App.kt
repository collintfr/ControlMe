package app.controlme.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.controlme.core.Copy
import app.controlme.core.Feed
import app.controlme.engine.Protection
import app.controlme.ui.screens.*
import app.controlme.ui.setup.SortNewAppsScreen
import app.controlme.ui.setup.Walkthrough
import app.controlme.ui.theme.Palette
import kotlinx.serialization.Serializable

/** Every screen you can open. */
@Serializable
sealed interface Route {
    @Serializable data object Today : Route
    @Serializable data object Apps : Route
    @Serializable data object Websites : Route
    @Serializable data object Plan : Route
    @Serializable data object Settings : Route
    @Serializable data class AppRules(val pkg: String) : Route
    /** Rules for a website or a category of websites. */
    @Serializable data class Website(val key: String) : Route
    @Serializable data class AppPlan(val pkg: String) : Route
    @Serializable data object Lockdown : Route
    /** The apps your phone needs, which ControlMe never blocks. */
    @Serializable data object SystemApps : Route
    @Serializable data object Setup : Route
    @Serializable data object SortNewApps : Route
    @Serializable data class Group(val id: String) : Route
    /** Every part of an app that ControlMe can block. */
    @Serializable data object Parts : Route
    /** Rules for one feed, or for all feeds if [feed] is null. */
    @Serializable data class Part(val feed: Feed?) : Route
    /** Use over time, for every app that counts or for one app. */
    @Serializable data class Trends(val pkg: String?) : Route
}

private class Tab(val route: Route, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Route.Today, Copy.TODAY, NavIcons.Today),
    Tab(Route.Apps, Copy.APPS, NavIcons.Apps),
    Tab(Route.Websites, Copy.WEBSITES, NavIcons.Websites),
    Tab(Route.Plan, Copy.PLAN, NavIcons.Plan),
    Tab(Route.Settings, Copy.SETTINGS, NavIcons.Settings),
)

@Composable
fun BottomMenu(selected: Int, onPick: (Int) -> Unit) {
    NavigationBar(containerColor = Palette.Surface) {
        tabs.forEachIndexed { i, tab ->
            NavigationBarItem(
                selected = selected == i,
                onClick = { onPick(i) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(tab.label) },
            )
        }
    }
}

/** Shows setup until you finish it, then the app. */
@Composable
fun App() {
    val context = LocalContext.current
    var protection by remember { mutableStateOf(Protection.status(context)) }
    val refresh = { protection = Protection.status(context) }
    LifecycleResumeEffect(Unit) {
        refresh()
        onPauseOrDispose { }
    }
    if (rememberState().setupDoneAt != null) Screens(protection, refresh)
    else Box(Modifier.fillMaxSize().background(Palette.Bg).systemBarsPadding()) { Walkthrough(protection, refresh) }
}

@Composable
fun Screens(protection: Protection.Status, onRefresh: () -> Unit) {
    val state = rememberState()
    val avg = rememberUsageAverages()
    val nav = rememberNavController()
    val start = remember { if (protection.ready) Route.Today else Route.Setup }
    val go: (Route) -> Unit = { nav.navigate(it) }
    val goToToday = { nav.navigate(Route.Today) { popUpTo(nav.graph.id) } }

    val wantsSort by MainActivity.sortRequest.collectAsState()
    LaunchedEffect(wantsSort) {
        if (!wantsSort) return@LaunchedEffect
        MainActivity.sortRequest.value = false
        if (state.newApps.isNotEmpty()) { goToToday(); go(Route.SortNewApps) }
    }
    val top by nav.currentBackStackEntryAsState()
    val tab = tabs.indexOfFirst { top?.destination?.hasRoute(it.route::class) ?: (it.route == start) }

    Scaffold(
        containerColor = Palette.Bg,
        bottomBar = {
            if (tab >= 0) BottomMenu(tab) { picked ->
                // Each tab keeps its place, and Back on any tab leaves ControlMe.
                nav.navigate(tabs[picked].route) {
                    popUpTo(nav.graph.id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        },
    ) { pad ->
        NavHost(
            nav, startDestination = start, modifier = Modifier.padding(pad).fillMaxSize(),
            enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None },
        ) {
            // A screen can only close itself. Without this check, asking twice would close the one under it too.
            fun back(entry: NavBackStackEntry): () -> Unit = { if (nav.currentBackStackEntry == entry) nav.popBackStack() }

            screen<Route.Today> { TodayScreen(protection, go) }
            screen<Route.Apps> { AppsScreen(go, avg) }
            screen<Route.Websites> { WebsitesScreen(go) }
            screen<Route.Website> { WebsiteScreen(it.toRoute<Route.Website>().key, go, back(it)) }
            screen<Route.Plan> { PlanScreen(null, go, back(it)) }
            screen<Route.Settings> { SettingsScreen(protection, go) }
            screen<Route.AppRules> { AppRulesScreen(it.toRoute<Route.AppRules>().pkg, go, back(it)) }
            screen<Route.AppPlan> { PlanScreen(it.toRoute<Route.AppPlan>().pkg, go, back(it)) }
            screen<Route.Lockdown> { LockdownScreen(back(it)) }
            screen<Route.SystemApps> { SystemAppsScreen(back(it)) }
            screen<Route.Group> { GroupScreen(it.toRoute<Route.Group>().id, back(it), avg) }
            screen<Route.Trends> { TrendsScreen(it.toRoute<Route.Trends>().pkg, go, back(it)) }
            screen<Route.Parts> { PartsScreen(go, back(it)) }
            screen<Route.Part> { FeedScreen(it.toRoute<Route.Part>().feed, back(it)) }
            screen<Route.SortNewApps> { SortNewAppsScreen(avg, back(it)) }
            screen<Route.Setup> { SetupScreen(protection, onRefresh, onDone = goToToday) }
        }
    }
}

private inline fun <reified T : Route> NavGraphBuilder.screen(noinline content: @Composable (NavBackStackEntry) -> Unit) =
    composable<T> { content(it) }
