package app.controlme

import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import app.controlme.core.*
import app.controlme.engine.Engine
import app.controlme.engine.StateStore
import app.controlme.service.WindowMapper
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
        assertEquals("com.reddit", WindowMapper.foreground(t, "com.reddit", "MainActivity", emptySet()))
        assertNull(WindowMapper.foreground(t, "com.android.systemui", "Shade", emptySet()))
        assertNull(WindowMapper.foreground(t, "com.kbd", "Keyboard", setOf("com.kbd")))
        assertNull(WindowMapper.foreground(t, "com.reddit", "android.widget.Toast\$TN", emptySet()))
        assertNull(WindowMapper.foreground(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, "com.reddit", null, emptySet()))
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

    @Test fun engineRunsEventsThroughTheCoreAndSaves() {
        val dir = File(ctx.filesDir, "t3").apply { mkdirs() }
        val env = Env(ZoneOffset.UTC, "self", emptySet())
        val engine = Engine(StateStore(dir), { env }, CoroutineScope(SupervisorJob() + Dispatchers.Default))
        engine.send { Event.EditRules(Edit.SetDailyTotal(45), it) }
        val deadline = System.currentTimeMillis() + 5_000
        while (engine.state.value.rules.dailyTotalMin != 45 && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals(45, engine.state.value.rules.dailyTotalMin)
        Thread.sleep(100)
        assertEquals(45, StateStore(dir).load().rules.dailyTotalMin)
    }
}
