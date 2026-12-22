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
 * Written for ControlMe in December 2026, based on Scrolless's ScrollessBlockAccessibilityService.
 */
package com.scrolless.app

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import com.scrolless.app.accessibility.ContentScanner
import com.scrolless.app.accessibility.DetectedBlockedContent
import com.scrolless.app.accessibility.coverDetector
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.ContentBlockAction
import com.scrolless.app.core.model.IntervalUsage
import com.scrolless.app.core.model.ResolvedBlockableApp
import com.scrolless.app.ui.overlay.BlockedContentOverlayManager
import com.scrolless.app.ui.overlay.TimerOverlayManager
import com.scrolless.app.ui.overlay.TimerPosition

/** A video feed that's on screen now. */
data class FeedOnScreen(
    val app: BlockableApp,
    val packageId: String,
    /** You're watching Stories, not the main video feed. */
    val isStory: Boolean,
    /** Someone sent you this video in a message. */
    val sentByDm: Boolean,
)

/** What the floating timer shows. */
sealed interface TimerReading {
    /** Time used so far today. */
    data class Today(val usedMillis: Long) : TimerReading

    /** Time used in the current interval. */
    data class Interval(val startMillis: Long, val usedMillis: Long, val lengthMillis: Long) : TimerReading
}

/**
 * Finds video feeds inside other apps, and closes or covers them.
 *
 * This class holds no rules. It calls [onFeed] when a feed appears, again each time a recheck is due,
 * and with null when the feed is gone. Your app then answers with [allow] or [block].
 * Call everything on the main thread.
 */
