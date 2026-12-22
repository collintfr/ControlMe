package app.controlme.core

/** What the Today screen and the widgets show. */
data class AppUse(val pkg: String, val usedMs: Long, val limitMin: Int?, val counts: Boolean, val group: Group, val opens: Int, val maxOpens: Int?)

data class Today(
    val usedMs: Long,
    val limitMin: Int?,
    val apps: List<AppUse>,
    val nextStep: Pair<Int, Int>?,
    val lockdownNow: LockdownWindow?,
    val lockdownNext: LockdownWindow?,
    val overridesLeft: Int?,
    val overridesBudget: Int?,
    val gapTodayMs: Long,
    val pending: List<PendingChange>,
) {
    val leftMs: Long? get() = limitMin?.let { maxOf(0L, it * Time.MINUTE - usedMs) }
    val share: Float get() = limitMin?.let { if (it == 0) 1f else (usedMs.toFloat() / (it * Time.MINUTE)).coerceIn(0f, 1f) } ?: 0f
}

object Summary {
    fun today(env: Env, state: State, at: Long): Today {
        val day = Time.day(at, env.zone)
        // Count the open session up to now, so the numbers are fresh.
        val s = state.session?.let { cur ->
            if (at > cur.countedUntil && at - cur.countedUntil <= Core.MAX_GAP_MS) {
                state.copy(usage = Usage.add(state.usage, cur.pkg, cur.countedUntil, at, env.zone))
            } else state
        } ?: state
        val apps = s.usage[day].orEmpty().map { (pkg, ms) ->
            val r = s.rules.effective(pkg)
            AppUse(pkg, ms, Limits.appMin(s, day, pkg), Usage.counts(s.rules, env, pkg), r.group, Usage.opens(s, day, pkg),
                if (r.group == Group.Controlled) r.maxOpensPerDay else null)
        }.filter { it.pkg != env.self && it.pkg !in env.alwaysAllowed }.sortedByDescending { it.usedMs }
        val dayStart = Time.startOfDay(day, env.zone)
        val gap = s.gaps.sumOf { g -> maxOf(0L, g.to - maxOf(g.from, dayStart)) }
        return Today(
            usedMs = Usage.totalMs(s, env, day),
            limitMin = Limits.totalMin(s, day),
            apps = apps,
            nextStep = s.rules.totalPlan?.let { StepDown.nextStep(it, day, s.plans[Limits.TOTAL_KEY]?.skipped.orEmpty()) },
            lockdownNow = Lockdowns.current(s.rules.lockdown, at, env.zone)?.takeUnless { Gate.hasGrant(s, GrantTarget.Lockdown, at) },
            lockdownNext = Lockdowns.next(s.rules.lockdown, at, env.zone),
            overridesLeft = Core.overridesLeft(s, env, at),
            overridesBudget = s.rules.overrides.weeklyBudget,
            gapTodayMs = gap,
            pending = s.pending.sortedBy { it.effectiveAt },
        )
    }

    /** Average daily time in apps that count toward your total, from Android's usage history. */
    fun avgCounted(rules: Rules, env: Env, avgMsPerDay: Map<String, Long>): Long =
        avgMsPerDay.filterKeys { Usage.counts(rules, env, it) }.values.sum()

    /** Weekly limits for the plan chart: past weeks and the weeks ahead. */
    fun planWeeks(plan: StepDownPlan, record: PlanRecord?, today: Int, weeks: Int = 8): List<Pair<Int, Int>> {
        val skipped = record?.skipped.orEmpty()
        val days = listOf(plan.startDay) + StepDown.stepDays(plan, plan.startDay + weeks * 7)
        return days.take(weeks).map { it to StepDown.limitOn(plan, it, if (it <= today) skipped else skipped.filter { s -> s <= today }.toSet()) }
    }
}
