package app.controlme.core

import java.time.ZoneId

object Usage {
    /** Adds the time from [from] to [to] for [pkg], split at each midnight. */
    tailrec fun add(usage: Map<Int, Map<String, Long>>, pkg: String, from: Long, to: Long, zone: ZoneId): Map<Int, Map<String, Long>> {
        if (to <= from) return usage
        val day = Time.day(from, zone)
        val end = minOf(to, Time.startOfDay(day + 1, zone))
        val today = usage[day].orEmpty()
        return add(usage + (day to today + (pkg to (today[pkg] ?: 0L) + end - from)), pkg, end, to, zone)
    }

    /** Counts time in the app on screen up to [at]. Emergency time goes in its own record. Skips a gap so long that ControlMe wasn't watching. */
    fun countSession(state: State, at: Long, zone: ZoneId): State {
        val cur = state.session?.takeIf { at > it.countedUntil } ?: return state
        val counted = state.copy(session = cur.copy(countedUntil = at))
        if (at - cur.countedUntil > Core.MAX_GAP_MS) return counted
        val split = Emergency.split(state, cur.countedUntil, at)
        return counted.copy(
            emergencyUsage = add(state.emergencyUsage, cur.pkg, cur.countedUntil, split, zone),
            usage = add(state.usage, cur.pkg, split, at, zone),
        )
    }

    fun addOpen(state: State, day: Int, pkg: String): Map<Int, Map<String, Int>> =
        state.opens + (day to state.opens[day].orEmpty() + (pkg to opens(state, day, pkg) + 1))

    /** Whether time in [pkg] adds to your daily total. A website's time adds through its browser. */
    fun counts(rules: Rules, env: Env, pkg: String): Boolean {
        if (pkg == env.self || pkg in env.alwaysAllowed || Sites.isSite(pkg)) return false
        return counts(rules.effective(pkg))
    }

    fun counts(r: AppRules): Boolean = r.group.tracked && (r.group != Group.Controlled || r.countsTowardTotal)

    fun appMs(state: State, day: Int, pkg: String): Long =
        if (Sites.isSite(pkg)) Sites.usedMs(state.siteUse[day].orEmpty(), pkg) else state.usage[day]?.get(pkg) ?: 0L

    fun totalMs(state: State, env: Env, day: Int): Long =
        state.usage[day].orEmpty().entries.filter { counts(state.rules, env, it.key) }.sumOf { it.value }

    fun opens(state: State, day: Int, pkg: String): Int = state.opens[day]?.get(pkg) ?: 0

    /** Time today in [pkg] and the apps that share its limit. */
    fun poolMs(state: State, day: Int, pkg: String): Long =
        Sites.together(state.usage[day].orEmpty(), state.siteUse[day].orEmpty(), state.rules.pool(pkg))

    /** Opens today of [pkg] and the apps that share its limit. */
    fun poolOpens(state: State, day: Int, pkg: String): Int = state.rules.pool(pkg).sumOf { opens(state, day, it) }
}
