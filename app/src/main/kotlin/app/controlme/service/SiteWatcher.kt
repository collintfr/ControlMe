package app.controlme.service

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import app.controlme.catalog
import app.controlme.core.BarMemory
import app.controlme.core.BarNode
import app.controlme.core.Browsers
import app.controlme.core.Cover
import app.controlme.core.Event
import app.controlme.core.Sites
import app.controlme.engine
import app.controlme.siteLists
import app.controlme.work.SiteListWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reads the address bar while a browser is in front, and only if you have rules for websites. Tells the core which
 * website is open, and covers the page when the core says so. It never touches the network, so your VPN keeps working.
 */
class SiteWatcher(private val service: GuardService, private val scope: CoroutineScope) {
    private val engine = service.engine
    private val cover = Shield(service)
    private var browsers: Set<String> = emptySet()
    private var browser: String? = null
    private var openedAt = 0L
    private var toldUnreadable = false
    private val memory = mutableMapOf<String, BarMemory>()
    /** Where each browser's address bar was, and in what window. The cover leaves that space free even if the bar is hidden. */
    private val barPlace = mutableMapOf<String, Pair<Rect, Rect>>()
    private var sent: Pair<String, String?>? = null
    private var soon: Job? = null
    private var waiting: Job? = null
    private var following: Job? = null

    fun start() {
        // The core knows which app is in front, even when it opened inside another app.
        scope.launch {
            engine.state.map { s -> s.session?.onScreen.takeIf { Sites.watching(s.rules) } }.distinctUntilChanged().collect(::inFront)
        }
        scope.launch {
            engine.state.map { Sites.wanted(it.rules) }.distinctUntilChanged().collect { wanted ->
                service.siteLists.load(wanted)
                runCatching { SiteListWorker.schedule(service, wanted) }
                read(again = true)
            }
        }
    }

    /** Your browsers may have changed. */
    suspend fun refreshBrowsers() {
        browsers = withContext(Dispatchers.IO) { service.catalog.browsers() }
        val s = engine.state.value
        if (browser == null && Sites.watching(s.rules)) inFront(s.session?.onScreen)
    }

    private fun inFront(pkg: String?) {
        stop()
        if (pkg == null || pkg !in browsers) return
        browser = pkg
        openedAt = System.currentTimeMillis()
        toldUnreadable = false
        memory[pkg] = memory[pkg]?.cameBack() ?: BarMemory()
        read(again = true)
        waiting = scope.launch { delay(GIVE_UP_MS); read() }
    }

    fun stop() {
        browser = null
        sent = null
        soon?.cancel()
        waiting?.cancel()
        cover.hide()
    }

    /** Something changed in [pkg]. Null means any window. Pages change many times a second, so this waits a moment. */
    fun changed(pkg: String?) {
        if (browser == null || (pkg != null && pkg != browser) || soon?.isActive == true) return
        soon = scope.launch { delay(READ_GAP_MS); read() }
    }

    /** Looks at the address bar now. [again] tells the core even if the website is the same. */
    fun read(again: Boolean = false) {
        val b = browser ?: return
        val window = windowOf(b) ?: return
        val root = window.root ?: return
        val bar = findBar(b, root)
        val nodes = bar.map { it.toBarNode() }
        val screen = if (Browsers.needsScreen(nodes)) lookAround(root) else null
        val m = (memory[b] ?: BarMemory()).look(window.id, nodes + screen?.nodes.orEmpty(), showsPage = screen?.showsPage ?: true)
        memory[b] = m
        if (m.lookAgain) scope.launch { delay(READ_GAP_MS); read() }
        if (cover.up) cover.move(pageArea(b, window, bar.firstOrNull()), hasBar = bar.any { it.isVisibleToUser })
        if (!m.foundBar && !m.known && !toldUnreadable && System.currentTimeMillis() - openedAt >= GIVE_UP_MS) {
            toldUnreadable = true
            engine.send { Event.BrowserUnreadable(b, it) }
        }
        // While you type, wait until the page opens.
        if (!m.sure || (m.typing && !again)) return
        val now = b to m.host
        if (!again && now == sent) return
        sent = now
        engine.send { Event.SiteSeen(b, now.second, now.second?.let(service.siteLists::categoriesOf).orEmpty(), it) }
    }