class ScreenWatcher(
    private val service: AccessibilityService,
    position: TimerPosition,
    private val onFeed: (FeedOnScreen?) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val power = service.getSystemService(PowerManager::class.java)
    private val covers = BlockedContentOverlayManager().apply { attachServiceContext(service) }
    private val timer = TimerOverlayManager(position).apply { attachServiceContext(service) }
    private var activity: ComponentName? = null
    private var foreground: ResolvedBlockableApp? = null
    private var content: DetectedBlockedContent? = null
    private var covered = false
    private var coverText = "" to ""
    private var timerSince: Long? = null
    private val scanner = ContentScanner(
        service = service,
        windowAttachedCover = { true },
        allowVideosSentByDm = { true },
        includeStories = { true },
        currentActivity = { activity },
    )
    private val recheck = Runnable { check() }

    /** The feed on screen now, if any. */
    val current: FeedOnScreen? get() = content?.asFeed()

    fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString()
        // Reading the screen costs battery, so do it only when a supported app is involved.
        if (foreground == null && content == null && pkg !in supportedPackages) return
        if (!power.isInteractive) return leave()

        // Dialogs and keyboards also send this event. Only a real screen's name ends in "Activity".
        val className = event.className?.toString()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && className?.endsWith("Activity") == true) {
            activity = pkg?.let { ComponentName(it, className) }
        }
        scan(pkg, event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED)
    }

    /** Looks at the screen again without waiting for an event, then asks the app what to do. */
    fun check() {
        handler.removeCallbacks(recheck)
        if (content == null) return
        if (!power.isInteractive) return leave()
        val before = content
        scan(null, windowsChanged = true)
        // A changed feed was already reported by the scan.
        if (content != null && content?.asFeed() == before?.asFeed()) onFeed(current)
    }

    private fun scan(eventPackage: String?, windowsChanged: Boolean) {
        val result = scanner.scan(eventPackage, windowsChanged, content?.app, foreground, content?.cover?.takeIf { covered })
        if (result.trackedAppExited) end(appLeft = true)
        val left = foreground != null && result.foregroundApp == null
        if (left && activity?.packageName == foreground?.packageId) activity = null
        foreground = result.foregroundApp
        if (foreground == null) return end(appLeft = true)
        // Android couldn't read the screen this time. Keep what we know.
        if (!result.rootAvailable) return
        val next = result.content
        if (next == null) {
            end(appLeft = false)
            if (foreground?.coverDetector != null) covers.hide()
        } else {
            found(next)
        }
    }

    private fun found(next: DetectedBlockedContent) {
        val before = content
        if (before != null && !before.canContinueWith(next)) end(appLeft = false)
        content = next
        if (covered) {
            // The video may have moved or changed size.
            if (!showCover(refresh = false)) covered = false
        }
        if (before?.asFeed() != next.asFeed()) onFeed(next.asFeed())
    }

    private fun end(appLeft: Boolean) {
        handler.removeCallbacks(recheck)
        val had = content ?: return
        content = null
        // An attached cover follows the app while it animates away. Remove it when you stay in the app.
        if (had.cover != null) if (appLeft) covers.onAppExit(power.isInteractive) else covers.hide()
        setCovered(false)
        timerSince?.let { timer.hide(it, System.currentTimeMillis()) }
        timerSince = null
        onFeed(null)
    }

    /** Lets [feed] play. Asks again after [recheckInMillis]. Shows the timer if [reading] is given. */
    fun allow(feed: FeedOnScreen, recheckInMillis: Long, reading: TimerReading?) {
        if (feed != current) return // You left before the answer came.
        if (content?.app?.coverDetector != null) covers.hide()
        setCovered(false)
        if (reading == null) {
            if (timerSince != null) timer.dismissImmediately()
            timerSince = null
        } else if (timerSince == null) {
            val now = System.currentTimeMillis()
            timerSince = now
            when (reading) {
                is TimerReading.Today -> timer.showDaily(now, reading.usedMillis)
                is TimerReading.Interval ->
                    timer.showInterval(now, IntervalUsage(reading.startMillis, reading.usedMillis), reading.lengthMillis)
            }
        }
        recheckIn(recheckInMillis.coerceIn(MIN_RECHECK, MAX_RECHECK))
    }

    /**
     * Stops [feed]. Covers the video if the rest of the screen should stay usable, or else goes back.
     * Checks again in a second, in case Back didn't leave the feed or the rules now allow it.
     * Returns true if it went back, so the app can say why.
     */
    fun block(feed: FeedOnScreen, title: String, description: String): Boolean {
        val seen = content
        if (feed != current || seen == null) return false
        if (timerSince != null) timer.dismissImmediately()
        timerSince = null
        recheckIn(MIN_RECHECK)
        return when (val action = seen.blockAction) {
            is ContentBlockAction.PerformGlobalAction -> service.performGlobalAction(action.action)
            ContentBlockAction.CoverVideoRegion -> {
                val newText = coverText != title to description
                coverText = title to description
                if (!covered || newText) setCovered(showCover(refresh = true))
                false
            }
        }
    }

    private fun showCover(refresh: Boolean): Boolean {
        val cover = content?.cover ?: return false
        return covers.show(cover.copy(title = coverText.first, description = coverText.second), refresh)
    }

    private fun setCovered(on: Boolean) {
        if (covered == on) return
        covered = on
        // While covered, hear about app switches at once, or an old cover can linger over the next app.
        service.serviceInfo?.let { info ->
            if (on) normalDelay = info.notificationTimeout
            info.notificationTimeout = if (on) 0L else normalDelay
            service.serviceInfo = info
        }
    }

    private var normalDelay = 250L

    private fun recheckIn(millis: Long) {
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, millis)
    }

    /** Forgets the current feed, for example when the screen turns off. */
    fun leave() {
        if (!power.isInteractive) covers.hide()
        end(appLeft = true)
        foreground = null
    }

    fun stop() {
        handler.removeCallbacks(recheck)
        covers.hide()
        timer.cleanup()
    }

    private fun DetectedBlockedContent.asFeed() = FeedOnScreen(app.app, app.packageId, isStory, blockingSuppressed)

    companion object {
        const val MIN_RECHECK = 1_000L
        const val MAX_RECHECK = 10_000L
        val supportedPackages: Set<String> = BlockableApp.entries.flatMap { it.getPackageIds() }.toSet()
    }
}
