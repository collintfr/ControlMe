package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

class SiteProps : FunSpec({
    val cfg = PropTestConfig(iterations = 300)
    val env = Gens.env
    val noon = Gens.BASE + 12 * Time.HOUR
    val day = Gens.BASE_DAY
    val label = Arb.string(1..10, Codepoint.az())
    val anyHost = Arb.list(label, 2..4).map { it.joinToString(".") }

    /** The browser is open at noon, and nothing blocks the browser itself. */
    fun browsing(r: Rules) = Core.step(
        env, State(rules = r.copy(lockdown = Lockdown(), dailyTotalMin = null, totalPlan = null, apps = r.apps + (Gens.BROWSER to AppRules(Group.Essential))), setupDoneAt = 0L),
        Event.Foreground(Gens.BROWSER, noon),
    ).state

    test("the same site is found however the address is written") {
        checkAll(cfg, anyHost, Arb.element("", "http://", "https://", "HTTPS://", "https://me@"), Arb.element("", "/", "/r/all?x=1", ":8080/a", "?q=b.c", "#top", ".")) { h, before, after ->
            Browsers.hostOf("$before$h$after") shouldBe h
        }
    }

    test("an address you type becomes one key for the whole site") {
        // A site whose own name starts with "m." would lose that part too.
        checkAll(cfg, anyHost.filterNot { it.startsWith("m.") }, Arb.element("", "www.", "m.", "https://www.", "http://mobile.")) { h, before ->
            Sites.keyFor("$before$h/page") shouldBe Sites.keyFor(h)
        }
        Sites.keyFor("https://www.reddit.com/r/all") shouldBe "site:reddit.com"
        Sites.keyFor("reddit") shouldBe null
    }

    test("text that isn't a website's address is never a site") {
        for (t in listOf("", " ", "reddit", "Search or type web address", "how to cook rice. fast", "about:blank", "chrome://newtab", "file:///a.b", "data:text/html,a.b", "a..b")) {
            Browsers.hostOf(t) shouldBe null
        }
        Browsers.hostOf("bücher.example") shouldBe "xn--bcher-kva.example"
    }

    test("Firefox's description gives the site, whatever the page's title says") {
        checkAll(cfg, anyHost, Arb.string(0..40)) { h, title ->
            fun node(d: String) = listOf(BarNode(Browsers.FIREFOX_BOX, null, d))
            Browsers.read(node("$title $h/page. Search or enter address")) shouldBe BarReading.Page(h)
            Browsers.read(node("evil.com. $title https://$h. Search or enter address")) shouldBe BarReading.Page(h)
        }
        Browsers.read(listOf(BarNode(Browsers.FIREFOX_BOX, null, "Search or enter address"))) shouldBe BarReading.Page(null)
    }

    test("what you type isn't a page until it opens") {
        checkAll(cfg, anyHost) { h ->
            Browsers.read(listOf(BarNode("url_bar", h, focused = true))) shouldBe BarReading.Typing
            Browsers.read(listOf(BarNode("url_bar", h))) shouldBe BarReading.Page(h)
        }
        Browsers.read(emptyList()) shouldBe null
        // A new tab or your list of tabs isn't the last website you had open.
        Browsers.read(emptyList(), ownScreen = true) shouldBe BarReading.Page(null)
    }

    fun bar(h: String?) = listOf(BarNode("url_bar", h ?: "Search or type web address"))

    test("closing a website is never mistaken for having it open") {
        checkAll(cfg, anyHost, Arb.boolean(), Arb.boolean()) { h, newWindow, showsPage ->
            val open = BarMemory().cameBack().look(1, bar(h), true)
            (open.sure to open.host) shouldBe (true to h)
            // You close the browser, or only the tab, and come back. There's no address bar on this screen.
            var m = open.cameBack()
            repeat(BarMemory.LOOKS) {
                m = m.look(if (newWindow) 2 else 1, emptyList(), showsPage = newWindow && showsPage)
                // It must never say the closed website is open, not even for a moment.
                (m.sure && m.host == h) shouldBe false
            }
            (m.sure to m.host) shouldBe (true to null)
        }
    }

    test("Firefox's new tab is never a website, even while you type") {
        val home = BarNode(Browsers.FIREFOX_HOME, null)
        val typing = BarNode("ADDRESSBAR_SEARCH_BOX", "", focused = true)
        checkAll(cfg, anyHost, Arb.boolean(), Arb.boolean()) { h, left, types ->
            val open = BarMemory().look(1, bar(h), true).let { if (left) it.cameBack() else it }
            val m = open.look(1, listOfNotNull(typing.takeIf { types }, home), showsPage = false)
            listOf(m.sure, m.host, m.typing) shouldBe listOf(true, null, false)
            // The same, if Firefox hides the home screen while you type.
            val t = (1..BarMemory.LOOKS).fold(open) { acc, _ -> acc.look(1, listOf(typing), showsPage = false) }
            listOf(t.sure, t.host, t.typing) shouldBe listOf(true, null, false)
            // Typing over a page keeps the page.
            open.look(1, listOf(typing), showsPage = true).host shouldBe h
        }
    }

    test("scrolling the address bar away, or switching apps and back, doesn't hide a website") {
        checkAll(cfg, anyHost, Arb.list(Arb.boolean(), 1..10)) { h, looks ->
            val open = BarMemory().look(1, bar(h), true)
            for (leave in looks) {
                val m = looks.fold(open) { acc, left -> (if (left || leave) acc.cameBack() else acc).look(1, emptyList(), showsPage = true) }
                (m.sure to m.host) shouldBe (true to h)
            }
        }
    }

    test("a browser whose address bar never shows isn't called readable") {
        checkAll(cfg, Arb.list(Arb.boolean(), 1..10)) { pages ->
            pages.fold(BarMemory()) { m, page -> m.look(1, emptyList(), page) }.sure shouldBe false
        }
    }

    test("rules for a site cover everything under it, and nothing else") {
        checkAll(cfg, anyHost, label) { h, sub ->
            val r = Rules(apps = mapOf("site:$h" to AppRules(Group.Banned)))
            Sites.keysOf(r, h, emptySet()) shouldBe setOf("site:$h")
            Sites.keysOf(r, "$sub.$h", emptySet()) shouldBe setOf("site:$h")
            Sites.keysOf(r, "$sub$h", emptySet()).shouldBeEmpty()
            Sites.keysOf(r, h.substringAfter('.'), emptySet()).shouldBeEmpty()
        }
    }

    test("a list finds exactly its own sites and everything under them") {
        checkAll(cfg, Arb.set(anyHost, 0..40), anyHost, label) { on, other, sub ->
            val list = SiteList.parse((listOf("# a note", "") + on).asSequence())
            list.size shouldBe on.size
            for (h in on) { (h in list) shouldBe true; ("$sub.$h" in list) shouldBe true }
            (other in list) shouldBe on.any { Sites.covers(it, other) }
        }
    }

    test("a site you allow is left alone by its category") {
        checkAll(cfg, Gens.host, Arb.enum<SiteCategory>()) { h, c ->
            val r = Rules(apps = mapOf(c.key to AppRules(Group.Banned)))
            fun blocks(rules: Rules) = Core.step(env, browsing(rules), Event.SiteSeen(Gens.BROWSER, h, setOf(c), noon + 1)).effects.any { it is Effect.Block }
            blocks(r) shouldBe true
            blocks(r.copy(siteExceptions = mapOf(c to setOf(h)))) shouldBe false
        }
    }

    test("the strictest rule wins: if any rule blocks a site, it's covered") {
        checkAll(cfg, Gens.siteRules, Gens.host, Gens.categories) { r, h, cs ->
            val s = browsing(r)
            val fx = Core.step(env, s, Event.SiteSeen(Gens.BROWSER, h, cs, noon + 1000)).effects
            val keys = Sites.keysOf(s.rules, h, cs)
            val verdicts = keys.map { Gate.own(env, s, it, noon + 1000, newOpen = true) }
            val expected = when {
                verdicts.any { it is Verdict.Block } -> Effect.Block::class
                verdicts.any { it is Verdict.Breather } -> Effect.Breather::class
                else -> Effect.AllowSite::class
            }
            fx.map { it::class } shouldBe listOf(expected)
        }
    }

    test("a website whose time is up is covered on the next tick, and again every time you look") {
        checkAll(cfg, Arb.int(1..60), Gens.host) { limit, h ->
            var s = browsing(Rules(apps = mapOf("site:$h" to AppRules(Group.Controlled, dailyLimitMin = limit))))
            s = Core.step(env, s, Event.SiteSeen(Gens.BROWSER, h, emptySet(), noon)).state
            repeat(limit - 1) { s = Core.step(env, s, Event.Tick(noon + (it + 1) * Time.MINUTE)).state }
            s.site?.host shouldBe h
            val end = Core.step(env, s, Event.Tick(noon + limit * Time.MINUTE))
            end.effects.filterIsInstance<Effect.Block>().map { it.reason } shouldBe listOf(BlockReason.AppLimit)
            val again = Core.step(env, end.state, Event.SiteSeen(Gens.BROWSER, h, emptySet(), noon + limit * Time.MINUTE + 1000))
            again.effects.filterIsInstance<Effect.Block>().size shouldBe 1
            // The browser itself is still open.
            again.state.session?.pkg shouldBe Gens.BROWSER
        }
    }

    test("an override or a finished wait opens the site, even if several rules cover it") {
        checkAll(cfg, Gens.siteRules, Gens.host, Gens.categories) { r0, h, cs ->
            val s = browsing(r0.copy(overrides = OverrideSettings(weeklyBudget = null)))
            val cover = Core.step(env, s, Event.SiteSeen(Gens.BROWSER, h, cs, noon + 1000))
            val fx = cover.effects.single()
            val done = when (fx) {
                is Effect.Block -> Event.OverrideEarned(OverrideTarget.App(fx.pkg), 15, noon + 2000)
                is Effect.Breather -> Event.BreatherDone(fx.pkg, noon + 2000)
                else -> return@checkAll
            }
            val after = Core.step(env, Core.step(env, cover.state, done).state, Event.SiteSeen(Gens.BROWSER, h, cs, noon + 3000))
            after.effects shouldBe listOf(Effect.AllowSite)
        }
    }

    test("website time never adds to your daily total, and is never more than your time in apps") {
        checkAll(cfg, Gens.siteRules, Gens.events) { r, evs ->
            val (s, _) = Gens.run(State(rules = r, setupDoneAt = 0L), evs)
            for ((d, sites) in s.siteUse) {
                sites.values.sum() shouldBeLessThanOrEqual s.usage[d].orEmpty().values.sum()
                Usage.totalMs(s.copy(siteUse = emptyMap()), env, d) shouldBe Usage.totalMs(s, env, d)
            }
            s.usage.values.flatMap { it.keys }.none(Sites::isSite) shouldBe true
        }
    }

    test("a group with a browser and websites counts each minute once") {
        checkAll(cfg, Arb.set(Arb.element(Gens.siteKeys), 1..4), Arb.boolean(), Gens.events) { sites, withBrowser, evs ->
            val members = sites + if (withBrowser) setOf(Gens.BROWSER) else emptySet()
            val r = Rules(groups = mapOf("g" to AppGroup("G", members, AppRules(Group.Controlled, dailyLimitMin = 24 * 60))))
            val (s, _) = Gens.run(State(rules = r, setupDoneAt = 0L), evs.filterNot { it is Event.EditRules })
            for (d in s.usage.keys) {
                val pool = Usage.poolMs(s, d, sites.first())
                pool shouldBeLessThanOrEqual s.usage.getValue(d).values.sum()
                if (withBrowser) (pool >= Usage.appMs(s, d, Gens.BROWSER)) shouldBe true
                val at = Time.at(d, 23 * 60 + 59, env.zone)
                Summary.today(env, s.copy(session = null, site = null), at).let { t ->
                    Summary.byGroup(r, t.apps, t.siteUse).firstOrNull { it.id == "g" }?.limitUsedMs ?: 0L shouldBe pool
                }
            }
        }
    }

    test("leaving the browser ends the website's session") {
        checkAll(cfg, Gens.siteRules, Gens.events, Gens.pkg) { r, evs, p ->
            if (p == Gens.BROWSER) return@checkAll
            val (s, _) = Gens.run(State(rules = r, setupDoneAt = 0L), evs)
            Core.step(env, s, Event.Foreground(p, (evs.lastOrNull()?.at ?: Gens.BASE) + 1000)).state.site shouldBe null
        }
    }

    test("allowing another website is looser, and allowing fewer is not") {
        checkAll(cfg, Gens.siteRules, Arb.enum<SiteCategory>()) { r, c ->
            val more = Strictness.apply(r, Edit.SetSiteExceptions(c, r.siteExceptions[c].orEmpty() + "new.example"))
            Strictness.compare(r, more, day) shouldBe Dir.Looser
            Strictness.compare(more, r, day) shouldBe Dir.Tighter
        }
    }

    test("a browser ControlMe can't read gets a notice at most once a day, and only if you have website rules") {
        checkAll(cfg, Arb.list(Arb.long(0L..12 * Time.HOUR), 1..12), Arb.boolean()) { gaps, rules ->
            val r = if (rules) Rules(apps = mapOf("site:x.com" to AppRules(Group.Banned))) else Rules()
            var s = State(rules = r, setupDoneAt = 0L)
            var t = noon
            val told = gaps.mapNotNull { g ->
                t += g
                val d = Core.step(env, s, Event.BrowserUnreadable("odd", t))
                s = d.state
                Time.day(t, env.zone).takeIf { d.effects.any { it is Effect.CantReadBrowser } }
            }
            told.toSet().size shouldBe told.size
            if (rules) told shouldContain Time.day(noon + gaps[0], env.zone) else told.shouldBeEmpty()
        }
    }

    test("a hidden address bar isn't a problem in a browser that worked today") {
        val s = browsing(Rules(apps = mapOf("site:x.com" to AppRules(Group.Banned))))
        val read = Core.step(env, s, Event.SiteSeen(Gens.BROWSER, "example.org", emptySet(), noon + 1)).state
        Core.step(env, read, Event.BrowserUnreadable(Gens.BROWSER, noon + Time.HOUR)).effects.shouldBeEmpty()
    }

    test("a new list that lost most of its sites is ignored") {
        SiteList.looksRight(1000, 0) shouldBe false
        SiteList.looksRight(1000, 100) shouldBe false
        SiteList.looksRight(1000, 990) shouldBe true
        SiteList.looksRight(0, 10) shouldBe true
    }
})
