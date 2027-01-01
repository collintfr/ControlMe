package app.controlme

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import app.controlme.core.BarNode
import app.controlme.core.BarReading
import app.controlme.core.Browsers
import app.controlme.core.SiteCategory
import app.controlme.engine.SiteLists
import app.controlme.service.SiteWatcher
import app.controlme.service.toBarNode
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** How ControlMe reads address bars and stores lists of websites. Rules are tested in :core. */
@RunWith(RobolectricTestRunner::class)
class SitesTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<ControlMeApp>()

    private fun read(id: String, text: String? = null, description: String? = null, focused: Boolean = false): BarReading? {
        val node = AccessibilityNodeInfo().apply {
            viewIdResourceName = id
            this.text = text
            contentDescription = description
            isFocused = focused
        }
        return Browsers.read(listOf(node.toBarNode()))
    }

    @Test fun addressBarsBecomeWebsites() {
        assertEquals(BarReading.Page("old.reddit.com"), read("com.android.chrome:id/url_bar", "old.reddit.com/r/all"))
        assertEquals(BarReading.Page(null), read("com.android.chrome:id/url_bar", "Search or type web address"))
        assertEquals(BarReading.Typing, read("com.android.chrome:id/url_bar", "reddit.com", focused = true))
        assertEquals(BarReading.Page("m.example.org"), read("com.sec.android.app.sbrowser:id/location_bar_edit_text", "https://m.example.org/a"))
        assertEquals(BarReading.Page("www.reddit.com"), read("org.mozilla.firefox:id/mozac_browser_toolbar_url_view", "https://www.reddit.com/"))
        // Firefox 152 and newer.
        assertEquals(BarReading.Page("reddit.com"), read("ADDRESSBAR_URL_BOX", description = "Reddit. The heart of the internet reddit.com. Search or enter address"))
        assertEquals(BarReading.Typing, read("ADDRESSBAR_SEARCH_BOX", "red"))
    }

    @Test fun firefoxsHomeScreenIsNotAPage() {
        fun node(id: String? = null, cls: String = "android.view.View", visible: Boolean = true, vararg children: AccessibilityNodeInfo) =
            AccessibilityNodeInfo().apply {
                viewIdResourceName = id
                className = cls
                isVisibleToUser = visible
                children.forEach { shadowOf(this).addChild(it) }
            }
        val page = "android.webkit.WebView"
        // A busy home screen has hundreds of parts. The hidden page belongs to another tab.
        val stories = Array(400) { node() }
        val home = SiteWatcher.lookAround(node(children = arrayOf(node(cls = page, visible = false), node(Browsers.FIREFOX_HOME, children = stories))))
        assertEquals(false, home.showsPage)
        assertEquals(BarReading.Page(null), Browsers.read(home.nodes))
        val web = SiteWatcher.lookAround(node(children = arrayOf(node(cls = page))))
        assertEquals(true, web.showsPage)
        assertEquals(emptyList<BarNode>(), web.nodes)
        assertEquals(true, SiteWatcher.lookAround(node(children = stories)).showsPage)
    }

    @Test fun theCoverLeavesTheAddressBarAndKeyboardFree() {
        val window = Rect(0, 0, 1080, 2400)
        val keyboard = Rect(0, 1500, 1080, 2400)
        assertEquals(Rect(0, 250, 1080, 2400), SiteWatcher.pageArea(window, Rect(100, 100, 900, 250), null))
        assertEquals(Rect(0, 250, 1080, 1500), SiteWatcher.pageArea(window, Rect(100, 100, 900, 250), keyboard))
        assertEquals(Rect(0, 0, 1080, 2150), SiteWatcher.pageArea(window, Rect(100, 2150, 900, 2300), null))
        assertEquals(Rect(0, 0, 1080, 1350), SiteWatcher.pageArea(window, Rect(100, 1350, 900, 1500), keyboard))
        assertEquals(window, SiteWatcher.pageArea(window, null, null))
    }

    @Test fun theListsThatShipWithTheAppWork() = runBlocking {
        val lists = SiteLists(ctx)
        assertEquals(emptySet<SiteCategory>(), lists.categoriesOf("reddit.com"))
        lists.load(SiteCategory.entries.toSet())
        for (site in listOf("old.reddit.com", "www.instagram.com", "tiktok.com", "x.com")) assertEquals(setOf(SiteCategory.Social), lists.categoriesOf(site))
        assertEquals(setOf(SiteCategory.Adult), lists.categoriesOf("www.pornhub.com"))
        assertEquals(setOf(SiteCategory.Gambling), lists.categoriesOf("bet365.com"))
        for (site in listOf("en.wikipedia.org", "google.com", "github.com")) assertEquals(emptySet<SiteCategory>(), lists.categoriesOf(site))
        lists.load(emptySet())
        assertEquals(emptySet<SiteCategory>(), lists.categoriesOf("reddit.com"))
    }

    @Test fun aNewListReplacesTheOldOneUnlessItLooksBroken() = runBlocking {
        val social = setOf(SiteCategory.Social)
        var body = "# only a note"
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    if (request.url.encodedPath == "/social-onlydomains.txt") MockResponse.Builder().body(body).build() else MockResponse.Builder().code(404).build()
            }
            server.start()
            val lists = SiteLists(ctx, server.url("").toString().trimEnd('/'))
            lists.load(social)
            assertEquals(false, lists.refresh(social))
            assertEquals(false, lists.refresh(setOf(SiteCategory.Adult)))
            assertEquals(social, lists.categoriesOf("reddit.com"))

            body = (1..9000).joinToString("\n") { "new$it.example" }
            assertEquals(true, lists.refresh(social))
            assertEquals(social, lists.categoriesOf("new7.example"))
            assertEquals(emptySet<SiteCategory>(), lists.categoriesOf("reddit.com"))
        }
        // The new list is saved.
        val later = SiteLists(ctx).apply { load(social) }
        assertEquals(social, later.categoriesOf("new7.example"))
    }
}
