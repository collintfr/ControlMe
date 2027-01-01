package app.controlme.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** What the phone said about the time at one moment. */
@Serializable
data class ClockReading(
    /** The phone's clock. You can set it. */
    val at: Long,
    /** How long the phone has been on. You can't set it. */
    val upMs: Long,
    /** Counts restarts, because [upMs] starts over at each one. */
    val boot: Int,
    /** The phone's time zone. Blank means the phone didn't say. */
    val zone: String = "",
    /** The phone sets its own clock and its own time zone. */
    val autoTime: Boolean = false,
    val autoZone: Boolean = false,
    /** The time Android got from the internet, if it has one. You can't set it. */
    val internetAt: Long? = null,
)

/**
 * ControlMe keeps its own time, so setting the phone's clock doesn't skip a wait, start a new day, or end a lockdown.
 * Its time moves on with how long the phone has been on. It takes a new time only from the internet, or when the
 * phone sets its own clock. A time zone you pick by hand waits as long as any looser rule.
 */
object PhoneClock {
    /** Clocks drift a little. A smaller move isn't a change. */
    const val TOLERANCE_MS = 2_000L
    /** A clock this close to the real time is right. */
    const val CLOSE_MS = Time.MINUTE

    /** Brings ControlMe's time up to date, then runs the event that [make] builds with that time. */
    fun step(env: Env, state: State, now: ClockReading, make: (Long) -> Event): Decision {
        val s = follow(state, now)
        return Core.step(env(env, s), s, make(time(s, now.at)))
    }

    /** ControlMe's time when the phone's clock says [phoneAt]. */
    fun time(s: State, phoneAt: Long): Long = phoneAt - s.clockAhead

    /** [env] with the time zone ControlMe uses. */
    fun env(env: Env, s: State): Env = runCatching { ZoneId.of(s.zone) }.getOrNull()?.let { env.copy(zone = it) } ?: env

    /** The phone's clock is far enough from ControlMe's time that you'd notice. */
    fun isOff(s: State): Boolean = abs(s.clockAhead) >= CLOSE_MS

    fun follow(s: State, now: ClockReading): State = followZone(followTime(s, now), s.clock, now)

    private fun followTime(s: State, now: ClockReading): State {
        val internet = now.internetAt?.let { if (abs(now.at - it) < CLOSE_MS) now.at else it }
        // The first reading. Until now, saved times came from the phone's clock.
        val then = s.clock ?: return (internet ?: now.at).let { move(s, it - now.at).copy(clock = now, clockAhead = now.at - it) }
        val last = then.at - s.clockAhead
        val restarted = now.boot != then.boot || now.upMs < then.upMs
        val expected = last + if (restarted) now.upMs else now.upMs - then.upMs
        // Nobody can tell how long the phone was off. Of the times that could be right, take the earliest.
        val own = if (restarted) listOf(now.at - s.clockAhead, now.at).filter { it >= expected }.minOrNull() ?: expected else expected
        val jumped = abs(now.at - then.at - (now.upMs - then.upMs)) >= TOLERANCE_MS
        val phoneSetIt = !restarted && jumped && then.autoTime && now.autoTime
        val time = when {
            internet != null -> internet
            phoneSetIt -> now.at
            now.autoTime && abs(now.at - own) < CLOSE_MS -> now.at
            else -> own
        }
        // After a restart, a later time only means the phone was off for a while.
        val correction = if (restarted) minOf(0L, time - expected) else time - expected
        return (if (abs(correction) < TOLERANCE_MS) s else move(s, correction)).copy(clock = now, clockAhead = now.at - time)
    }

    private fun followZone(s: State, then: ClockReading?, now: ClockReading): State {
        val at = time(s, now.at)
        val sameTime = s.zone == null || offset(s.zone, at) == offset(now.zone, at)
        val changed = then?.zone != now.zone
        val phoneSetIt = changed && then?.autoZone == true && now.autoZone
        val startsAt = if (changed) null else s.newZoneAt
        return when {
            now.zone.isBlank() || now.zone == s.zone -> s.copy(newZoneAt = null)
            sameTime || phoneSetIt || (startsAt != null && at >= startsAt) -> s.copy(zone = now.zone, newZoneAt = null)
            else -> s.copy(newZoneAt = startsAt ?: (at + s.rules.loosenDelayMin * Time.MINUTE))
        }
    }

    private fun offset(zone: String?, at: Long) = runCatching { ZoneId.of(zone).rules.getOffset(Instant.ofEpochMilli(at)) }.getOrNull()

    /** ControlMe's time was wrong by [ms]. Moves every saved time too, so waits stay as long as they were. History stays. */
    private fun move(s: State, ms: Long): State = if (ms == 0L) s else s.copy(
        pending = s.pending.map { it.copy(effectiveAt = it.effectiveAt + ms) },
        grants = s.grants.map { it.copy(until = it.until + ms) },
        breatherPass = s.breatherPass.mapValues { it.value + ms },
        emergencyUntil = s.emergencyUntil?.plus(ms),
        setupDoneAt = s.setupDoneAt?.plus(ms),
        // 0 means the app was here before ControlMe kept track.
        installs = s.installs.mapValues { (_, at) -> if (at == 0L) 0L else at + ms },
        session = s.session?.let { it.copy(startedAt = it.startedAt + ms, countedUntil = it.countedUntil + ms, lastReminderAt = it.lastReminderAt?.plus(ms)) },
        lastApp = s.lastApp?.let { it.copy(leftAt = it.leftAt + ms) },
        lastSeen = s.lastSeen?.plus(ms),
        feedSession = s.feedSession?.let { it.copy(countedUntil = it.countedUntil + ms) },
        feedIntervals = s.feedIntervals.mapValues { it.value.copy(startedAt = it.value.startedAt + ms) },
        site = s.site?.let { it.copy(startedAt = it.startedAt + ms, countedUntil = it.countedUntil + ms, lastReminderAt = it.lastReminderAt?.plus(ms)) },
        lastSite = s.lastSite?.let { it.copy(leftAt = it.leftAt + ms) },
        newZoneAt = s.newZoneAt?.plus(ms),
    )
}
