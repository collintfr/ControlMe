package app.controlme.core

import java.time.ZoneId

object Usage {
    /** Adds the time from [from] to [to] for [pkg], split at each midnight. */
    fun add(usage: Map<Int, Map<String, Long>>, pkg: String, from: Long, to: Long, zone: ZoneId): Map<Int, Map<String, Long>> {
        if (to <= from) return usage
        val out = usage.toMutableMap()
        var t = from
        while (t < to) {
            val d = Time.day(t, zone)
            val end = minOf(to, Time.startOfDay(d + 1, zone))
            val dayMap = (out[d] ?: emptyMap()).toMutableMap()
            dayMap[pkg] = (dayMap[pkg] ?: 0L) + (end - t)
            out[d] = dayMap
            t = end
        }
        return out
    }

    /** Whether time in [pkg] adds to your daily total. */
    fun counts(rules: Rules, env: Env, pkg: String): Boolean {
        if (pkg == env.self || pkg in env.alwaysAllowed) return false
        val r = rules.effective(pkg)
        return when (r.group) {
            Group.NotCounted, Group.Essential -> false
            Group.Controlled -> r.countsTowardTotal
            Group.Normal, Group.Banned -> true
        }
    }

    fun appMs(state: State, day: Int, pkg: String): Long = state.usage[day]?.get(pkg) ?: 0L

    fun totalMs(state: State, env: Env, day: Int): Long =
        state.usage[day].orEmpty().entries.filter { counts(state.rules, env, it.key) }.sumOf { it.value }

    fun opens(state: State, day: Int, pkg: String): Int = state.opens[day]?.get(pkg) ?: 0

    /** Time today in [pkg] and the apps that share its limit. */
    fun poolMs(state: State, day: Int, pkg: String): Long = state.rules.pool(pkg).sumOf { appMs(state, day, it) }

    /** Opens today of [pkg] and the apps that share its limit. */
    fun poolOpens(state: State, day: Int, pkg: String): Int = state.rules.pool(pkg).sumOf { opens(state, day, it) }
}
