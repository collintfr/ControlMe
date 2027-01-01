package app.controlme

import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import app.controlme.core.*
import app.controlme.engine.Engine
import app.controlme.engine.StateStore
import app.controlme.service.ShieldTarget
import app.controlme.service.WindowMapper
import app.controlme.ui.MainActivity
import app.controlme.ui.cover.CoverActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.ZoneOffset

/** Shell tests cover only event mapping and storage. Rules are tested in :core. */
@RunWith(RobolectricTestRunner::class)
class ShellTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun windowChangesBecomeForegroundApps() {
        val t = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        assertEquals("com.reddit", WindowMapper.foreground(t, "com.reddit", "MainActivity", emptySet(), "self"))
        assertNull(WindowMapper.foreground(t, "com.android.systemui", "Shade", emptySet(), "self"))
        assertEquals("com.android.systemui", WindowMapper.foreground(t, "com.android.systemui", "com.android.systemui.recents.RecentsActivity", emptySet(), "self"))
        assertNull(WindowMapper.foreground(t, "com.kbd", "Keyboard", setOf("com.kbd"), "self"))
        assertNull(WindowMapper.foreground(t, "com.reddit", "android.widget.Toast\$TN", emptySet(), "self"))
        assertNull(WindowMapper.foreground(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, "com.reddit", null, emptySet(), "self"))
    }

    @Test fun aCoverIsNotAnAppYouOpened() {
        val t = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        assertNull(WindowMapper.foreground(t, "self", "android.widget.FrameLayout", emptySet(), "self"))
        assertNull(WindowMapper.foreground(t, "self", null, emptySet(), "self"))
        for (screen in listOf(MainActivity::class, CoverActivity::class)) {
            assertEquals("self", WindowMapper.foreground(t, "self", screen.java.name, emptySet(), "self"))
        }
        assertEquals("com.reddit", WindowMapper.foreground(t, "com.reddit", "android.widget.FrameLayout", emptySet(), "self"))
    }

    @Test fun theAppInFrontIsNeverTheKeyboardOrTheShade() {
        fun w(pkg: String, active: Boolean = false) = WindowMapper.AppWindow(pkg, active)
        val kbd = setOf("com.kbd")
        assertEquals("com.reddit", WindowMapper.front(listOf(w("com.kbd", true), w("com.reddit")), kbd))
        assertEquals("com.reddit", WindowMapper.front(listOf(w("com.android.systemui", true), w("com.reddit")), kbd))
        // In split screen, it's the app you're using.
        assertEquals("com.reddit", WindowMapper.front(listOf(w("com.maps"), w("com.reddit", true)), kbd))
        assertEquals("com.android.systemui", WindowMapper.front(listOf(w("com.android.systemui")), kbd))
        assertNull(WindowMapper.front(emptyList(), kbd))
    }

    @Test fun theShieldStaysUntilYouLeaveOrTheAppMayOpen() {
        val t = ShieldTarget("com.yt", first = "launcher", since = 0L)
        // The app is still coming to the front.
        assertEquals(false, t.seen("launcher").isOver("launcher", null, 100))
        val open = t.seen("com.yt")
        assertEquals(false, open.isOver("com.yt", null, 60_000))
        assertEquals(false, open.isOver(null, null, 60_000))
        assertEquals(true, open.isOver("launcher", null, 60_000))
        assertEquals(true, open.isOver("com.yt", "com.yt", 60_000))
        // A banned app's store page is blocked, but the store is the app in front.
        val store = ShieldTarget("com.tiktok", first = "com.android.vending", since = 0L).seen("com.android.vending")
        assertEquals(false, store.isOver("com.android.vending", "com.android.vending", 60_000))
    }

    @Test fun goingHomeTakesTheShieldDownBeforeTheSwipeEnds() {
        val open = ShieldTarget("com.yt", first = null, since = 0L)
        // The home screen can show behind an app that's opening, or behind a small window. That alone isn't leaving.
        assertEquals(false, open.isOver("com.yt", null, 5_000, homeShows = true))
        val leaving = open.copy(leavingSince = 5_000)
        assertEquals(false, leaving.isOver("com.yt", null, 5_100, homeShows = false))
        assertEquals(true, leaving.isOver("com.yt", null, 5_100, homeShows = true))
        // You stopped the swipe and stayed, so the shield can come back.
        assertEquals(false, leaving.isLeaving(5_000 + ShieldTarget.LEAVE_MS + 1))
        // You got home. Opening the app again covers it right away.
        assertEquals(false, leaving.seen("launcher").isLeaving(5_200))
    }

    /** The picker often has no icon, so ControlMe must ask Android for it by what it does. */
    @Test fun thePhonesFilePickerIsNeverBlocked() {
        ctx.installFake("com.maker.picker", system = true, handles = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
        val env = app.controlme.engine.AppCatalog(ctx).env()
        for (p in listOf("com.maker.picker", "com.google.android.documentsui")) {
            assertEquals(true, p in env.alwaysAllowed)
            assertEquals(true, p in env.helpers)
        }
        // Files by Google helps other apps, but follows the rules you set for it.
        assertEquals(false, "com.google.android.apps.nbu.files" in env.alwaysAllowed)
        assertEquals(true, "com.google.android.apps.nbu.files" in env.helpers)
    }

    @Test fun appsYourPhoneNeedsAreFoundByWhatTheyDo() {
        fun screen(action: String, category: String) = Intent(action).addCategory(category)
        ctx.installFake("com.example.launcher", handles = screen(Intent.ACTION_MAIN, Intent.CATEGORY_HOME))
        ctx.installFake("com.example.clock", system = true, handles = Intent(android.provider.AlarmClock.ACTION_SET_ALARM))
        ctx.installFake("com.example.hidden", system = true, handles = Intent("com.example.NOTHING"))
        ctx.installFake("com.example.planner")
        val catalog = app.controlme.engine.AppCatalog(ctx)
        val found = catalog.systemApps()
        assertEquals(SystemJob.Launcher, found["com.example.launcher"])
        assertEquals(SystemJob.Clock, found["com.example.clock"])
        assertEquals(SystemJob.Background, found["com.example.hidden"])
        assertNull(found["com.example.planner"])
        val listed = catalog.launchable().map { it.pkg }
        assertEquals(true, "com.example.planner" in listed)
        assertEquals(false, "com.example.launcher" in listed)
    }

    @Test fun stateSavesAndLoads() {
        val dir = File(ctx.filesDir, "t1").apply { mkdirs() }
        val store = StateStore(dir)
        assertEquals(State(), store.load())
        val s = State(rules = Rules(dailyTotalMin = 90), overridesUsed = 2)
        store.save(s)
        assertEquals(s, StateStore(dir).load())
    }

    @Test fun aBrokenFileStartsFresh() {
        val dir = File(ctx.filesDir, "t2").apply { mkdirs() }
        File(dir, "state.json").writeText("{not json")
        assertEquals(State(), StateStore(dir).load())
    }

    /**
     * Waits until the engine has saved what you expect. A busy computer can take a while.
     * This reads the file itself, because [StateStore.load] removes a save that's still being written.
     */
    private fun waitForSaved(dir: File, expected: (State) -> Boolean) {
        fun saved() = runCatching { stateFromJson(File(dir, "state.json").readText()) }.getOrNull()
        val deadline = System.currentTimeMillis() + 5_000
        while (saved()?.let(expected) != true && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals(true, saved()?.let(expected))
    }

    @Test fun engineRunsEventsThroughTheCoreAndSaves() {
        val dir = File(ctx.filesDir, "t3").apply { mkdirs() }
        val env = Env(ZoneOffset.UTC, "self", emptySet())
        val engine = Engine(StateStore(dir), { env }, CoroutineScope(SupervisorJob() + Dispatchers.Default))
        engine.send { Event.EditRules(Edit.SetDailyTotal(45), it) }
        waitForSaved(dir) { it.rules.dailyTotalMin == 45 }
        assertEquals(45, engine.state.value.rules.dailyTotalMin)
    }

    @Test fun settingTheClockAheadDoesNotChangeControlMesTime() {
        val dir = File(ctx.filesDir, "t4").apply { mkdirs() }
        StateStore(dir).save(State(rules = Rules(dailyTotalMin = 30), setupDoneAt = 0L))
        val env = Env(ZoneOffset.UTC, "self", emptySet())
        val noon = 1_767_614_400_000L
        val day = 24 * 60 * 60_000L
        var clock = ClockReading(noon, 1_000L, 1)
        val engine = Engine(StateStore(dir), { env }, CoroutineScope(SupervisorJob() + Dispatchers.Default), readClock = { clock })
        engine.send { Event.EditRules(Edit.SetDailyTotal(60), it) }
        waitForSaved(dir) { it.pending.singleOrNull()?.effectiveAt == noon + day }
        // A tick isn't always saved, but a moved clock is.
        clock = ClockReading(noon + 2 * day, 1_000L, 1)
        engine.send { Event.Tick(it) }
        waitForSaved(dir) { it.clockAhead == 2 * day && it.pending.singleOrNull()?.effectiveAt == noon + day && it.rules.dailyTotalMin == 30 }
        assertEquals(noon, engine.time())
    }

    /** Written by a version before emergencies and websites. If it didn't load, you'd lose your rules. */
    @Test fun stateFromAnOlderVersionStillLoads() {
        val dir = File(ctx.cacheDir, "older").apply { mkdirs() }
        File(dir, "state.json").writeText(
            """{"rules":{"apps":{"yt":{"group":"Controlled","dailyLimitMin":60},"maps":{"group":"Essential"}},"dailyTotalMin":120,
            "groups":{"g":{"name":"Social","apps":["reddit"],"rules":{"group":"Controlled","dailyLimitMin":30}}}},
            "usage":{"20000":{"yt":60000}},"session":{"pkg":"yt","startedAt":1,"countedUntil":2},"setupDoneAt":5}""",
        )
        val s = StateStore(dir).load()
        assertEquals(120, s.rules.dailyTotalMin)
        assertEquals(AppRules(Group.Controlled, dailyLimitMin = 60), s.rules.app("yt"))
        assertEquals(setOf("reddit"), s.rules.groups.getValue("g").apps)
        assertEquals(60_000L, s.usage.getValue(20000)["yt"])
        assertEquals("yt", s.session?.pkg)
        assertEquals(true, s.emergencyReady)
        assertEquals(24, s.rules.emergencyHours)
    }
}
