package app.controlme.core.property

import app.controlme.core.*
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import java.time.ZoneId
import java.time.ZoneOffset

/** Shared generators for property tests. */
object Gens {
    val UTC: ZoneId = ZoneOffset.UTC
    val SELF = "io.github.collintfr.controlme"
    val LAUNCHER = "launcher"
    /** One of Android's own screens: never blocked, and its time counts on the app that opened it. */
    val PICKER = "picker"
    val BROWSER = "chrome"
    /** A keyboard opens on top of an app, and the app stays the one you're using. */
    val KEYBOARD = "keyboard"
    val env = Env(UTC, SELF, setOf(LAUNCHER, PICKER, KEYBOARD), helpers = setOf(BROWSER, PICKER, KEYBOARD))

    val pkgs = listOf("yt", "reddit", "insta", "maps", "msg", "tiktok", "chrome")
    val pkg: Arb<String> = Arb.element(pkgs)

    /** 2026-01-05 is a Monday. */
    val BASE_DAY = java.time.LocalDate.of(2026, 1, 5).toEpochDay().toInt()
    val BASE = Time.startOfDay(BASE_DAY, UTC)

    val minute: Arb<Int> = Arb.int(0 until Time.DAY_MINUTES)
    val window: Arb<TimeWindow> = Arb.bind(minute, minute) { a, b -> TimeWindow(a, b) }

    val appRules: Arb<AppRules> = arbitrary {
        AppRules(
            group = Arb.enum<Group>().bind(),
            dailyLimitMin = Arb.int(0..300).orNull(0.4).bind(),
            breatherSec = Arb.int(0..120).orNull(0.5).bind(),
            allowedTimes = Arb.list(window, 0..2).bind(),
            maxOpensPerDay = Arb.int(0..20).orNull(0.6).bind(),
            overrideEveryOpen = Arb.boolean().bind(),
            breakReminderMin = Arb.int(1..90).orNull(0.6).bind(),
            countsTowardTotal = Arb.boolean().bind(),
        )
    }

    val groupIds = listOf("g1", "g2", "g3")
    val groupId: Arb<String> = Arb.element(groupIds)

    val group: Arb<AppGroup> = arbitrary {
        AppGroup(
            name = Arb.element("Social", "Games", "Work").bind(),
            apps = Arb.list(pkg, 0..4).bind().toSet(),
            rules = appRules.bind(),
            mode = Arb.enum<GroupMode>().bind(),
        )
    }

    /** Groups that don't share apps, like the ones ControlMe keeps. */
    val groups: Arb<Map<String, AppGroup>> = arbitrary {
        val owner = pkgs.associateWith { Arb.element(groupIds + listOf("", "")).bind() }
        groupIds.filter { Arb.boolean().bind() }.associateWith { id ->
            group.bind().copy(apps = owner.filterValues { it == id }.keys)
        }
    }

    val hosts = listOf("reddit.com", "old.reddit.com", "x.com", "news.example.org")
    val host: Arb<String> = Arb.element(hosts)
    val siteKeys = listOf("site:reddit.com", "site:old.reddit.com", "site:x.com") + SiteCategory.entries.map { it.key }
    val categories: Arb<Set<SiteCategory>> = Arb.set(Arb.enum<SiteCategory>(), 0..2)

    /** Rules with websites in them. Some are in a group, maybe with apps. */
    val siteRules: Arb<Rules> = arbitrary {
        val r = rules.bind()
        val inGroup = siteKeys.associateWith { Arb.element(groupIds + listOf("", "", "")).bind() }
        r.copy(
            apps = r.apps + Arb.map(Arb.element(siteKeys), appRules, 0, 4).bind(),
            groups = r.groups.mapValues { (id, g) -> g.copy(apps = g.apps + inGroup.filterValues { it == id }.keys) },
            siteExceptions = Arb.map(Arb.enum<SiteCategory>(), host.map { setOf(it) }, 0, 2).bind(),
        )
    }

    val feed: Arb<Feed> = Arb.enum<Feed>()

