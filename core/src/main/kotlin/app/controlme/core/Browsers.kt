package app.controlme.core

import java.net.IDN

/** Part of a browser's screen that could hold the address. The shell reads these from Android. */
data class BarNode(
    /** Its name in the browser's code, without the package, like "url_bar". */
    val id: String,
    val text: String?,
    val description: String? = null,
    /** You're typing in it. */
    val focused: Boolean = false,
)

/** What the address bar says. */
sealed interface BarReading {
    /** A page is open. [host] is null for pages that aren't websites, like a new tab. */
    data class Page(val host: String?) : BarReading
    /** You're typing. The text isn't a page yet. */
    data object Typing : BarReading
}

/**
 * Finds the website in a browser's address bar. ControlMe keeps only the site's name, never the full address.
 * Browsers name their address bars differently, so all the names live here, in one table. Most come from
 * Bitwarden's public list of browsers. A browser update can change a name.
 */
object Browsers {
    /** Firefox 152 and newer. The address is in the description, and the tag has no package in front. */
    const val FIREFOX_BOX = "ADDRESSBAR_URL_BOX"
    private const val FIREFOX_TYPING = "ADDRESSBAR_SEARCH_BOX"
    /** The part of Firefox's screen that holds [FIREFOX_BOX]. */
    const val FIREFOX_TOOLBAR = "composable_toolbar"
    val firefoxTags = setOf(FIREFOX_BOX, FIREFOX_TYPING)

    /** Names that many browsers share. ControlMe tries these in browsers that aren't in [own]. */
    private val common = listOf("url_bar", "mozac_browser_toolbar_url_view", "url_bar_title", "location_bar_edit_text", "url_field", "omnibarTextInput")

    /** Browsers that use a different name. */
    private val own = mapOf(
        "com.sec.android.app.sbrowser" to listOf("location_bar_edit_text"),
        "com.sec.android.app.sbrowser.beta" to listOf("location_bar_edit_text"),
        "com.duckduckgo.mobile.android" to listOf("omnibarTextInput"),
        "com.opera.browser" to listOf("url_field"),
        "com.opera.browser.beta" to listOf("url_field"),
        "com.opera.mini.native" to listOf("url_field"),
        "com.opera.mini.native.beta" to listOf("url_field"),
        "com.opera.gx" to listOf("addressbarEdit"),
        "com.opera.touch" to listOf("addressbarEdit"),
        "com.amazon.cloud9" to listOf("url"),
        "com.android.browser" to listOf("url"),
        "com.qflair.browserq" to listOf("url"),
        "com.avast.android.secure.browser" to listOf("editor"),
        "com.avg.android.secure.browser" to listOf("editor"),
        "com.stoutner.privacybrowser.free" to listOf("url_edittext"),
        "com.stoutner.privacybrowser.standard" to listOf("url_edittext"),
        "com.yandex.browser" to listOf("bro_omnibar_address_title_text", "bro_omnibox_collapsed_title"),
        "com.ghostery.android.ghostery" to listOf("search_field", "mozac_browser_toolbar_url_view"),
        "mark.via.gp" to listOf("as"),
        "mark.via" to listOf("am", "an"),
    )

    /** The names of [browser]'s address bar, most likely first. */
    fun barIds(browser: String): List<String> = own[browser] ?: common

    /**
     * Works out what the address bar says. Null if [nodes] has no address bar, like when you scroll down a page.
     * [ownScreen] means there's no page either: the browser shows its own screen, like a new tab or your list of tabs.
     */
    fun read(nodes: List<BarNode>, ownScreen: Boolean = false): BarReading? {
        if (nodes.isEmpty() && ownScreen) return BarReading.Page(null)
        if (nodes.any { it.id == FIREFOX_TYPING || (it.focused && it.id != FIREFOX_BOX) }) return BarReading.Typing
        val bar = nodes.firstOrNull() ?: return null
        val address = if (bar.id == FIREFOX_BOX) addressInDescription(bar.description.orEmpty()) else bar.text ?: bar.description
        return BarReading.Page(address?.let(::hostOf))
    }

    /** Firefox describes its bar as "Page title example.com/page. Search or enter address". The title can hold anything, so read from the end. */
    private fun addressInDescription(d: String): String = d.substringBeforeLast(". ").trimEnd('.', ' ').substringAfterLast(' ')

    private val scheme = Regex("^([a-z][a-z0-9+.-]*):(?!\\d)")
    private val label = Regex("[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?")

    /** The site's name in an address: "https://old.reddit.com/r/all" -> "old.reddit.com". Null if [text] isn't a website's address. */
    fun hostOf(text: String): String? {
        val plain = text.filterNot { it in '\u200b'..'\u200f' || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }.trim()
        val found = scheme.find(plain.lowercase())
        val rest = when (found?.groupValues?.get(1)) {
            null -> plain
            "http", "https" -> plain.substring(found.value.length).removePrefix("//")
            else -> return null
        }
        val name = rest.takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@').substringBefore(':').trimEnd('.')
        if (name.any(Char::isWhitespace)) return null
        val ascii = runCatching { IDN.toASCII(name, IDN.ALLOW_UNASSIGNED) }.getOrNull()?.lowercase() ?: return null
        val labels = ascii.split('.')
        return ascii.takeIf { it.length <= 253 && labels.size >= 2 && labels.all { l -> l.length <= 63 && label.matches(l) } }
    }
}