    /** Covers the page, but not the address bar, so you can go somewhere else. */
    fun cover(c: Cover) {
        val b = browser ?: return
        val window = windowOf(b) ?: return
        val bar = window.root?.let { findBar(b, it) }.orEmpty()
        if (!cover.show(c, b, pageArea(b, window, bar.firstOrNull()), hasBar = bar.any { it.isVisibleToUser })) return
        if (following?.isActive != true) following = scope.launch {
            while (cover.up) { delay(FOLLOW_MS); read(again = true) }
        }
    }

    fun allow() = cover.hide()

    private fun windowOf(pkg: String): AccessibilityWindowInfo? = service.windows.firstOrNull {
        it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode && it.root?.packageName?.toString() == pkg
    }

    private fun findBar(pkg: String, root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        for (id in Browsers.barIds(pkg)) root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").takeIf { it.isNotEmpty() }?.let { return it }
        // New Firefox versions name the parts of their toolbar in a way Android can't search for.
        return root.findAccessibilityNodeInfosByViewId("$pkg:id/${Browsers.FIREFOX_TOOLBAR}")
            .flatMap { it.parts().take(MAX_BAR_PARTS).filter { n -> n.viewIdResourceName in Browsers.firefoxTags } }
    }

    private fun pageArea(pkg: String, window: AccessibilityWindowInfo, bar: AccessibilityNodeInfo?): Rect {
        val keyboard = service.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.let { Rect().apply(it::getBoundsInScreen) }
        val all = Rect().apply(window::getBoundsInScreen)
        val seen = bar?.takeIf { it.isVisibleToUser }?.let { Rect().apply(it::getBoundsInScreen) }
        // The keyboard can push the bar up, so that isn't its usual place.
        if (seen != null && !seen.isEmpty && keyboard == null) barPlace[pkg] = all to seen
        return pageArea(all, seen ?: barPlace[pkg]?.takeIf { it.first == all }?.second, keyboard)
    }

    companion object {
        private const val READ_GAP_MS = 300L
        private const val FOLLOW_MS = 700L
        private const val GIVE_UP_MS = 10_000L
        private const val MAX_BAR_PARTS = 80
        private const val MAX_SCREEN_PARTS = 300
        /** Browsers use this name for the page, whatever engine they run. */
        private const val WEB_PAGE = "android.webkit.WebView"

        /** What's on a browser's screen. [nodes] holds the parts that Android can't search for, like Firefox's home screen. */
        class Screen(val showsPage: Boolean, val nodes: List<BarNode>)

        /** Looks through the screen for a web page, or for the browser's own home screen. */
        fun lookAround(root: AccessibilityNodeInfo): Screen {
            // Skip what's hidden, like the pages of your other tabs.
            val parts = root.parts { it.isVisibleToUser }.take(MAX_SCREEN_PARTS).toList()
            if (parts.any { it.className == WEB_PAGE }) return Screen(true, emptyList())
            val home = parts.filter { it.viewIdResourceName == Browsers.FIREFOX_HOME }.map { it.toBarNode() }
            // With this many parts, a page could still be further down.
            return Screen(home.isEmpty() && parts.size == MAX_SCREEN_PARTS, home)
        }

        /** The page: the part of [window] on the bigger side of [bar], and above the [keyboard]. */
        fun pageArea(window: Rect, bar: Rect?, keyboard: Rect?): Rect {
            val page = Rect(window)
            if (keyboard != null && keyboard.top in window.top + 1 until window.bottom) page.bottom = keyboard.top
            if (bar == null || bar.isEmpty || !Rect.intersects(page, bar)) return page
            if (bar.top - page.top > page.bottom - bar.bottom) page.bottom = bar.top else page.top = bar.bottom
            return page
        }
    }
}

/** This part of the screen and everything in it. Leaves out the parts inside it that [keep] says no to. */
fun AccessibilityNodeInfo.parts(keep: (AccessibilityNodeInfo) -> Boolean = { true }): Sequence<AccessibilityNodeInfo> = sequence {
    yield(this@parts)
    for (i in 0 until childCount) getChild(i)?.takeIf(keep)?.let { yieldAll(it.parts(keep)) }
}

fun AccessibilityNodeInfo.toBarNode() =
    BarNode(viewIdResourceName.orEmpty().substringAfterLast('/'), text?.toString(), contentDescription?.toString(), isFocused)
