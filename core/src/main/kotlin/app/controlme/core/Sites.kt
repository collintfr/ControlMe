package app.controlme.core

import kotlinx.serialization.Serializable

/** Kinds of websites you can set rules for all at once. The lists come from HaGeZi's DNS blocklists. */
@Serializable
enum class SiteCategory {
    Adult, Social, Gambling;

    val key: String get() = Sites.CATEGORY + name.lowercase()
}

/** The website on screen, if it has rules. Its time is counted up to [countedUntil]. */
@Serializable
data class SiteSession(
    val browser: String,
    val host: String,
    /** The rules that cover it: the site's own, and its categories'. */
    val keys: Set<String>,
    val startedAt: Long,
    val countedUntil: Long,
    val lastReminderAt: Long? = null,
)

@Serializable
data class LastSite(val keys: Set<String>, val leftAt: Long)

/** Whether ControlMe can read a browser's address bar. */
@Serializable
data class BrowserCheck(val lastReadAt: Long? = null, val lastFailedAt: Long? = null, val toldOn: Int? = null) {
    /** True or false once ControlMe has tried. Null before that. */
    val works: Boolean? get() = when {
        lastFailedAt != null && lastFailedAt - (lastReadAt ?: 0L) > Sites.STALE_READ_MS -> false
        lastReadAt != null -> true
        else -> null
    }
}

/**
 * Rules for websites. A site is stored like an app, with a key like "site:reddit.com" or "sites:adult", so it can use
 * the same rules and groups. Its time also counts on the browser, so it never adds to your daily total by itself.
 */
object Sites {
    const val SITE = "site:"
    const val CATEGORY = "sites:"
    /** If ControlMe read a browser this recently, a hidden address bar doesn't mean something broke. */
    const val STALE_READ_MS = 24 * Time.HOUR

    fun isSite(key: String): Boolean = key.startsWith(SITE) || key.startsWith(CATEGORY)
    fun category(key: String): SiteCategory? = SiteCategory.entries.firstOrNull { it.key == key }

    /** The key for a site you typed in, like "https://www.reddit.com/". Null if it isn't a website. */
    fun keyFor(typed: String): String? = Browsers.hostOf(typed)?.let { SITE + plain(it) }

    /** Leaves out "www." and the like, so rules cover the whole site. */
    private fun plain(host: String): String =
        listOf("www.", "m.", "mobile.").firstOrNull { host.startsWith(it) && host.count { c -> c == '.' } >= 2 }?.let(host::removePrefix) ?: host

    /** "a.b.com" -> "a.b.com", "b.com". Rules for a site cover everything under it. */
    fun parents(host: String): List<String> {
        val labels = host.split('.')
        return (0..labels.size - 2).map { labels.drop(it).joinToString(".") }
    }

    fun covers(site: String, host: String): Boolean = host == site || host.endsWith(".$site")

    private fun hasRules(r: Rules, key: String) = key in r.apps || r.groupOf(key) != null

    /** Every site and category you've set up, on its own or in a group. */
    fun all(r: Rules): Set<String> = (r.apps.keys + r.groups.values.flatMap { it.apps }).filterTo(mutableSetOf(), ::isSite)

    /** True if ControlMe needs to read address bars. Reading costs battery, so it stops when nothing uses it. */
    fun watching(r: Rules): Boolean = all(r).isNotEmpty()

    /** The categories whose lists ControlMe needs. */
    fun wanted(r: Rules): Set<SiteCategory> = SiteCategory.entries.filterTo(mutableSetOf()) { hasRules(r, it.key) }

    /** The rules that cover [host], which is on the lists for [categories]. */
    fun keysOf(r: Rules, host: String, categories: Set<SiteCategory>): Set<String> {
        val own = parents(host).map { SITE + it }
        val listed = categories.filter { c -> r.siteExceptions[c].orEmpty().none { covers(it, host) } }.map { it.key }
        return (own + listed).filterTo(mutableSetOf()) { hasRules(r, it) }
    }

    /** Any override or finished wait that opens [host]. */
    private fun opened(host: String, key: (String) -> Boolean) = parents(host).any { key(SITE + it) }

    /** What an override for a block on [host] opens. A category's rule only lets this one site through. */
    private fun target(rule: String, host: String) = if (rule.startsWith(SITE)) rule else SITE + plain(host)

    /** Decides if [host] can open. Its own rules and its categories' rules all apply, and the strictest wins. */
    fun check(env: Env, s: State, host: String, keys: Set<String>, at: Long, isNew: (String) -> Boolean): Pair<Verdict, String>? {
        if (Emergency.isOn(s, at) || opened(host) { Gate.hasGrant(s, GrantTarget.App(it), at) }) return null
        val passed = opened(host) { k -> s.breatherPass[k]?.let { at <= it } == true }
        val found = keys.map { Gate.own(env, s, it, at, isNew(it)) to it }
        val again = { (v, key): Pair<Verdict, String> -> Gate.opensAgainAt(env, s, key, (v as Verdict.Block).reason, at) ?: Long.MAX_VALUE }
        return found.filter { it.first is Verdict.Block }.maxByOrNull(again)
            ?: found.filter { it.first is Verdict.Breather && !passed }.maxByOrNull { (it.first as Verdict.Breather).seconds }
    }

