/*
 * Copyright (C) 2026 Scrolless
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * Written for ControlMe in December 2026, to test ScreenWatcher.
 */
package com.scrolless.app

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.view.accessibility.AccessibilityEvent
import com.scrolless.app.accessibility.IndexedTestNode
import com.scrolless.app.accessibility.TestAccessibilityService
import com.scrolless.app.accessibility.showTestWindow
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.ui.overlay.TimerPosition
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [29, 34], shadows = [IndexedTestNode::class])
class ScreenWatcherTest {
    private val service = Robolectric.buildService(TestAccessibilityService::class.java).create().get()
    private val seen = mutableListOf<FeedOnScreen?>()
    private val position = object : TimerPosition {
        override val x = 0
        override val y = 0
        override fun save(x: Int, y: Int) = Unit
    }
    private val watcher = ScreenWatcher(service, position) { seen += it }
    private val spotlight = FeedOnScreen(BlockableApp.SNAPCHAT, SNAPCHAT, isStory = false, sentByDm = false)

    @After fun stop() = watcher.stop()

    @Test
    fun `reports a feed once, then says when it is gone`() {
        show("spotlight_container"); show("spotlight_container")
        assertEquals(listOf<FeedOnScreen?>(spotlight), seen)
        show("chat")
        assertEquals(listOf(spotlight, null), seen)
        assertNull(watcher.current)
    }

    @Test
    fun `Stories are reported apart from Spotlight`() {
        show("opera_viewer")
        assertEquals(listOf<FeedOnScreen?>(spotlight.copy(isStory = true)), seen)
        show("spotlight_container")
        assertEquals(listOf(spotlight.copy(isStory = true), null, spotlight), seen)
    }

    @Test
    fun `blocking Spotlight goes back, and asks again if it is still there`() {
        show("spotlight_container")
        assertTrue(watcher.block(spotlight, "Closed", "Why"))
        assertEquals(listOf(GLOBAL_ACTION_BACK), shadowOf(service).globalActionsPerformed)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertEquals(listOf<FeedOnScreen?>(spotlight, spotlight), seen)
    }

    @Test
    fun `a late answer does nothing after you leave`() {
        show("spotlight_container"); show("chat")
        assertFalse(watcher.block(spotlight, "Closed", "Why"))
        assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())
    }

    @Test
    fun `an allowed feed is checked again when you ask`() {
        show("spotlight_container")
        watcher.allow(spotlight, 5_000, null)
        ShadowLooper.idleMainLooper(4_900, TimeUnit.MILLISECONDS)
        assertEquals(1, seen.size)
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        assertEquals(listOf<FeedOnScreen?>(spotlight, spotlight), seen)
    }

    @Test
    fun `apps without a feed are never read`() {
        show("spotlight_container", "com.example.other")
        assertTrue(seen.isEmpty())
    }

    private fun show(viewId: String, pkg: String = SNAPCHAT) {
        service.showTestWindow(pkg, viewId = viewId)
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply { packageName = pkg }
        watcher.onAccessibilityEvent(event)
    }

    private companion object { const val SNAPCHAT = "com.snapchat.android" }
}
