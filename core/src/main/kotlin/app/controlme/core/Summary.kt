package app.controlme.core

/** What the Today screen and the widgets show. */
data class AppUse(val pkg: String, val usedMs: Long, val limitMin: Int?, val counts: Boolean, val group: Group, val opens: Int, val maxOpens: Int?) {
    /** False for apps you set to Not counted or Essential. */
    val tracked: Boolean get() = group != Group.NotCounted && group != Group.Essential
}

/** Today's use for one group. [id] is null for apps in no group. */
data class GroupUse(
    val id: String?,
    val name: String?,
    val kind: Group,
    val usedMs: Long,
    /** The group's shared daily limit, if it has one. */
    val limitMin: Int?,
    /** Time that counts against [limitMin]. */
    val limitUsedMs: Long,
    /** The group's apps you used today, most used first. */
    val apps: List<String>,
)

data class Today(
    val usedMs: Long,
    val limitMin: Int?,
    val apps: List<AppUse>,
    val nextStep: Pair<Int, Int>?,
    val lockdownNow: LockdownWindow?,
    val lockdownNext: LockdownWindow?,
    val overridesLeft: Int?,
    val overridesBudget: Int?,
    val ruleOverridesLeft: Int?,
    val ruleOverridesBudget: Int?,
    val gapTodayMs: Long,
    val pending: List<PendingChange>,
) {
    /** Apps to list by default. Leaves out apps you set to Not counted or Essential. */
    val trackedApps: List<AppUse> get() = apps.filter { it.tracked }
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
            nextStep = s.rules.totalPlan?.let { StepDown.nextStep(it, day, s.plans[Limits.TOTAL_KEY]) },
            lockdownNow = Lockdowns.current(s.rules.lockdown, at, env.zone)?.takeUnless { Gate.hasGrant(s, GrantTarget.Lockdown, at) },
            lockdownNext = Lockdowns.next(s.rules.lockdown, at, env.zone),
            overridesLeft = Core.overridesLeft(s, env, at, Bank.Apps),
            overridesBudget = s.rules.overrides.weeklyBudget,
            ruleOverridesLeft = Core.overridesLeft(s, env, at, Bank.Rules),
            ruleOverridesBudget = s.rules.overrides.ruleBudget,
            gapTodayMs = gap,
            pending = s.pending.sortedBy { it.effectiveAt },
        )
    }

    /** Adds up [apps] by group, most used first. Apps in no group come last, together. */
    fun byGroup(rules: Rules, apps: List<AppUse>): List<GroupUse> =
        apps.groupBy { rules.groupOf(it.pkg)?.first }.map { (id, list) ->
            val g = id?.let { rules.groups[it] }
            GroupUse(
                id = id, name = g?.name, kind = g?.rules?.group ?: Group.Normal,
                usedMs = list.sumOf { it.usedMs },
                limitMin = g?.takeIf { it.mode == GroupMode.Shared && it.rules.group == Group.Controlled }?.rules?.dailyLimitMin,
                limitUsedMs = list.filter { it.tracked }.sumOf { it.usedMs },
                apps = list.sortedByDescending { it.usedMs }.map { it.pkg },
            )
        }.sortedWith(compareBy<GroupUse> { it.id == null }.thenByDescending { it.usedMs })

    /** Average daily time in apps that count toward your total, from Android's usage history. */
    fun avgCounted(rules: Rules, env: Env, avgMsPerDay: Map<String, Long>): Long =
        avgMsPerDay.filterKeys { Usage.counts(rules, env, it) }.values.sum()

    /** Weekly limits for the plan chart: past weeks and the weeks ahead. */
    fun planWeeks(plan: StepDownPlan, record: PlanRecord?, today: Int, weeks: Int = 8): List<Pair<Int, Int>> {
        val days = listOf(plan.startDay) + StepDown.stepDays(plan, plan.startDay + weeks * 7)
        return days.take(weeks).map { it to StepDown.limitOn(plan, it, record) }
    }
}