    val feedRules: Arb<FeedRules> = arbitrary {
        FeedRules(
            blocked = Arb.int(0..4).bind() == 0,
            dailyLimitMin = Arb.int(0..120).orNull(0.5).bind(),
            interval = Arb.bind(Arb.int(1..60), Arb.int(5..240)) { a, e -> FeedInterval(a, e) }.orNull(0.5).bind(),
            blockedTimes = Arb.list(window, 0..2).bind(),
            includeStories = Arb.boolean().bind(),
            allowMessages = Arb.boolean().bind(),
        )
    }

    val lockdown: Arb<Lockdown> = arbitrary {
        Lockdown(
            enabled = Arb.boolean().bind(),
            days = Arb.list(Arb.int(1..7), 0..10).bind().toSet(),
            window = window.bind(),
            remindBeforeMin = Arb.int(0..120).orNull().bind(),
        )
    }

    val amount: Arb<StepAmount> = Arb.choice(
        Arb.int(0..50).map { StepAmount.Percent(it) },
        Arb.int(0..60).map { StepAmount.Minutes(it) },
        Arb.constant(StepAmount.Pace),
    )

    val plan: Arb<StepDownPlan> = arbitrary {
        StepDownPlan(
            startMin = Arb.int(0..600).bind(),
            startDay = BASE_DAY + Arb.int(-60..30).bind(),
            amount = amount.bind(),
            floorMin = Arb.int(0..300).bind(),
            stepDow = Arb.int(1..7).bind(),
            pauseIfOverDays = Arb.int(1..7).orNull(0.4).bind(),
        )
    }

    val overrideSettings: Arb<OverrideSettings> = arbitrary {
        OverrideSettings(
            weeklyBudget = Arb.int(0..7).orNull(0.2).bind(),
            kinds = Arb.list(Arb.enum<ChallengeKind>(), 0..4).bind().toSet(),
            sliderRounds = Arb.int(1..10).bind(),
            tapRounds = Arb.int(1..5).bind(),
            reasonWords = Arb.int(50..300).bind(),
            ruleBudget = Arb.int(0..7).orNull(0.2).bind(),
        )
    }

    val rules: Arb<Rules> = arbitrary {
        Rules(
            apps = Arb.map(pkg, appRules, 0, 5).bind(),
            groups = groups.bind(),
            dailyTotalMin = Arb.int(0..600).orNull(0.3).bind(),
            totalPlan = plan.orNull(0.7).bind(),
            appPlans = Arb.map(pkg, plan, 0, 2).bind(),
            lockdown = lockdown.bind(),
            overrides = overrideSettings.bind(),
            breakReminderMin = Arb.int(1..90).orNull(0.6).bind(),
            loosenDelayMin = Arb.element(Core.DELAY_CHOICES).bind(),
            grace = Arb.boolean().bind(),
            guardSettings = Arb.boolean().bind(),
            feeds = Arb.map(feed, feedRules, 0, 3).bind(),
            allFeeds = feedRules.orNull(0.6).bind() ?: FeedRules(),
            feedTimer = Arb.boolean().bind(),
            emergencyHours = Arb.int(1..48).bind(),
        )
    }

    val edit: Arb<Edit> = Arb.choice(
        Arb.bind(pkg, appRules) { p, r -> Edit.SetApp(p, r) },
        Arb.int(0..600).orNull(0.2).map { Edit.SetDailyTotal(it) },
        plan.orNull(0.3).map { Edit.SetTotalPlan(it) },
        Arb.bind(pkg, plan.orNull(0.3)) { p, pl -> Edit.SetAppPlan(p, pl) },
        lockdown.map { Edit.SetLockdown(it) },
        overrideSettings.map { Edit.SetOverrides(it) },
        Arb.int(1..90).orNull().map { Edit.SetBreakReminder(it) },
        Arb.element(Core.DELAY_CHOICES).map { Edit.SetLoosenDelay(it) },
        Arb.boolean().map { Edit.SetGrace(it) },
        Arb.bind(groupId, group.orNull(0.2)) { id, g -> Edit.SetGroup(id, g) },
        Arb.boolean().map { Edit.SetGuard(it) },
        Arb.bind(feed.orNull(0.3), feedRules) { f, r -> Edit.SetFeed(f, r) },
        Arb.boolean().map { Edit.SetFeedTimer(it) },
        Arb.int(-5..60).map { Edit.SetEmergencyHours(it) },
        Arb.bind(Arb.enum<SiteCategory>(), Arb.set(host, 0..2)) { c, h -> Edit.SetSiteExceptions(c, h) },
        Arb.bind(Arb.element(siteKeys), appRules) { k, r -> Edit.SetApp(k, r) },
        Arb.constant(Edit.ResetAll),
    )

