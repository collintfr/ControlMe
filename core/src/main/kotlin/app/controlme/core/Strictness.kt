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
        var tighter = false
        for (d in dirs) {
            if (d == Dir.Looser) return Dir.Looser
            if (d == Dir.Tighter) tighter = true
        }
        return if (tighter) Dir.Tighter else Dir.Same
    }

    /** Lower is stricter. Null means no limit. */
    fun limit(a: Int?, b: Int?): Dir {
        val x = a?.toLong() ?: Long.MAX_VALUE
        val y = b?.toLong() ?: Long.MAX_VALUE
        return when {
            y < x -> Dir.Tighter
            y > x -> Dir.Looser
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

    fun allowedMinutes(windows: List<TimeWindow>): Set<Int> =
        if (windows.isEmpty()) (0 until Time.DAY_MINUTES).toSet()
        else (0 until Time.DAY_MINUTES).filter { m -> windows.any { m in it } }.toSet()

    /** Compares limits day by day over the horizon. Mixed results count as Looser. */
    fun series(a: (Int) -> Int?, b: (Int) -> Int?, today: Int): Dir =
        combine((today until today + HORIZON_DAYS).map { limit(a(it), b(it)) })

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

    fun app(a: Rules, b: Rules, pkg: String, today: Int): Dir {
        val ra = a.app(pkg)
        val rb = b.app(pkg)
        val rank = higher(groupRank(ra.group), groupRank(rb.group))
        if (rank != Dir.Same) return rank
        if (groupRank(ra.group) != 2) return Dir.Same
        val x = normalized(ra)
        val y = normalized(rb)
        fun lim(rules: Rules, r: AppRules): (Int) -> Int? {
            val plan = rules.appPlans[pkg]
            return if (plan != null) { d -> StepDown.limitOn(plan, d) } else { _ -> r.dailyLimitMin }
        }
        val limitDir = if (a.appPlans[pkg] == null && b.appPlans[pkg] == null) limit(x.dailyLimitMin, y.dailyLimitMin)
        else series(lim(a, x), lim(b, y), today)
        return combine(
            listOf(
                limitDir,
                pause(a.appPlans[pkg], b.appPlans[pkg]),
                higher(x.breatherSec ?: 0, y.breatherSec ?: 0),
                allowSet(allowedMinutes(x.allowedTimes), allowedMinutes(y.allowedTimes)),
                limit(x.maxOpensPerDay, y.maxOpensPerDay),
                flag(x.overrideEveryOpen, y.overrideEveryOpen),
                limit(x.breakReminderMin, y.breakReminderMin),
                flag(x.countsTowardTotal, y.countsTowardTotal),
            ),
        )
    }

    fun total(a: Rules, b: Rules, today: Int): Dir {
        val pa = a.totalPlan
        val pb = b.totalPlan
        val lim = if (pa == null && pb == null) limit(a.dailyTotalMin, b.dailyTotalMin)
        else series(
            { d -> pa?.let { StepDown.limitOn(it, d) } ?: a.dailyTotalMin },
            { d -> pb?.let { StepDown.limitOn(it, d) } ?: b.dailyTotalMin },
            today,
        )
        return combine(listOf(lim, pause(pa, pb)))
    }

    fun overrides(a: OverrideSettings, b: OverrideSettings): Dir = combine(
        listOf(
            limit(a.weeklyBudget, b.weeklyBudget),
            allowSet(a.kinds, b.kinds),
            higher(a.sliderRounds, b.sliderRounds),
            higher(a.tapRounds, b.tapRounds),
            higher(a.reasonWords, b.reasonWords),
        ),
    )

    fun compare(a: Rules, b: Rules, today: Int): Dir = combine(
        sequence {
            for (pkg in a.apps.keys + b.apps.keys + a.appPlans.keys + b.appPlans.keys) yield(app(a, b, pkg, today))
            yield(total(a, b, today))
            yield(blockBits(Lockdowns.weekCoverage(a.lockdown), Lockdowns.weekCoverage(b.lockdown)))
            yield(overrides(a.overrides, b.overrides))
            yield(limit(a.breakReminderMin, b.breakReminderMin))
            yield(higher(a.loosenDelayHours, b.loosenDelayHours))
            yield(flag(a.guardSettings, b.guardSettings))
        }.asIterable(),
    )

    fun apply(r: Rules, e: Edit): Rules = when (e) {
        is Edit.SetApp -> r.copy(apps = if (e.rules == AppRules()) r.apps - e.pkg else r.apps + (e.pkg to e.rules))
        is Edit.SetDailyTotal -> r.copy(dailyTotalMin = e.minutes)
        is Edit.SetTotalPlan -> r.copy(totalPlan = e.plan)
        is Edit.SetAppPlan -> r.copy(appPlans = if (e.plan == null) r.appPlans - e.pkg else r.appPlans + (e.pkg to e.plan))
        is Edit.SetLockdown -> r.copy(lockdown = e.lockdown)
        is Edit.SetOverrides -> r.copy(overrides = e.settings)
        is Edit.SetBreakReminder -> r.copy(breakReminderMin = e.minutes)
        is Edit.SetLoosenDelay -> r.copy(loosenDelayHours = e.hours)
        is Edit.SetGuard -> r.copy(guardSettings = e.on)
    }
}
