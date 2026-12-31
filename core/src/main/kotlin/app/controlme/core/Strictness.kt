package app.controlme.core

import java.util.BitSet

enum class Dir { Tighter, Same, Looser }

/**
 * Compares two rule sets. A change is Looser if any part gets looser, even if other parts get tighter.
 * Every comparison is antisymmetric: if a -> b is Tighter, then b -> a is Looser.
 */
object Strictness {
    /** How many days of limits to compare when a step-down plan is involved. */
    const val HORIZON_DAYS = 400

    fun combine(dirs: Iterable<Dir>): Dir {
        val seen = dirs.toSet()
        return when {
            Dir.Looser in seen -> Dir.Looser
            Dir.Tighter in seen -> Dir.Tighter
            else -> Dir.Same
        }
    }

    fun combine(vararg dirs: Dir): Dir = combine(dirs.asIterable())

    /** Lower is stricter. Null means no limit. */
    fun limit(a: Int?, b: Int?): Dir {
        val change = compareValuesBy(b, a) { it?.toLong() ?: Long.MAX_VALUE }
        return when {
            change < 0 -> Dir.Tighter
            change > 0 -> Dir.Looser
            else -> Dir.Same
        }
    }

    /** Higher is stricter. */
    fun higher(a: Int, b: Int): Dir = limit(-a, -b)

    fun flag(a: Boolean, b: Boolean): Dir = when {
        a == b -> Dir.Same
        b -> Dir.Tighter
        else -> Dir.Looser
    }

    /** Fewer allowed things is stricter. Sets that don't contain each other count as Looser. */
    fun <T> allowSet(a: Set<T>, b: Set<T>): Dir = when {
        a == b -> Dir.Same
        a.containsAll(b) -> Dir.Tighter
        else -> Dir.Looser
    }

    /** More blocked time is stricter. */
    fun blockBits(a: BitSet, b: BitSet): Dir {
        if (a == b) return Dir.Same
        val aMinusB = (a.clone() as BitSet).apply { andNot(b) }
        return if (aMinusB.isEmpty) Dir.Tighter else Dir.Looser
    }

    val allMinutes: Set<Int> = (0 until Time.DAY_MINUTES).toSet()

    fun minutesIn(windows: List<TimeWindow>): Set<Int> = allMinutes.filterTo(mutableSetOf()) { m -> windows.any { m in it } }

    fun allowedMinutes(windows: List<TimeWindow>): Set<Int> =
        if (windows.isEmpty()) allMinutes else minutesIn(windows)

    /** Compares limits, day by day over the horizon if there's a plan. Mixed results count as Looser. */
    fun series(a: StepDownPlan?, aFixed: Int?, b: StepDownPlan?, bFixed: Int?, today: Int, record: PlanRecord? = null): Dir {
        if (a == null && b == null) return limit(aFixed, bFixed)
        val xs = a?.let { StepDown.limits(it, today, HORIZON_DAYS, record) }
        // Changing a plan clears its record. An unchanged plan keeps it.
        val ys = b?.let { StepDown.limits(it, today, HORIZON_DAYS, record.takeIf { a == b }) }
        return combine((0 until HORIZON_DAYS).map { i -> limit(xs?.get(i) ?: aFixed, ys?.get(i) ?: bFixed) })
    }

    fun pause(a: StepDownPlan?, b: StepDownPlan?): Dir {
        // Pausing makes a plan looser. No pause is strictest; more over-days needed is stricter.
        fun v(p: StepDownPlan?) = p?.pauseIfOverDays ?: Int.MAX_VALUE
        return higher(v(a), v(b))
    }

    private fun groupRank(g: Group) = when (g) {
        Group.Banned -> 3
        Group.Normal, Group.Controlled -> 2
        Group.NotCounted -> 1
        Group.Essential -> 0
    }

    private fun normalized(r: AppRules) = if (r.group == Group.Normal) AppRules(group = Group.Controlled) else r

    /** A step-down plan only applies to an app's own rules. */
    private fun planFor(r: Rules, pkg: String) = r.appPlans[pkg]?.takeIf { r.app(pkg).group == Group.Controlled }

    /** Compares the rules that apply to one app, from its own rules or its group's. [records] says where [a]'s plans are now. */
    fun app(a: Rules, b: Rules, pkg: String, today: Int, records: Map<String, PlanRecord> = emptyMap(), ignore: Set<String> = emptySet()): Dir {
        val ra = a.effective(pkg)
        val rb = b.effective(pkg)
        val rank = higher(groupRank(ra.group), groupRank(rb.group))
        // An essential app that stops counting leaves you more time for other apps.
        val stopsCounting = Usage.counts(ra) && !Usage.counts(rb)
        if (rank != Dir.Same) return if (stopsCounting) Dir.Looser else rank
        if (groupRank(ra.group) != 2) return Dir.Same
        val x = normalized(ra)
        val y = normalized(rb)
        val pa = planFor(a, pkg)
        val pb = planFor(b, pkg)
        // Sharing a limit with more apps is stricter. It only matters when there is a limit to share.
        val capped = listOf(x.dailyLimitMin, y.dailyLimitMin, x.maxOpensPerDay, y.maxOpensPerDay, pa, pb).any { it != null }
        val poolDir = if (capped) allowSet(b.pool(pkg) - ignore, a.pool(pkg) - ignore) else Dir.Same
        return combine(
            series(pa, x.dailyLimitMin, pb, y.dailyLimitMin, today, records[Limits.appKey(pkg)]),
            poolDir,
            pause(pa, pb),
            higher(x.breatherSec ?: 0, y.breatherSec ?: 0),
            allowSet(allowedMinutes(x.allowedTimes), allowedMinutes(y.allowedTimes)),
            limit(x.maxOpensPerDay, y.maxOpensPerDay),
            flag(x.overrideEveryOpen, y.overrideEveryOpen),
            limit(x.breakReminderMin, y.breakReminderMin),
            flag(x.countsTowardTotal, y.countsTowardTotal),
        )
    }

