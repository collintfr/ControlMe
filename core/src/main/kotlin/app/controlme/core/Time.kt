package app.controlme.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Pure time helpers. Times are epoch milliseconds; days are epoch days; minutes are minutes of the day. */
object Time {
    const val MINUTE = 60_000L
    const val HOUR = 60 * MINUTE
    const val DAY_MINUTES = 24 * 60

    fun zoned(at: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(at).atZone(zone)

    fun date(day: Int): LocalDate = LocalDate.ofEpochDay(day.toLong())

    fun day(at: Long, zone: ZoneId): Int = zoned(at, zone).toLocalDate().toEpochDay().toInt()

    fun minuteOfDay(at: Long, zone: ZoneId): Int = zoned(at, zone).let { it.hour * 60 + it.minute }

    fun startOfDay(day: Int, zone: ZoneId): Long = date(day).atStartOfDay(zone).toInstant().toEpochMilli()

    /** The instant of [minute] (may be >= 1440 to mean the next day) on [day]. */
    fun at(day: Int, minute: Int, zone: ZoneId): Long {
        val m = minute % DAY_MINUTES
        return date(day + minute / DAY_MINUTES).atTime(m / 60, m % 60).atZone(zone).toInstant().toEpochMilli()
    }

    /** ISO day of week: 1 = Monday ... 7 = Sunday. */
    fun dow(day: Int): Int = date(day).dayOfWeek.value

    /** The most recent Monday on or before [day]. */
    fun weekStart(day: Int): Int = day - dow(day) + 1
}
