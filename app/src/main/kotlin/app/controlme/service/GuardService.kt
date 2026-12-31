package app.controlme.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import app.controlme.R
import app.controlme.catalog
import app.controlme.core.Core
import app.controlme.core.Effect
import app.controlme.core.Event
import app.controlme.core.Feed
import app.controlme.core.Feeds
import app.controlme.core.Group
import app.controlme.core.GuardPatterns
import app.controlme.core.Page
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

/**
 * Sees which app is in front and sends it to the engine. Sends a tick every 30 seconds while the
 * screen is on. Spots guarded Settings and store pages.
 */
class GuardService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ticker: Job? = null
    private var keyboards: Set<String> = emptySet()
    private var lastGuardCheck = 0L
    private var lastPage: Page? = null
    private var lastPageAt = 0L
    private var feeds: ScreenWatcher? = null
    private var lastToastAt = 0L

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { engine.send { Event.ScreenOff(it) }; feeds?.leave(); stopTicker() }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    startTicker()
                    rootInActiveWindow?.packageName?.toString()?.takeIf { it !in WindowMapper.overlays }
                        ?.let { pkg -> engine.send { Event.Foreground(pkg, it) } }
                }
            }
        }
    }

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val pkg = i.data?.schemeSpecificPart ?: return
            catalog.forget(pkg)
            engine.refreshEnv()
            if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            when (i.action) {
                Intent.ACTION_PACKAGE_ADDED -> {
                    val launchable = packageManager.getLaunchIntentForPackage(pkg) != null
                    engine.send { Event.PackageAdded(pkg, it, launchable) }
                }
                Intent.ACTION_PACKAGE_REMOVED -> engine.send { Event.PackageRemoved(pkg, it) }
            }
        }
    }

    override fun onServiceConnected() {
        instance = this
        keyboards = catalog.keyboards()
        engine.refreshEnv()
        engine.send { Event.ServiceStarted(it) }
        feeds?.stop()
        feeds = ScreenWatcher(this, SavedTimerPosition(this)) { f ->
            engine.send { Event.FeedSeen(f?.feed, it, f?.isStory == true, f?.sentByDm == true) }
        }
        // These are system broadcasts; the system can send them to a receiver that isn't exported.
        ContextCompat.registerReceiver(this, screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(this, packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addDataScheme("package")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        if (getSystemService(PowerManager::class.java).isInteractive) startTicker()
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                engine.send { Event.Tick(it) }
                delay(TICK_MS)
            }
        }
    }

    private fun stopTicker() { ticker?.cancel(); ticker = null }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        watchFeeds(e)
        val pkg = e.packageName?.toString() ?: return
        WindowMapper.foreground(e.eventType, pkg, e.className?.toString(), keyboards)?.let { p ->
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
        val banned = state.rules.appsTreatedAs(Group.Banned).associateBy(catalog::label)
        val newApps = Core.appsInGrace(state, now).map(catalog::label).toSet()
        val page = GuardPatterns.classify(pkg, textsIn(root), getString(R.string.app_name), banned, newApps) ?: return
        if (page == lastPage && now - lastPageAt < 3_000) return
        lastPage = page
        lastPageAt = now
        engine.send { Event.GuardedPage(page, it) }
    }

    /** The words on screen, from the first [MAX_NODES] parts of it. */
    private fun textsIn(root: AccessibilityNodeInfo): List<String> {
        fun parts(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
            yield(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { yieldAll(parts(it)) }
        }
        return parts(root).take(MAX_NODES).flatMap { sequenceOf(it.text, it.contentDescription) }
            .mapNotNull { it?.toString()?.takeIf(String::isNotBlank) }.toList()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        feeds?.stop()
        runCatching { unregisterReceiver(screen) }
        runCatching { unregisterReceiver(packages) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TICK_MS = 30_000L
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