    fun total(a: Rules, b: Rules, today: Int, records: Map<String, PlanRecord> = emptyMap()): Dir = combine(
        series(a.totalPlan, a.dailyTotalMin, b.totalPlan, b.dailyTotalMin, today, records[Limits.TOTAL_KEY]),
        pause(a.totalPlan, b.totalPlan),
    )

    fun overrides(a: OverrideSettings, b: OverrideSettings): Dir = combine(
        limit(a.weeklyBudget, b.weeklyBudget),
        limit(a.ruleBudget, b.ruleBudget),
        allowSet(a.kinds, b.kinds),
        higher(a.sliderRounds, b.sliderRounds),
        higher(a.tapRounds, b.tapRounds),
        higher(a.reasonWords, b.reasonWords),
    )

    /** Compares every rule. Leaves out the rules for apps in [ignore], and those apps' share of a group's limit. */
    fun compare(a: Rules, b: Rules, today: Int, records: Map<String, PlanRecord> = emptyMap(), ignore: Set<String> = emptySet()): Dir = combine(
        buildList {
            val members = (a.groups.values + b.groups.values).flatMap { it.apps }
            for (pkg in a.apps.keys + b.apps.keys + a.appPlans.keys + b.appPlans.keys + members - ignore) add(app(a, b, pkg, today, records, ignore))
            add(total(a, b, today, records))
            add(blockBits(Lockdowns.weekCoverage(a.lockdown), Lockdowns.weekCoverage(b.lockdown)))
            add(overrides(a.overrides, b.overrides))
            add(limit(a.breakReminderMin, b.breakReminderMin))
            add(higher(a.loosenDelayMin, b.loosenDelayMin))
            add(flag(!a.grace, !b.grace))
            add(flag(a.guardSettings, b.guardSettings))
            // A longer emergency is looser.
            add(limit(a.emergencyHours, b.emergencyHours))
            for (c in SiteCategory.entries) add(allowSet(a.siteExceptions[c].orEmpty(), b.siteExceptions[c].orEmpty()))
            for (f in Feed.entries + null) add(Feeds.compare(Feeds.rules(a, f), Feeds.rules(b, f)))
        },
    )

    fun apply(r: Rules, e: Edit): Rules = when (e) {
        is Edit.SetApp -> r.copy(apps = if (e.rules == AppRules()) r.apps - e.pkg else r.apps + (e.pkg to e.rules))
        is Edit.SetDailyTotal -> r.copy(dailyTotalMin = e.minutes)
        is Edit.SetTotalPlan -> r.copy(totalPlan = e.plan)
        is Edit.SetAppPlan -> r.copy(appPlans = if (e.plan == null) r.appPlans - e.pkg else r.appPlans + (e.pkg to e.plan))
        is Edit.SetLockdown -> r.copy(lockdown = e.lockdown)
        is Edit.SetOverrides -> r.copy(overrides = e.settings)
        is Edit.SetBreakReminder -> r.copy(breakReminderMin = e.minutes)
        is Edit.SetLoosenDelay -> r.copy(loosenDelayMin = e.minutes.coerceIn(Core.DELAY_CHOICES.first(), Core.DELAY_CHOICES.last()))
        is Edit.SetGrace -> r.copy(grace = e.on)
        is Edit.SetGroup -> {
            val g = e.group
            val others = r.groups.filterKeys { it != e.id }.mapValues { (_, o) -> if (g == null) o else o.copy(apps = o.apps - g.apps) }
            r.copy(groups = if (g == null) others else others + (e.id to g))
        }
        is Edit.SetGuard -> r.copy(guardSettings = e.on)
        is Edit.SetFeed -> when {
            e.feed == null -> r.copy(allFeeds = e.rules)
            e.rules == FeedRules() -> r.copy(feeds = r.feeds - e.feed)
            else -> r.copy(feeds = r.feeds + (e.feed to e.rules))
        }
        is Edit.SetFeedTimer -> r.copy(feedTimer = e.on)
        is Edit.SetEmergencyHours -> r.copy(emergencyHours = e.hours.coerceIn(Emergency.HOURS))
        is Edit.SetSiteExceptions -> r.copy(
            siteExceptions = if (e.sites.isEmpty()) r.siteExceptions - e.category else r.siteExceptions + (e.category to e.sites),
        )
        is Edit.ResetAll -> Rules()
    }
}
