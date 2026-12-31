package app.controlme.core

/**
 * Turns off every limit and block for a while, except the guard on ControlMe's own Settings page.
 * You get 1. After you use it, you must spend an app override to get it back, and a reset doesn't refill it.
 * Your time during it is recorded in [State.emergencyUsage], so it never touches a limit, an average, or a plan.
 */
object Emergency {
    /** How long an emergency can last, in hours. */
    val HOURS = 1..48

    fun isOn(s: State, at: Long): Boolean = endsAt(s, at) != null

    /** When the emergency running at [at] ends. Null if there isn't one. */
    fun endsAt(s: State, at: Long): Long? = s.emergencyUntil?.takeIf { at < it }

    /** True if you can start one now. */
    fun canStart(s: State, at: Long): Boolean = s.emergencyReady && !isOn(s, at)

    fun start(s: State, at: Long): State =
        if (!canStart(s, at)) s else s.copy(emergencyUntil = at + s.rules.emergencyHours * Time.HOUR, emergencyReady = false)

    /** Ends the emergency at [at]. Break reminders start over, so you don't get one for time that didn't count. */
    fun end(s: State, at: Long): State =
        if (s.emergencyUntil == null) s else s.copy(emergencyUntil = null, session = s.session?.copy(startedAt = at, lastReminderAt = null),
            site = s.site?.copy(startedAt = at, lastReminderAt = null))

    /** Ends an emergency whose time is up. Count the open app first, so its time lands on the right side. */
    fun expire(s: State, at: Long): State = s.emergencyUntil?.takeIf { it <= at }?.let { end(s, it) } ?: s

    /** Time from [from] to [to] splits here: before this it was in the emergency, and after it counts. */
    fun split(s: State, from: Long, to: Long): Long = s.emergencyUntil?.coerceIn(from, to) ?: from

    fun appMs(s: State, day: Int, pkg: String): Long = s.emergencyUsage[day]?.get(pkg) ?: 0L

    /** Emergency time that day in the apps that count toward your total. */
    fun totalMs(s: State, env: Env, day: Int): Long =
        s.emergencyUsage[day].orEmpty().entries.filter { Usage.counts(s.rules, env, it.key) }.sumOf { it.value }
}
