package app.controlme.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Pure time helpers. Times are epoch milliseconds; days are epoch days; minutes are minutes of the day. */
object Time {
    const val MINUTE = 60_000L
    const val HOUR = 60 * MINUTE
    const val DAY_MINUTES = 24 * 60

    fun day(at: Long, zone: ZoneId): Int =
        Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay().toInt()

    fun minuteOfDay(at: Long, zone: ZoneId): Int {
        val z = Instant.ofEpochMilli(at).atZone(zone)
        return z.hour * 60 + z.minute
    }

    fun startOfDay(day: Int, zone: ZoneId): Long =
        LocalDate.ofEpochDay(day.toLong()).atStartOfDay(zone).toInstant().toEpochMilli()

    /** The instant of [minute] (may be >= 1440 to mean the next day) on [day]. */
    fun at(day: Int, minute: Int, zone: ZoneId): Long {
        val d = LocalDate.ofEpochDay(day.toLong() + minute / DAY_MINUTES)
        val m = minute % DAY_MINUTES
        return d.atTime(m / 60, m % 60).atZone(zone).toInstant().toEpochMilli()
    }

    /** ISO day of week: 1 = Monday ... 7 = Sunday. */
    fun dow(day: Int): Int = LocalDate.ofEpochDay(day.toLong()).dayOfWeek.value

    /** The most recent [weekStart] day on or before [day]. */
    fun weekStart(day: Int, weekStart: Int = DayOfWeek.MONDAY.value): Int =
        day - Math.floorMod(dow(day) - weekStart, 7)
}
