package app.controlme.core

/** Limits in force on a day, after step-down plans. */
object Limits {
    const val TOTAL_KEY = "total"
    fun appKey(pkg: String) = "app:$pkg"

    fun totalMin(state: State, day: Int): Int? {
        val plan = state.rules.totalPlan ?: return state.rules.dailyTotalMin
        return StepDown.limitOn(plan, day, state.plans[TOTAL_KEY]?.skipped.orEmpty())
    }

    /** The app's daily limit, from its own rules or its group's. Only Controlled apps have one. Step-down plans only apply to an app's own rules. */
    fun appMin(state: State, day: Int, pkg: String): Int? {
        val r = state.rules.effective(pkg)
        if (r.group != Group.Controlled) return null
        if (state.rules.app(pkg).group != Group.Controlled) return r.dailyLimitMin
        val plan = state.rules.appPlans[pkg] ?: return r.dailyLimitMin
        return StepDown.limitOn(plan, day, state.plans[appKey(pkg)]?.skipped.orEmpty())
    }

    /** Brings every plan's pause decisions up to [today]. */
    fun settlePlans(state: State, env: Env, today: Int): State {
        var plans = state.plans
        state.rules.totalPlan?.let { p ->
            plans = plans + (TOTAL_KEY to StepDown.decide(p, plans[TOTAL_KEY], today) { Usage.totalMs(state, env, it) / Time.MINUTE })
        }
        for ((pkg, p) in state.rules.appPlans) {
            val k = appKey(pkg)
            plans = plans + (k to StepDown.decide(p, plans[k], today) { Usage.appMs(state, it, pkg) / Time.MINUTE })
        }
        return if (plans == state.plans) state else state.copy(plans = plans)
    }
}
