package app.controlme.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.util.LruCache
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import app.controlme.R
import app.controlme.catalog
import app.controlme.core.Core
import app.controlme.core.Cover
import app.controlme.core.Effect
import app.controlme.core.Event
import app.controlme.core.Feed
import app.controlme.core.Feeds
import app.controlme.core.Group
import app.controlme.core.GuardPatterns
import app.controlme.core.Page
import app.controlme.core.Sites
import app.controlme.engine
import com.scrolless.app.FeedOnScreen
import com.scrolless.app.ScreenWatcher
import com.scrolless.app.TimerReading
import com.scrolless.app.ui.overlay.TimerPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sees which app is in front and sends it to the engine. Sends a tick every 30 seconds while the
 * screen is on. Spots guarded Settings and store pages.
 */
class GuardService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ticker: Job? = null
    private var keyboards: Set<String> = emptySet()
    @Volatile private var launchers: Set<String> = emptySet()
    /** Each window's app. Asking a busy app takes seconds and freezes the shield, so ask once per window. */
    private val windowApps = LruCache<Int, String>(64)
    private var lastGuardCheck = 0L
    private var lastPage: Page? = null
    private var lastPageAt = 0L
    private var feeds: ScreenWatcher? = null
    private var lastToastAt = 0L
    private val shield by lazy { Shield(this) }
    private val sites by lazy { SiteWatcher(this, scope) }
    private var settling: Job? = null
    private var watchingShield: Job? = null

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { engine.send { Event.ScreenOff(it) }; feeds?.leave(); stopTicker(); shield.hide() }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    refreshApps()
                    startTicker()
                    look()
                }
                // Notice it right away, before the phone can restart.
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> look()
            }
        }
    }

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val pkg = i.data?.schemeSpecificPart ?: return
            catalog.forget(pkg)
            val replacing = i.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            // Work out if it's a system app first, so ControlMe never offers to sort one.
            refreshApps {
                if (replacing) return@refreshApps
                when (i.action) {
                    Intent.ACTION_PACKAGE_ADDED -> {
                        val launchable = packageManager.getLaunchIntentForPackage(pkg) != null
                        engine.send { Event.PackageAdded(pkg, it, launchable) }
                    }
                    Intent.ACTION_PACKAGE_REMOVED -> engine.send { Event.PackageRemoved(pkg, it) }
                }
            }
        }
    }

    override fun onServiceConnected() {
        instance = this
        keyboards = catalog.keyboards()
        launchers = catalog.launchers()
        refreshApps()
        engine.send { Event.ServiceStarted(it) }
        sites.start()
        feeds?.stop()
        feeds = ScreenWatcher(this, SavedTimerPosition(this)) { f ->
            engine.send { Event.FeedSeen(f?.feed, it, f?.isStory == true, f?.sentByDm == true) }
        }
        // These are system broadcasts; the system can send them to a receiver that isn't exported.
        ContextCompat.registerReceiver(this, screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(this, packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addDataScheme("package")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        if (getSystemService(PowerManager::class.java).isInteractive) startTicker()
    }

    /** Finds your keyboards and system apps again, in the background because it reads every app. [then] runs after. */
    private fun refreshApps(then: () -> Unit = {}) {
        scope.launch {
            keyboards = withContext(Dispatchers.IO) { engine.refreshEnv(); launchers = catalog.launchers(); catalog.keyboards() }
            sites.refreshBrowsers()
            then()
        }
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                look()
                delay(TICK_MS)
            }
        }
    }

    /** The app that's really in front. Events can miss a change, but the list of windows can't. */
    private fun front(): String? {
        // An app behind the lock screen isn't in use.
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return null
        return WindowMapper.front(appWindows(), keyboards)
    }

    private fun appWindows(): List<WindowMapper.AppWindow> = windows
        .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
        .mapNotNull { w -> appOf(w)?.let { WindowMapper.AppWindow(it, w.isActive || w.isFocused) } }

    private fun appOf(w: AccessibilityWindowInfo): String? =
        windowApps[w.id] ?: w.root?.packageName?.toString()?.also { windowApps.put(w.id, it) }

    /** Takes the shield down if you left or the app may open. This is quick, so it can run often. */
    private fun followShield() {
        val apps = appWindows()
        shield.follow(WindowMapper.front(apps, keyboards), engine.state.value.session?.pkg, homeShows = apps.any { it.pkg in launchers })
    }

    /** Tells the core which app is in front, and takes the shield down if it's not needed. */
    private fun look() {
        followShield()
        val front = front()
        engine.send { Event.Tick(it, front) }
        sites.read()
    }

    /** Looks again a moment after windows change. If you swiped back to a blocked app, this catches it. */
    private fun lookSoon() {
        settling?.cancel()
        settling = scope.launch { delay(SETTLE_MS); look() }
    }

    /** Covers a blocked app, or one that makes you wait. Returns false if the shield can't show. */
    fun shield(c: Cover): Boolean {
        if (!shield.isLeaving(c) && !shield.show(c, front())) return false
        if (watchingShield?.isActive != true) watchingShield = scope.launch {
            // Keep looking for a while after it's gone. If you go back to the app, this catches it.
            var left = CHECKS_AFTER
            while (shield.up || left > 0) {
                left = if (shield.up) CHECKS_AFTER else left - 1
                repeat(SHIELD_FOLLOWS) { if (shield.up) followShield(); delay(SHIELD_FOLLOW_MS) }
                look()
            }
        }
        return true
    }

    /** Covers a website, or one that makes you wait. */
    fun coverSite(c: Cover) = sites.cover(c)
    fun allowSite() = sites.allow()
    /** Checks the open website again, like after you earn more time. */
    fun checkSite() = sites.read(again = true)

    private fun stopTicker() { ticker?.cancel(); ticker = null }

    /** If [pkg] is already in front, picks up right where you were. Returns false if it still has to be opened. */
    fun resume(pkg: String): Boolean {
        // Don't wait for the next look. That made Open seem broken.
        val covered = shield.open(pkg)
        val front = front()
        return (front == pkg || (covered && front == null)).also { if (it) look() }
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        watchFeeds(e)
        if (e.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) { if (shield.up) followShield(); lookSoon(); sites.changed(null) }
        val pkg = e.packageName?.toString() ?: return
        sites.changed(pkg)
        WindowMapper.foreground(e.eventType, pkg, e.className?.toString(), keyboards, packageName)?.let { p ->
            engine.send { Event.Foreground(p, it) }
        }
        if (pkg in GuardPatterns.settingsPackages || pkg in GuardPatterns.installerPackages || pkg in GuardPatterns.storePackages) {
            checkGuarded(pkg)
        }
    }

    private fun watchFeeds(e: AccessibilityEvent) {
        val watcher = feeds ?: return
        val feed = e.packageName?.toString()?.let(Feed::of) ?: watcher.current?.feed
        if (feed != null && !Feeds.watching(engine.state.value.rules, feed)) {
            if (watcher.current != null) watcher.leave()
        } else watcher.onAccessibilityEvent(e)
    }

    /** Closes the feed. If that means going back, a short message says why. */
    fun blockFeed(e: Effect.BlockFeed, title: String, body: String) {
        val wentBack = onFeed(e.feed, e.story, e.message) { block(it, title, body) } ?: return
        val at = System.currentTimeMillis()
        if (wentBack && at - lastToastAt > TOAST_GAP_MS) {
            lastToastAt = at
            Toast.makeText(this, "$title $body", Toast.LENGTH_LONG).show()
        }
    }

    fun allowFeed(e: Effect.AllowFeed) {
        val reading = e.timer?.let { t ->
            val length = t.lengthMs
            if (length == null) TimerReading.Today(t.usedMs) else TimerReading.Interval(t.startedAt, t.usedMs, length)
        }
        onFeed(e.feed, e.story, e.message) { allow(it, e.checkInMs, reading) }
    }

    /** Acts on a feed, but only if it's still the one on screen. */
    private fun <T> onFeed(feed: Feed, story: Boolean, message: Boolean, act: ScreenWatcher.(FeedOnScreen) -> T): T? {
        val watcher = feeds ?: return null
        val now = watcher.current?.takeIf { it.feed == feed && it.isStory == story && it.sentByDm == message } ?: return null
        return watcher.act(now)
    }

    private fun checkGuarded(pkg: String) {
        val now = System.currentTimeMillis()
        if (now - lastGuardCheck < 500) return
        lastGuardCheck = now
        val root = rootInActiveWindow ?: return
        val state = engine.state.value
        val banned = state.rules.appsTreatedAs(Group.Banned).filterNot(Sites::isSite).associateBy(catalog::label)
        val newApps = Core.appsInGrace(state, now).map(catalog::label).toSet()
        val page = GuardPatterns.classify(pkg, textsIn(root), getString(R.string.app_name), banned, newApps) ?: return
        if (page == lastPage && now - lastPageAt < 3_000) return
        lastPage = page
        lastPageAt = now
        engine.send { Event.GuardedPage(page, it) }
    }

    /** The words on screen, from the first [MAX_NODES] parts of it. */
    private fun textsIn(root: AccessibilityNodeInfo): List<String> {
        return root.parts().take(MAX_NODES).flatMap { sequenceOf(it.text, it.contentDescription) }
            .mapNotNull { it?.toString()?.takeIf(String::isNotBlank) }.toList()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        feeds?.stop()
        shield.hide()
        sites.stop()
        runCatching { unregisterReceiver(screen) }
        runCatching { unregisterReceiver(packages) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TICK_MS = 30_000L
        private const val SETTLE_MS = 200L
        private const val SHIELD_FOLLOW_MS = 100L
        /** How many times to follow the shield between 2 full looks. */
        private const val SHIELD_FOLLOWS = 7
        private const val CHECKS_AFTER = 8
        private const val TOAST_GAP_MS = 4_000L
        private const val MAX_NODES = 400

        @Volatile
        var instance: GuardService? = null
            private set
    }
}

private val FeedOnScreen.feed get() = Feed.valueOf(app.name)

/** Keeps the floating timer where you dragged it. */
private class SavedTimerPosition(context: Context) : TimerPosition {
    private val prefs = context.getSharedPreferences("feed_timer", Context.MODE_PRIVATE)
    override val x get() = prefs.getInt("x", 0)
    override val y get() = prefs.getInt("y", 100)
    override fun save(x: Int, y: Int) = prefs.edit().putInt("x", x).putInt("y", y).apply()
}