    /** Usage for a few days around the base day. */
    val usage: Arb<Map<Int, Map<String, Long>>> =
        Arb.map(Arb.int(BASE_DAY - 3..BASE_DAY + 3), Arb.map(pkg, Arb.long(0L..6 * Time.HOUR), 0, 5), 0, 7)

    val target: Arb<OverrideTarget> = Arb.choice(
        pkg.map { OverrideTarget.App(it) },
        Arb.constant(OverrideTarget.Lockdown),
        Arb.constant(OverrideTarget.Settings),
        feed.map { OverrideTarget.FeedPart(it) },
        Arb.long(1L..5L).map { OverrideTarget.Pending(it) },
        Arb.constant(OverrideTarget.EmergencyRefill),
    )

    /** An event without a time; the stream generator adds increasing times. */
    private val eventAt: Arb<(Long) -> Event> = Arb.choice(
        Arb.element(pkgs + LAUNCHER + SELF + PICKER + KEYBOARD).map { p -> { t: Long -> Event.Foreground(p, t) } },
        Arb.constant { t: Long -> Event.Tick(t) },
        Arb.element(pkgs + LAUNCHER + SELF).map { p -> { t: Long -> Event.Tick(t, p) } },
        Arb.constant { t: Long -> Event.ScreenOff(t) },
        Arb.bind(pkg, Arb.boolean()) { p, l -> { t: Long -> Event.PackageAdded(p, t, l) } },
        pkg.map { p -> { t: Long -> Event.PackageRemoved(p, t) } },
        Arb.list(pkg, 0..3).map { ps -> { t: Long -> Event.NewAppsSorted(ps.toSet(), t) } },
        pkg.map { p -> { t: Long -> Event.BreatherDone(p, t) } },
        Arb.bind(target, Arb.int(1..120)) { tg, m -> { t: Long -> Event.OverrideEarned(tg, m, t) } },
        edit.map { e -> { t: Long -> Event.EditRules(e, t) } },
        Arb.long(1L..5L).map { id -> { t: Long -> Event.CancelPending(id, t) } },
        Arb.constant { t: Long -> Event.ServiceStarted(t) },
        Arb.bind(feed.orNull(0.2), Arb.boolean(), Arb.boolean()) { f, st, m -> { t: Long -> Event.FeedSeen(f, t, st, m) } },
        Arb.constant { t: Long -> Event.SetupFinished(t) },
        pkg.orNull().map { p -> { t: Long -> Event.EmergencyStarted(t, p) } },
        Arb.constant { t: Long -> Event.EmergencyEnded(t) },
        Arb.bind(host.orNull(0.2), categories) { h, c -> { t: Long -> Event.SiteSeen(BROWSER, h, c, t) } },
        Arb.constant { t: Long -> Event.BrowserUnreadable(BROWSER, t) },
        Arb.choice(Arb.constant(Page.ControlMeSettings), pkg.map { Page.StoreListing(it) }).map { pg -> { t: Long -> Event.GuardedPage(pg, t) } },
    )

    /** Events in time order, a few seconds to a few hours apart. */
    val events: Arb<List<Event>> = arbitrary {
        val n = Arb.int(0..60).bind()
        var t = BASE + Arb.long(0L..Time.HOUR * 20).bind()
        List(n) {
            t += Arb.choice(Arb.long(0L..60_000L), Arb.long(0L..10 * Time.MINUTE), Arb.long(0L..6 * Time.HOUR)).bind()
            eventAt.bind()(t)
        }
    }

    fun run(state: State, events: List<Event>, env: Env = Gens.env): Pair<State, List<Effect>> {
        var s = state
        val fx = mutableListOf<Effect>()
        for (e in events) {
            val d = Core.step(env, s, e)
            s = d.state
            fx += d.effects
        }
        return s to fx
    }
}
