package app.controlme.core

/** What the Today screen and the widgets show. [emergencyMs] is time in an emergency, which isn't in [usedMs]. */
data class AppUse(val pkg: String, val usedMs: Long, val limitMin: Int?, val counts: Boolean, val group: Group, val opens: Int, val maxOpens: Int?, val emergencyMs: Long = 0L) {
    /** False for apps you set to Not counted. */
    val tracked: Boolean get() = group.tracked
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
    val ruleOverridesLeft: Int?,
    val gapTodayMs: Long,
    val pending: List<PendingChange>,
    /** When the emergency running now ends. */
    val emergencyUntil: Long? = null,
    /** False once you've used your emergency. Today warns you until you get it back. */
    val emergencyReady: Boolean = true,
) {
    /** Apps to list by default. Leaves out apps you set to Not counted. */
    val trackedApps: List<AppUse> get() = apps.filter { it.tracked }
    val leftMs: Long? get() = limitMin?.let { maxOf(0L, it * Time.MINUTE - usedMs) }
    /** Time past your limit. Null while you're under it, or if you have no limit. 0 means you just reached it. */
    val overMs: Long? get() = limitMin?.let { usedMs - it * Time.MINUTE }?.takeIf { it >= 0 }
    val share: Float get() = limitMin?.let { if (it == 0) 1f else (usedMs.toFloat() / (it * Time.MINUTE)).coerceIn(0f, 1f) } ?: 0f
}

object Summary {
    fun today(env: Env, state: State, at: Long): Today {
        val day = Time.day(at, env.zone)
        // Count the open session up to now, so the numbers are fresh.
        val s = Usage.countSession(state, at, env.zone)
        val used = s.usage[day].orEmpty()
        val apps = (used.keys + s.emergencyUsage[day].orEmpty().keys).map { pkg ->
            val r = s.rules.effective(pkg)
            AppUse(pkg, used[pkg] ?: 0L, Limits.appMin(s, day, pkg), Usage.counts(s.rules, env, pkg), r.group, Usage.opens(s, day, pkg),
                if (r.group == Group.Controlled) r.maxOpensPerDay else null, Emergency.appMs(s, day, pkg))
        }.filter { it.pkg != env.self && it.pkg !in env.alwaysAllowed }.sortedByDescending { it.usedMs }
        val dayStart = Time.startOfDay(day, env.zone)
        val gap = s.gaps.sumOf { g -> maxOf(0L, g.to - maxOf(g.from, dayStart)) }
        return Today(
            usedMs = Usage.totalMs(s, env, day),
            limitMin = Limits.totalMin(s, day),
            apps = apps,
            nextStep = s.rules.totalPlan?.let { StepDown.nextStep(it, day, s.plans[Limits.TOTAL_KEY]) },
            lockdownNow = Lockdowns.current(s.rules.lockdown, at, env.zone)?.takeUnless { Gate.hasGrant(s, GrantTarget.Lockdown, at) || Emergency.isOn(s, at) },
            lockdownNext = Lockdowns.next(s.rules.lockdown, at, env.zone),
            overridesLeft = Core.overridesLeft(s, env, at, Bank.Apps),
            ruleOverridesLeft = Core.overridesLeft(s, env, at, Bank.Rules),
            gapTodayMs = gap,
            pending = s.pending.sortedBy { it.effectiveAt },
            emergencyUntil = Emergency.endsAt(s, at),
            emergencyReady = s.emergencyReady,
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
                limitUsedMs = list.filter { it.group.sharesLimits }.sumOf { it.usedMs },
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
