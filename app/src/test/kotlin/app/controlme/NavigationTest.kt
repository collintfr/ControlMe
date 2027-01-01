package app.controlme

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.controlme.core.*
import app.controlme.engine.Protection
import app.controlme.ui.MainActivity
import app.controlme.ui.Screens
import app.controlme.ui.theme.ControlMeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Opens and closes screens the way you would, to check that each one opens with the right app, group, or feed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h2400dp-xhdpi")
class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val ctx get() = ApplicationProvider.getApplicationContext<ControlMeApp>()

    private fun start(ready: Boolean = true, newApps: List<String> = emptyList(), kind: Group = Group.Controlled) {
        val rules = Rules(groups = mapOf("social" to AppGroup("Friends", setOf(REDDIT), AppRules(kind))))
        ctx.engine.replaceState(State(rules = rules, setupDoneAt = 0, newApps = newApps))
        val status = Protection.Status(accessibility = ready, admin = ready, notifications = true, battery = true, installUpdates = true)
        compose.setContent { ControlMeTheme { Screens(status) {} } }
    }

    /** Finds one part of the screen. Waits for it, because app lists load in the background. */
    private fun find(what: SemanticsMatcher) = compose.onNode(what).also {
        compose.waitUntil(5_000) { compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun tap(text: String) = find(hasText(text) and hasClickAction()).performClick()
    private fun tab(name: String) = find(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
    private fun sees(text: String) = find(hasText(text)).assertIsDisplayed()
    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    private fun canGoBack() = compose.runOnIdle { compose.activity.onBackPressedDispatcher.hasEnabledCallbacks() }

    @Test fun backClosesAScreenButLeavesFromATab() {
        start()
        tab(Copy.PLAN)
        sees(Copy.EACH_APP)
        assertEquals(false, canGoBack())
        tab(Copy.SETTINGS)
        tap(Copy.PARTS)
        sees(Copy.PARTS_TITLE)
        assertEquals(true, canGoBack())
        back()
        sees(Copy.PROTECTION.uppercase())
        assertEquals(false, canGoBack())
    }

    @Test fun trendsOpensForEveryApp() {
        start()
        tap(Copy.TRENDS)
        sees(Copy.TRENDS_SUB)
    }

    @Test fun oneFeedAndAllFeedsBothOpen() {
        ctx.installFake(SNAPCHAT)
        start()
        tab(Copy.SETTINGS)
        tap(Copy.PARTS)
        tap(Copy.feedName(Feed.SNAPCHAT))
        sees(Copy.PARTS_SUB)
        back()
        tap(Copy.feedName(null))
        sees(Copy.PARTS_TOGETHER_HELP)
    }

    @Test fun deletingAGroupGoesBackOnce() {
        start()
        tab(Copy.APPS)
        tap("Friends")
        tap(Copy.DELETE_GROUP)
        tap(Copy.DELETE)
        sees(Copy.ADD_A_GROUP)
    }

    @Test fun removingAWebsiteGoesBackToTheList() {
        start()
        ctx.engine.run { replaceState(state.value.copy(rules = Rules(apps = mapOf("site:example.org" to AppRules(Group.Controlled))))) }
        tab(Copy.WEBSITES)
        tap("example.org")
        sees(Copy.siteHelp("example.org"))
        tap(Copy.REMOVE_WEBSITE)
        sees(Copy.NO_WEBSITES)
    }

    @Test fun aCategoryOpensItsRules() {
        start()
        tab(Copy.WEBSITES)
        tap(Copy.siteCategory(SiteCategory.Social))
        sees(Copy.categoryHelp(SiteCategory.Social))
    }

    @Test fun lockdownListsAppsFromEssentialGroups() {
        start(kind = Group.Essential)
        tab(Copy.SETTINGS)
        tap(Copy.ESSENTIAL_APPS)
        sees(REDDIT)
    }

    @Test fun aNewAppNotificationOpensTheSortScreen() {
        start(newApps = listOf(REDDIT))
        MainActivity.sortRequest.value = true
        sees(Copy.SORT_TITLE)
        back()
        sees(Copy.SORT_NOW)
        assertEquals(false, canGoBack())
    }

    @Test fun setupComesFirstUntilProtectionIsOn() {
        start(ready = false)
        sees(Copy.SET_UP_CONTROLME)
        assertEquals(false, canGoBack())
    }

    @Test fun aWaitingChangeShowsRightAwayAndCancelBringsTheOldRuleBack() {
        start()
        ctx.engine.run {
            val rules = Rules(groups = mapOf("social" to AppGroup("Friends", setOf(REDDIT), AppRules(Group.Controlled, overrideEveryOpen = true, dailyLimitMin = 60))))
            replaceState(state.value.copy(rules = rules))
            // Send the change through the core here, so this test doesn't wait on the engine's thread.
            val edit = Edit.SetGroup("social", rules.groups.getValue("social").let { it.copy(rules = it.rules.copy(dailyLimitMin = 120)) })
            replaceState(Core.step(env, state.value, Event.EditRules(edit, time())).state)
        }
        tab(Copy.APPS)
        tap("Friends")
        sees(Copy.aDay(120))
        val at = ctx.engine.state.value.pending.single().effectiveAt
        sees(Copy.until(at, ctx.engine.env.zone, Copy.aDay(60)))
        tap(Copy.CANCEL)
        sees(Copy.aDay(60))
        compose.onNode(hasText(Copy.aDay(120))).assertDoesNotExist()
    }

    private companion object { const val REDDIT = "com.reddit.frontpage"; const val SNAPCHAT = "com.snapchat.android" }
}