    /** Works out what to do about the website in [e]. */
    fun seen(env: Env, s0: State, e: Event.SiteSeen): Decision {
        // The browser isn't in front, or it's blocked itself.
        if (s0.session?.let { it.pkg == e.browser || it.helper == e.browser } != true) return Decision(s0)
        val s = s0.copy(browsers = s0.browsers + (e.browser to BrowserCheck(lastReadAt = e.at)))
        val host = e.host
        val keys = host?.let { keysOf(s.rules, it, e.categories) }.orEmpty()
        val cur = s.site?.takeIf { it.browser == e.browser && it.keys == keys }
        if (host == null || keys.isEmpty()) return Decision(leave(s, e.at), listOf(Effect.AllowSite))
        fun isNew(key: String) = key !in s.site?.keys.orEmpty() &&
            s.lastSite?.let { key in it.keys && e.at - it.leftAt <= Core.GRACE_MS } != true
        decide(env, s, host, keys, e.at, ::isNew)?.let { return Decision(leave(s, e.at), listOf(it)) }
        val day = Time.day(e.at, env.zone)
        val new = if (Emergency.isOn(s, e.at)) emptyList() else keys.filter(::isNew)
        val left = if (cur == null) leave(s, e.at) else s
        return Decision(
            left.copy(
                site = cur?.copy(host = host) ?: SiteSession(e.browser, host, keys, e.at, e.at),
                opens = new.fold(left) { acc, k -> acc.copy(opens = Usage.addOpen(acc, day, k)) }.opens,
                breatherPass = left.breatherPass - parents(host).map { SITE + it }.toSet(),
            ),
            listOf(Effect.AllowSite),
        )
    }

    /** The cover for [host], or null if it can stay open. */
    private fun decide(env: Env, s: State, host: String, keys: Set<String>, at: Long, isNew: (String) -> Boolean): Effect? {
        val (verdict, rule) = check(env, s, host, keys, at, isNew) ?: return null
        val target = target(rule, host)
        return when (verdict) {
            is Verdict.Block -> Core.blockEffect(env, s, rule, verdict.reason, at).copy(pkg = target, rule = rule)
            is Verdict.Breather -> Effect.Breather(target, verdict.seconds, Usage.opens(s, Time.day(at, env.zone), rule))
            Verdict.Allow -> null
        }
    }

    /** Checks the open website again as time passes. */
    fun tick(env: Env, s: State, at: Long): Decision {
        val cur = s.site ?: return Decision(s)
        decide(env, s, cur.host, cur.keys, at) { false }?.let { return Decision(s.copy(site = null, lastSite = null), listOf(it)) }
        if (Emergency.isOn(s, at)) return Decision(s)
        val due = cur.keys.mapNotNull { k -> s.rules.effective(k).takeIf { it.group == Group.Controlled }?.breakReminderMin?.let { k to it } }.minByOrNull { it.second }
        if (due == null || due.second <= 0 || at - (cur.lastReminderAt ?: cur.startedAt) < due.second * Time.MINUTE) return Decision(s)
        return Decision(
            s.copy(site = cur.copy(lastReminderAt = at)),
            listOf(Effect.BreakReminder(due.first, ((at - cur.startedAt) / Time.MINUTE).toInt())),
        )
    }

    private fun leave(s: State, at: Long): State = s.site?.let { s.copy(site = null, lastSite = LastSite(it.keys, at)) } ?: s

    /** Ends the website's session if its browser isn't in use any more. */
    fun settle(s: State, at: Long): State {
        val site = s.site ?: return s
        return if (s.session?.let { it.pkg == site.browser || it.helper == site.browser } == true) s else leave(s, at)
    }

    /** ControlMe couldn't read [browser]'s address bar. Tells you at most once a day. */
    fun unreadable(env: Env, s: State, browser: String, at: Long): Decision {
        if (!watching(s.rules) || Emergency.isOn(s, at)) return Decision(s)
        val old = s.browsers[browser] ?: BrowserCheck()
        val now = old.copy(lastFailedAt = at)
        val day = Time.day(at, env.zone)
        val tell = now.works == false && old.toldOn != day
        return Decision(
            s.copy(browsers = s.browsers + (browser to if (tell) now.copy(toldOn = day) else now)),
            if (tell) listOf(Effect.CantReadBrowser(browser)) else emptyList(),
        )
    }

    // How website time is stored. Each entry says which app's time it was part of, and which rules it counts for.
    // That way a group with a browser and a website, or a site and its category, counts the same minute only once.

    private fun entry(pkg: String, keys: Set<String>) = (listOf(pkg) + keys.sorted()).joinToString("|")

    /** Counts time on the open website up to [at]. Call it before the app's own time is counted. */
    fun count(s: State, at: Long, env: Env): State {
        val app = s.session ?: return s
        val cur = s.site?.takeIf { at > it.countedUntil } ?: return s
        val counted = s.copy(site = cur.copy(countedUntil = at))
        if (at - cur.countedUntil > Core.MAX_GAP_MS) return counted
        val split = Emergency.split(s, cur.countedUntil, at)
        return counted.copy(
            siteUse = Usage.add(s.siteUse, entry(app.pkg, cur.keys), split, at, env.zone),
            emergencyUsage = cur.keys.fold(s.emergencyUsage) { u, k -> Usage.add(u, k, cur.countedUntil, split, env.zone) },
        )
    }

    /** Time in one day for one site or category. */
    fun usedMs(day: Map<String, Long>, key: String): Long = day.entries.filter { key in it.key.split('|').drop(1) }.sumOf { it.value }

    /** The sites and categories in one day's record. */
    fun keysIn(day: Map<String, Long>): Set<String> = day.keys.flatMapTo(mutableSetOf()) { it.split('|').drop(1) }

    /** Time in [keys], which can mix apps and sites. A minute on a site in one of the apps counts once. */
    fun together(apps: Map<String, Long>, sites: Map<String, Long>, keys: Set<String>): Long {
        val inApps = keys.filterNot(::isSite).sumOf { apps[it] ?: 0L }
        val onSites = sites.entries.filter { (entry, _) ->
            val parts = entry.split('|')
            parts[0] !in keys && parts.drop(1).any { it in keys }
        }.sumOf { it.value }
        return inApps + onSites
    }
}
