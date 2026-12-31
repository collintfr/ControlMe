package app.controlme.core

import kotlin.math.abs

/** Use on one day, or a day's average for one week. [usedMs] is null when ControlMe has no record. [emergencyMs] isn't in it. */
data class UsePoint(val day: Int, val usedMs: Long?, val limitMin: Int?, val emergencyMs: Long = 0L)

/** Average use per day over the last 7 full days, and over the 7 days before them. */
data class Compared(val nowMs: Long?, val beforeMs: Long?) {
    val changeMs: Long? get() = if (nowMs != null && beforeMs != null) nowMs - beforeMs else null
}

data class AppChange(val pkg: String, val nowMs: Long, val beforeMs: Long) {
    val changeMs: Long get() = nowMs - beforeMs
}

/**
 * How your use changes over time. With no app given, it covers the apps that count toward your daily total
 * under today's rules, so a rule change doesn't look like a change in use.
 */
object Trends {
    /** An average needs this many full days of records. */
    const val LEAST_DAYS = 3
    /** Smaller changes than this aren't worth listing. */
    const val LEAST_CHANGE_MS = Time.MINUTE

    private fun usedOn(s: State, env: Env, day: Int, pkg: String?): Long? {
        if (day !in s.usage) return null
        return if (pkg == null) Usage.totalMs(s, env, day) else Usage.appMs(s, day, pkg)
    }

    /** Days with a full record. Today isn't over, and ControlMe may have started partway through its first day. */
    private fun fullDays(s: State, days: IntRange, today: Int): List<Int> {
        val first = s.usage.keys.minOrNull() ?: return emptyList()
        return days.filter { it in s.usage && it in (first + 1) until today }
    }

    private fun average(s: State, env: Env, days: List<Int>, pkg: String?): Long =
        days.sumOf { usedOn(s, env, it, pkg) ?: 0L } / days.size

    /** The last [count] days, oldest first. The last one is today so far. */
    fun byDay(s: State, env: Env, today: Int, count: Int, pkg: String? = null): List<UsePoint> =
        (today - count + 1..today).map {
            val emergency = if (pkg == null) Emergency.totalMs(s, env, it) else Emergency.appMs(s, it, pkg)
            UsePoint(it, usedOn(s, env, it, pkg), if (pkg == null) s.totalLimits[it] else null, emergency)
        }

    /** Average use per day for the last [count] weeks, oldest first. Weeks start on Monday. Only full days count. */
    fun byWeek(s: State, env: Env, today: Int, count: Int, pkg: String? = null): List<UsePoint> =
        (count - 1 downTo 0).map { back ->
            val start = Time.weekStart(today) - 7 * back
            val days = fullDays(s, start..start + 6, today)
            val limits = if (pkg == null) days.mapNotNull { s.totalLimits[it] } else emptyList()
            UsePoint(start, days.ifEmpty { null }?.let { average(s, env, it, pkg) }, limits.ifEmpty { null }?.let { it.sum() / it.size })
        }

    private fun lastWeek(today: Int) = today - 7..today - 1
    private fun weekBefore(today: Int) = today - 14..today - 8

    fun compare(s: State, env: Env, today: Int, pkg: String? = null): Compared {
        fun avg(days: IntRange) = fullDays(s, days, today).takeIf { it.size >= LEAST_DAYS }?.let { average(s, env, it, pkg) }
        return Compared(avg(lastWeek(today)), avg(weekBefore(today)))
    }

    /** Apps whose use changed most since the week before, biggest change first. Empty without enough records. */
    fun appChanges(s: State, env: Env, today: Int): List<AppChange> {
        val pkgs = (lastWeek(today) + weekBefore(today)).flatMap { s.usage[it].orEmpty().keys }.toSet()
        return pkgs.filter { Usage.counts(s.rules, env, it) }.mapNotNull { pkg ->
            val c = compare(s, env, today, pkg)
            if (c.nowMs == null || c.beforeMs == null) null else AppChange(pkg, c.nowMs, c.beforeMs)
        }.filter { abs(it.changeMs) >= LEAST_CHANGE_MS }
            .sortedWith(compareByDescending<AppChange> { abs(it.changeMs) }.thenBy { it.pkg })
    }
}
