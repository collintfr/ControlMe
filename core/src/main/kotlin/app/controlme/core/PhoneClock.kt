package app.controlme.core

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** What the phone's clock said when the phone had been on for [upMs]. [boot] counts restarts, because [upMs] starts over at each one. */
@Serializable
data class ClockReading(val at: Long, val upMs: Long, val boot: Int)

/**
 * Notices when someone moves the phone's clock. You can set the clock, but not how long the phone has been on.
 * Every saved time then moves with the clock, so waits, overrides, and emergencies last as long as they should.
 * Days, weeks, and times of day still follow the phone's clock.
 */
object PhoneClock {
    /** The clock drifts a little and corrects itself. Smaller moves add up until they reach this. */
    const val TOLERANCE_MS = 2_000L

    /** Call this before each event. */
    fun follow(s: State, now: ClockReading): State {
        val then = s.clock ?: return s.copy(clock = now)
        val restarted = now.boot != then.boot || now.upMs < then.upMs
        // Where the clock should be now, if nobody moved it.
        val expected = then.at + if (restarted) now.upMs else now.upMs - then.upMs
        val moved = now.at - expected
        return when {
            // Nobody can tell how long the phone was off, so a later time is fine. An earlier one can't be right.
            restarted && moved >= 0 -> s.copy(clock = now)
            abs(moved) < TOLERANCE_MS -> s.copy(clock = now.copy(at = expected))
            else -> move(s, moved).copy(clock = now)
        }
    }

    /** Moves every time that something is measured from or runs until. History stays as it was. */
    internal fun move(s: State, ms: Long): State = s.copy(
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
    )
}
