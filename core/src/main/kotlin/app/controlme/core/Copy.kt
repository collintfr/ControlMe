package app.controlme.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Every word the user sees. Follow the plain language rules in AGENTS.md:
 * talk to "you", use active voice, short sentences, and common words.
 */
object Copy {
    private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val dayFmt = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)

    /** 102 minutes -> "1h 42m". 60 -> "1h". 48 -> "48m". */
    fun minutes(min: Long): String {
        val h = min / 60
        val m = min % 60
        return when {
            h == 0L -> "${m}m"
            m == 0L -> "${h}h"
            else -> "${h}h ${m}m"
        }
    }

    fun duration(ms: Long): String = minutes(ms / Time.MINUTE)
    fun clock(at: Long, zone: ZoneId): String = timeFmt.format(Instant.ofEpochMilli(at).atZone(zone))
    fun date(day: Int): String = dayFmt.format(java.time.LocalDate.ofEpochDay(day.toLong()))

    // Today
    fun usedOf(usedMs: Long, limitMin: Int?) = if (limitMin == null) "${duration(usedMs)} today" else "of ${minutes(limitMin.toLong())}"
    fun left(ms: Long) = "${duration(ms)} left"
    fun nextStep(day: Int, min: Int) = "Your limit drops to ${minutes(min.toLong())} on ${date(day)}."
    fun lockdownStarts(at: Long, zone: ZoneId) = "Sleep lockdown starts at ${clock(at, zone)}"
    fun lockdownUntil(at: Long, zone: ZoneId) = "Only essential apps open until ${clock(at, zone)}."
    fun overridesLeft(left: Int?, budget: Int?) =
        if (left == null || budget == null) "You can use overrides any time." else "${budget - left} of $budget used"
    fun gap(ms: Long) = "ControlMe was off for ${duration(ms)} today. Time in that gap wasn't counted."
    const val NO_LIMIT = "No limit"
    const val NOT_COUNTED = "Not counted"

    // Breather
    const val BREATHE_TITLE = "Take a breath."
    const val BREATHE_SUB = "Breathe in as the circle grows."
    fun opensToday(app: String, n: Int) = when (n) {
        0 -> "This is your first time opening $app today."
        1 -> "You've opened $app 1 time today."
        else -> "You've opened $app $n times today."
    }
    const val STILL_WANT = "Do you still want to open it?"
    fun close(app: String) = "Close $app"
    fun openIn(app: String, sec: Int) = if (sec > 0) "Open $app in $sec seconds" else "Open $app"

    // Blocks
    fun blockTitle(reason: BlockReason, app: String, limitMin: Int?): String = when (reason) {
        BlockReason.Banned -> "You banned $app."
        BlockReason.Lockdown -> "Sleep lockdown is on."
        BlockReason.OutsideAllowedTimes -> "$app is closed right now."
        BlockReason.OpensUsedUp -> "You've opened $app as many times as you planned today."
        BlockReason.NeedsOverride -> "Earn an override to open $app."
        BlockReason.AppLimit -> "You've used your ${limitMin?.let { minutes(it.toLong()) } ?: "time"} on $app."
        BlockReason.DailyTotal -> "You've used your ${limitMin?.let { minutes(it.toLong()) } ?: "time"} for today."
    }

    fun blockBody(reason: BlockReason, opensAgainAt: Long?, zone: ZoneId): String {
        val again = opensAgainAt?.let { clock(it, zone) }
        return when (reason) {
            BlockReason.Banned -> "ControlMe won't open it. Uninstall it to clear it off your phone."
            BlockReason.Lockdown -> if (again != null) "Only essential apps open until $again." else "Only essential apps open now."
            BlockReason.OutsideAllowedTimes -> if (again != null) "It opens again at $again." else "It opens again at its next allowed time."
            BlockReason.OpensUsedUp, BlockReason.AppLimit -> "It opens again at ${again ?: "12:00 AM"}."
            BlockReason.NeedsOverride -> "You chose to earn every open of this app."
            BlockReason.DailyTotal -> "Apps that count toward your total are paused until ${again ?: "12:00 AM"}. Other apps still work."
        }
    }

    const val NEED_MORE = "Need more time?"
    fun earnOverride(left: Int?) = when (left) {
        null -> "Earn an override. Every override takes the same effort."
        0 -> "You've used all your overrides this week. They come back on Monday."
        1 -> "Earn an override. You have 1 left this week."
        else -> "Earn an override. You have $left left this week."
    }
    const val CHOOSE_TIME_AFTER = "When you finish, you choose how much time you need."
    const val UNINSTALL = "Uninstall"

    // Challenges
    fun challengeName(k: ChallengeKind) = when (k) {
        ChallengeKind.Reason -> "Write your reason"
        ChallengeKind.Slider -> "Move the slider"
        ChallengeKind.TapOrder -> "Tap numbers in order"
    }
    fun challengeHint(k: ChallengeKind, s: OverrideSettings) = when (k) {
        ChallengeKind.Reason -> "${s.reasonWords} words, no pasting"
        ChallengeKind.Slider -> "Hit the number ${s.sliderRounds} times"
        ChallengeKind.TapOrder -> "1 to 25, ${s.tapRounds} rounds"
    }
    fun whyNeed(app: String) = "Why do you need $app right now?"
    fun wordCount(c: Challenges.ReasonCheck) = "${c.counted} of ${c.needed} words"
    const val REASON_RULES = "You can't paste here. Words that repeat too often don't count."
    fun reasonProblem(p: Challenges.ReasonProblem) = when (p) {
        Challenges.ReasonProblem.TooShort -> "Keep writing."
        Challenges.ReasonProblem.Pasted -> "You pasted text. Please type your reason."
        Challenges.ReasonProblem.Repetitive -> "Too many words repeat. Please explain in your own words."
    }
    const val UNLOCK_FOR = "Unlock for"
    const val PICK_ANY = "Pick the time you need."
    fun round(n: Int, of: Int) = "Round $n of $of"
    const val STOP_ON = "Stop the slider on"
    fun letGo(n: Int) = "Let go when the slider shows $n. If you miss, you get a new number."
    fun nextTap(n: Int) = "Next: $n"
    const val TAP_RULES = "A wrong tap starts this round over. The numbers move each round."
    fun unlock(app: String) = "Unlock $app"
    const val CANCEL = "Cancel"

    // Lockdown
    const val LOCKDOWN_ON = "Sleep lockdown is on"
    fun lockdownEnds(endsAt: Long, now: Long, zone: ZoneId) = "Ends at ${clock(endsAt, zone)} · ${duration(endsAt - now)} left"
    const val STILL_OPEN = "These apps still open"
    const val EMERGENCY = "Emergency calls always work."
    const val END_EARLY = "End lockdown early"
    const val END_EARLY_NOTE = "Ending early takes an override."
    fun lockdownSoon(at: Long, zone: ZoneId) = "Sleep lockdown starts at ${clock(at, zone)}. Start winding down."
    fun lockdownStarted(endsAt: Long, zone: ZoneId) = "Sleep lockdown is on until ${clock(endsAt, zone)}. Only essential apps open."

    // Break reminders
    fun breakReminder(app: String, min: Int) = "You've been on $app for ${minutes(min.toLong())}. Time for a break?"

    // Rules and changes
    const val LOOSER_WAIT = "Looser rules start in 24 hours. Stricter rules start right away."
    fun looserWait(hours: Int) = "Looser rules start in $hours hours. Stricter rules start right away."
    const val WAITING = "Waiting to start"
    fun startsAt(at: Long, zone: ZoneId) = "Starts ${dayFmtShort(at, zone)} at ${clock(at, zone)}."
    const val START_NOW = "Start now with an override"
    private fun dayFmtShort(at: Long, zone: ZoneId) = DateTimeFormatter.ofPattern("EEEE", Locale.US).format(Instant.ofEpochMilli(at).atZone(zone))

    // Guard
    const val GUARD_TITLE = "ControlMe guards this page"
    const val GUARD_BODY = "Changes here could turn off your limits. To keep going, earn an override."
    const val GO_BACK = "Go back"
    const val EARN = "Earn an override"
    fun overridesLeftLine(left: Int?) = when (left) {
        null -> "Overrides have no weekly limit."
        1 -> "You have 1 override left this week."
        else -> "You have $left overrides left this week."
    }

    // Banned install
    fun bannedInstalled(app: String) = "You banned $app. Tap to uninstall it."

    // Updates
    const val UP_TO_DATE = "You have the newest version."
    const val CANT_CHECK = "Can't check for updates right now. Try again later."
    fun updateReady(v: String) = "Version $v is ready"
    fun youHave(v: String) = "You have $v"
    const val UPDATE = "Update"
    const val CHECK_NOW = "Check now"
    const val DOWNLOAD_FAILED = "The download didn't finish. Try again later."
    const val BAD_FILE = "The update file didn't match. ControlMe didn't install it."

    // Protection
    const val PROTECTION_OFF = "ControlMe can't see which app is open. Turn on Accessibility for ControlMe."
}
