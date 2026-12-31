package app.controlme.core

import java.time.ZoneId
import java.util.BitSet

/** A single lockdown window in real time. */
data class LockdownWindow(val startsAt: Long, val endsAt: Long) {
    operator fun contains(at: Long) = at in startsAt until endsAt
}

object Lockdowns {
    private fun windows(l: Lockdown, days: IntRange, zone: ZoneId): Sequence<LockdownWindow> =
        if (l.enabled) days.asSequence().filter { Time.dow(it) in l.days }.map { windowOn(l, it, zone) } else emptySequence()

    /** The window you're in at [at], or null. Looks at windows that started today or yesterday. */
    fun current(l: Lockdown, at: Long, zone: ZoneId): LockdownWindow? {
        val today = Time.day(at, zone)
        return windows(l, today - 1..today, zone).firstOrNull { at in it }
    }

    /** The next window that starts after [at], within a week. */
    fun next(l: Lockdown, at: Long, zone: ZoneId): LockdownWindow? {
        val today = Time.day(at, zone)
        return windows(l, today..today + 7, zone).firstOrNull { it.startsAt > at }
    }

    fun windowOn(l: Lockdown, day: Int, zone: ZoneId): LockdownWindow {
        val w = l.window
        val endMinute = if (w.crossesMidnight) w.end + Time.DAY_MINUTES else w.end
        return LockdownWindow(Time.at(day, w.start, zone), Time.at(day, endMinute, zone))
    }

    /** Minutes of the week (Monday 00:00 = 0) covered by lockdown. Used to compare schedules. */
    fun weekCoverage(l: Lockdown): BitSet {
        val bits = BitSet(7 * Time.DAY_MINUTES)
        if (!l.enabled) return bits
        for (d in l.days) {
            val base = (d - 1) * Time.DAY_MINUTES + l.window.start
            for (i in 0 until l.window.lengthMinutes) bits.set((base + i) % (7 * Time.DAY_MINUTES))
        }
        return bits
    }
}
