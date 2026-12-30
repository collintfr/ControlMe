package app.controlme.core

/** Limits in force on a day, after step-down plans. */
object Limits {
    const val TOTAL_KEY = "total"
    fun appKey(pkg: String) = "app:$pkg"

    fun totalMin(state: State, day: Int): Int? {
        val plan = state.rules.totalPlan ?: return state.rules.dailyTotalMin
        return StepDown.limitOn(plan, day, state.plans[TOTAL_KEY])
    }

    /** The limit that [reason] is about: your daily total, or [pkg]'s own. */
    fun behind(reason: BlockReason, state: State, day: Int, pkg: String): Int? =
        if (reason == BlockReason.DailyTotal) totalMin(state, day) else appMin(state, day, pkg)

    /** The app's daily limit, from its own rules or its group's. Only Controlled apps have one. Step-down plans only apply to an app's own rules. */
    fun appMin(state: State, day: Int, pkg: String): Int? {
        val r = state.rules.effective(pkg)
        if (r.group != Group.Controlled) return null
        if (state.rules.app(pkg).group != Group.Controlled) return r.dailyLimitMin
        val plan = state.rules.appPlans[pkg] ?: return r.dailyLimitMin
        return StepDown.limitOn(plan, day, state.plans[appKey(pkg)])
    }

    /** Brings every plan's pause decisions up to [today]. */
    fun settlePlans(state: State, env: Env, today: Int): State {
        fun settle(key: String, plan: StepDownPlan, usedMs: (Int) -> Long) =
            key to StepDown.decide(plan, state.plans[key], today) { usedMs(it) / Time.MINUTE }
        val total = state.rules.totalPlan?.let { plan -> settle(TOTAL_KEY, plan) { Usage.totalMs(state, env, it) } }
        val apps = state.rules.appPlans.map { (pkg, plan) -> settle(appKey(pkg), plan) { Usage.appMs(state, it, pkg) } }
        return state.copy(plans = state.plans + apps + listOfNotNull(total))
    }
}
