package app.controlme.core

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * Every word the user sees. Follow the plain language rules in AGENTS.md:
 * talk to "you", use active voice, short sentences, and common words.
 */
object Copy {
    private fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern, Locale.US)
    private val time = format("h:mm a")
    private val fullDate = format("EEEE, MMM d")
    private val shortDate = format("MMM d")
    private val numericDate = format("M/d")
    private val weekday = format("EEEE")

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

    fun minutes(min: Int): String = minutes(min.toLong())
    fun aDay(min: Int) = "${minutes(min)} a day"
    fun duration(ms: Long): String = minutes(ms / Time.MINUTE)
    fun clock(at: Long, zone: ZoneId): String = time.format(Time.zoned(at, zone))
    fun date(day: Int): String = fullDate.format(Time.date(day))

    // Today
    fun usedOf(limitMin: Int?) = if (limitMin == null) "used today" else "of ${minutes(limitMin)}"
    fun left(ms: Long) = "${duration(ms)} left"
    fun over(ms: Long) = "${duration(ms)} over"
    /** With [pace], the limit isn't certain yet: it can drop further. */
    fun nextStep(day: Int, min: Int, pace: Boolean) = "Your limit drops to ${minutes(min)}${if (pace) " or less" else ""} on ${date(day)}."
    fun lockdownStarts(at: Long, zone: ZoneId) = "Sleep lockdown starts at ${clock(at, zone)}"
    fun lockdownUntil(at: Long, zone: ZoneId) = "Only essential apps open until ${clock(at, zone)}."
    fun overridesLeft(left: Int?, budget: Int?) =
        if (left == null || budget == null) NO_LIMIT else "${budget - left} of $budget used"
    fun bankName(b: Bank) = when (b) {
        Bank.Apps -> "App overrides"
        Bank.Rules -> "Rule overrides"
    }
    fun bankHelp(b: Bank) = when (b) {
        Bank.Apps -> "Open an app or feed, or end lockdown early"
        Bank.Rules -> "Start a waiting change now, or open a guarded page"
    }
    private fun bankCount(b: Bank, n: Int) = "$n ${if (b == Bank.Apps) "app" else "rule"} override${if (n == 1) "" else "s"}"
    fun gap(ms: Long) = "ControlMe was off for ${duration(ms)} today. Time in that gap wasn't counted."
    const val NO_LIMIT = "No limit"

    // Parts of apps
    const val PARTS = "Parts of apps"
    const val PARTS_TITLE = "Block parts of apps"
    const val PARTS_SUB = "Close a video feed, and keep the rest of the app."
    const val PARTS_HOW = "When you open a blocked feed, ControlMe goes back for you. In TikTok, it covers the video instead."
    const val PARTS_NOTE = "An app update can change its screens, and then its feed may open until ControlMe is updated."
    const val PARTS_NONE = "None of your apps have a part ControlMe can block. It works with Instagram, YouTube, TikTok, Facebook, and Snapchat."
    const val PARTS_YOUR_APPS = "Your apps"
    const val PARTS_TOGETHER = "All feeds together"
    const val PARTS_TOGETHER_HELP = "These rules apply to every feed. Time in all of them adds up."
    const val FEED_TIMER = "Floating timer"
    const val FEED_TIMER_SUB = "Shows your time while you watch. Drag it to move it."
    const val FEED_BLOCK = "Block it"
    const val FEED_BLOCK_SUB = "Closes every time you open it"
    const val FEED_INTERVAL = "Time per interval"
    const val FEED_INTERVAL_ALLOW = "Time you can watch"
    const val FEED_INTERVAL_EVERY = "In every"
    const val FEED_TIMES = "Blocked times"
    const val FEED_ADD_TIME = "Add another time"
    const val FEED_STORIES = "Include Stories"
    const val FEED_STORIES_SUB = "Stories follow these rules too"
    const val FEED_MESSAGES = "Allow videos people send you"
    const val FEED_MESSAGES_SUB = "Videos in your messages still play"
    const val FEED_CLOSED_NOW = "Closed now"
    const val REMOVE = "Remove"
    fun feedName(f: Feed?): String = when (f) {
        null -> "All feeds"
        Feed.REELS -> "Reels"
        Feed.INSTAGRAM_LITE -> "Reels in Instagram Lite"
        Feed.SHORTS -> "Shorts"
        Feed.TIKTOK -> "TikTok videos"
        Feed.TIKTOK_LITE -> "TikTok Lite videos"
        Feed.FACEBOOK -> "Facebook Reels"
        Feed.FACEBOOK_LITE -> "Reels in Facebook Lite"
        Feed.SNAPCHAT -> "Spotlight"
    }
    const val FEED_CLOSED_BODY = "Earn an override to open it for a while."
    const val LICENSE = "ControlMe is free software under the GNU GPL, version 3. It uses code from Scrolless to find video feeds."
    fun partCardTitle(f: Feed) = "Block ${feedName(f)}"
    fun partCardSub(f: Feed, r: FeedRules) = if (r.active) feedSummary(r, f).replaceFirstChar { it.uppercase() } else "Close this part, and keep the rest of the app"
    fun ruleCount(n: Int) = if (n == 1) "1 set" else "$n set"
    fun openFeedFor(f: Feed, minutes: Int) = "Open ${feedName(f)} for ${minutes(minutes)}"
    fun feedToday(ms: Long) = "${duration(ms)} today"
    fun feedInterval(i: FeedInterval) = "${minutes(i.allowMin)} in every ${minutes(i.everyMin)}"
    /** The mark on apps that have a feed: what's set, or that you can block it. */
    fun feedMark(f: Feed, r: FeedRules) = if (r.active) "${feedName(f)}: ${feedSummary(r, f)}" else "You can block ${feedName(f)}"
    fun feedSummary(r: FeedRules, f: Feed?): String {
        if (!r.active) return "no rules"
        val parts = if (r.blocked) listOf("blocked") else listOfNotNull(
            r.dailyLimitMin?.let { aDay(it) },
            r.interval?.let { feedInterval(it) },
            r.blockedTimes.takeIf { it.isNotEmpty() }?.let { w -> "closed " + w.joinToString(transform = ::span) },
        )
        return (parts + listOfNotNull(if (r.includeStories && (f == null || f.hasStories)) "with Stories" else null)).joinToString(", ")
    }
    fun feedBlockTitle(f: Feed, story: Boolean) = if (story) "Stories are closed." else when (f) {
        Feed.SHORTS, Feed.REELS, Feed.FACEBOOK, Feed.INSTAGRAM_LITE, Feed.FACEBOOK_LITE, Feed.TIKTOK, Feed.TIKTOK_LITE -> "${feedName(f)} are closed."
        Feed.SNAPCHAT -> "Spotlight is closed."
    }
    fun feedBlockBody(b: FeedBlock, zone: ZoneId): String {
        val again = b.opensAgainAt?.let { " Opens again at ${clock(it, zone)}." } ?: ""
        return when (b.reason) {
            FeedBlockReason.Blocked -> "You chose to block this."
            FeedBlockReason.BlockedTime -> "This is a blocked time.$again"
            FeedBlockReason.DailyLimit -> "You've used your ${minutes(b.rules.dailyLimitMin ?: 0)} today.$again"
            FeedBlockReason.Interval -> "You've used your ${minutes(b.rules.interval?.allowMin ?: 0)}.$again"
        }
    }

    // Trends
    const val TRENDS = "Trends"
    const val TRENDS_SUB = "Apps that count toward your daily total"
    const val TRENDS_NOT_YET = "ControlMe needs a few full days of use to work out an average."
    const val LAST_14_DAYS = "14 days"
    const val LAST_8_WEEKS = "8 weeks"
    const val TAP_A_BAR = "Tap a bar to see it."
    const val TREND_LIMIT_KEY = "White line: your limit"
    const val BIGGEST_CHANGES = "Biggest changes this week"
    const val SEE_TRENDS = "See trends"
    fun trendChange(c: Compared): String {
        val d = c.changeMs ?: return "Average for the last 7 days. ControlMe can compare weeks after about 2 weeks of use."
        val m = abs(d) / Time.MINUTE
        return when {
            m == 0L -> "Average for the last 7 days. About the same as the week before."
            d < 0 -> "Average for the last 7 days. Down ${minutes(m)} a day from the week before."
            else -> "Average for the last 7 days. Up ${minutes(m)} a day from the week before."
        }
    }
    fun trendPoint(p: UsePoint, weeks: Boolean, today: Int): String {
        val used = p.usedMs?.let { duration(it) }
        return when {
            weeks -> "Week of ${shortDate(p.day)}: " + (used?.let { "$it a day" } ?: "no full days yet")
            p.day == today -> "Today so far: ${used ?: "0m"}"
            else -> "${date(p.day)}: ${used ?: "no record"}"
        } + if (p.emergencyMs >= Time.MINUTE) ", and ${inEmergency(p.emergencyMs)}" else ""
    }
    fun trendLimit(min: Int) = "Limit: ${aDay(min)}"
    fun trendTick(day: Int, weeks: Boolean): String =
        if (weeks) numericDate.format(Time.date(day)) else dayLetters[Time.dow(day) - 1]
    fun shortDate(day: Int): String = shortDate.format(Time.date(day))
    fun appWas(a: AppChange) = "${duration(a.nowMs)} a day, was ${duration(a.beforeMs)}"
    fun changeShort(ms: Long): String = (if (ms < 0) "↓ " else "↑ ") + duration(abs(ms))

    // Breather
    const val BREATHE_TITLE = "Take a breath."
    const val BREATHE_SUB = "Breathe in as the circle grows."
    fun opensToday(app: String, n: Int) = when (n) {
        0 -> "This is your first time opening $app today."
        1 -> "You've opened $app 1 time today."
        else -> "You've opened $app $n times today."
    }
    const val STILL_WANT = "Do you still want to open it?"
    fun usedToday(ms: Long) = "${duration(ms)} today"
    fun close(app: String) = "Close $app"
    fun openIn(app: String, sec: Int) = if (sec > 0) "Open $app in $sec seconds" else "Open $app"

    // Blocks
    private fun allowed(limitMin: Int?) = limitMin?.let(::minutes) ?: "time"
    fun blockTitle(reason: BlockReason, app: String, limitMin: Int?, group: String? = null): String = when (reason) {
        BlockReason.Banned -> "You banned $app."
        BlockReason.Lockdown -> "Sleep lockdown is on."
        BlockReason.OutsideAllowedTimes -> "$app is closed right now."
        BlockReason.OpensUsedUp -> "You've opened $app as many times as you planned today."
        BlockReason.NeedsOverride -> "Earn an override to open $app."
        BlockReason.AppLimit -> "You've used your ${allowed(limitMin)} on $app."
        BlockReason.DailyTotal -> "You've used your ${allowed(limitMin)} for today."
        BlockReason.GroupLimit -> "You've used your ${allowed(limitMin)} on ${group ?: app}."
    }

    /** The title for a block. [label] names an app or website. A category's limit names the category, but its block names the website. */
    fun blockTitle(e: Effect.Block, limitMin: Int?, group: String?, label: (String) -> String): String {
        val site = Sites.isSite(e.pkg)
        if (site && e.reason == BlockReason.Banned) return "You blocked ${label(e.pkg)}."
        val countsRule = e.reason == BlockReason.AppLimit || e.reason == BlockReason.OpensUsedUp
        return blockTitle(e.reason, label(if (site && countsRule) e.rule else e.pkg), limitMin, group)
    }

    fun blockBody(reason: BlockReason, opensAgainAt: Long?, zone: ZoneId, site: Boolean = false): String {
        if (site) siteBlockBody(reason)?.let { return it }
        val again = opensAgainAt?.let { clock(it, zone) }
        val tomorrow = again ?: hm(0)
        return when (reason) {
            BlockReason.Banned -> "ControlMe won't open it. Uninstall it to clear it off your phone."
            BlockReason.Lockdown -> if (again != null) "Only essential apps open until $again." else "Only essential apps open now."
            BlockReason.OutsideAllowedTimes -> if (again != null) "It opens again at $again." else "It opens again at its next allowed time."
            BlockReason.OpensUsedUp, BlockReason.AppLimit -> "It opens again at $tomorrow."
            BlockReason.NeedsOverride -> "You chose to earn every open of this app."
            BlockReason.DailyTotal -> "Apps that count toward your total are paused until $tomorrow. Essential and Not counted apps still open."
            BlockReason.GroupLimit -> "The apps in this group share one limit. They open again at $tomorrow."
        }
    }

    /** What's different for a website. Null if the words for apps fit. */
    private fun siteBlockBody(reason: BlockReason): String? = when (reason) {
        BlockReason.Banned -> "ControlMe covers it until you change its rules."
        BlockReason.NeedsOverride -> "You chose to earn every visit to this website."
        else -> null
    }

    const val NEED_MORE = "Need more time?"
    fun earnOverride(left: Int?, bank: Bank) = when (left) {
        null -> "Earn an override. Every override takes the same effort."
        0 -> "You've used all your ${bankName(bank).lowercase()} this week. They come back on Monday."
        else -> "Earn an override. You have ${bankCount(bank, left)} left this week."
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
    /** [what] names the app, feed, or page you want to open. */
    fun whyNeed(target: OverrideTarget, what: String) = "Why do you need ${when (target) {
        OverrideTarget.Lockdown -> "to end lockdown"
        is OverrideTarget.Pending -> "this change"
        else -> what
    }} right now?"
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
    const val DONE = "Done"
    const val START_OVER = "Start over"
    const val CHALLENGE_DONE = "Challenge done."
    const val OTHER = "Other"
    const val SETTINGS_WHAT = "ControlMe's settings"
    fun endLockdownFor(min: Int) = "End lockdown for ${minutes(min)}"
    fun openSettingsFor(min: Int) = "Open settings for ${minutes(min)}"

    // Lockdown
    const val LOCKDOWN_ON = "Sleep lockdown is on"
    fun lockdownEnds(endsAt: Long, now: Long, zone: ZoneId) = "Ends at ${clock(endsAt, zone)} · ${duration(endsAt - now)} left"
    const val CALLS_ALWAYS_WORK = "Emergency calls always work."
    const val END_EARLY = "End lockdown early"
    fun lockdownSoon(at: Long, zone: ZoneId) = "Sleep lockdown starts at ${clock(at, zone)}. Start winding down."
    fun lockdownStarted(endsAt: Long, zone: ZoneId) = "Sleep lockdown is on until ${clock(endsAt, zone)}. Only essential apps open."

    // Websites
    const val WEBSITES = "Websites"
    const val WEBSITE = "Website"
    const val YOUR_WEBSITES = "Your websites"
    const val SITE_CATEGORIES = "Categories"
    const val YOUR_BROWSERS = "Your browsers"
    const val ADD_WEBSITE = "+ Add a website"
    const val WEBSITE_ADDRESS = "Address, like reddit.com"
    const val NOT_A_WEBSITE = "Enter a website's address, like reddit.com."
    const val NO_WEBSITES = "No websites yet. Add one to set its rules."
    const val SITES_NOTE = "ControlMe reads your browser's address bar to see which website is open. It keeps only the name of websites you set rules for. " +
        "It can't see websites that open inside other apps."
    fun siteCategory(c: SiteCategory) = when (c) {
        SiteCategory.Adult -> "Adult websites"
        SiteCategory.Social -> "Social media websites"
        SiteCategory.Gambling -> "Gambling websites"
    }
    /** "site:reddit.com" -> "reddit.com". "sites:adult" -> "Adult websites". */
    fun siteName(key: String) = Sites.category(key)?.let(::siteCategory) ?: key.removePrefix(Sites.SITE)
    fun categoryHelp(c: SiteCategory) = when (c) {
        SiteCategory.Adult -> "Covers about 311,000 websites."
        SiteCategory.Social -> "Covers about 8,000 websites, like Reddit, Instagram, TikTok, and X. It doesn't include YouTube or Discord, so add those yourself."
        SiteCategory.Gambling -> "Covers about 77,000 websites."
    } + " The list comes from HaGeZi's DNS blocklists. ControlMe updates it each week."
    fun siteHelp(site: String) = "These rules cover $site and everything under it, like www.$site."
    const val SITE_TIME = "Time here is part of your browser's time, so your daily total counts it once."
    const val SITE_NORMAL = "This has no rules."
    const val SITE_CONTROLLED = "You choose when and how long it can be open."
    const val SITE_BLOCKED = "ControlMe covers it every time you open it."
    const val BLOCKED = "Blocked"
    const val FOLLOW_GROUP = "Follow group"
    const val FOLLOW_GROUP_HELP = "It follows its group's rules."
    const val WAIT_EVERY_VISIT = "Wait before each visit"
    const val EARN_EVERY_VISIT = "Earn every visit"
    const val VISITS_PER_DAY = "Visits per day"
    const val ALLOWED_WEBSITES = "Websites to allow"
    const val ALLOWED_WEBSITES_HELP = "This category's rules leave these alone."
    const val REMOVE_WEBSITE = "Remove this website"
    fun pickGroup(name: String?) = name ?: "Not in a group. Pick one to share its rules and limit with your apps."
    const val SITE_GROUP = "Group"
    fun siteFollowsGroup(name: String) = "It follows $name's rules. Set its own rules below to replace them."
    fun siteSummary(r: AppRules, plan: Boolean) = when (r.group) {
        Group.Controlled -> rulesSummary(r, plan)
        Group.Banned -> BLOCKED
        else -> SITE_NORMAL
    }
    fun browserStatus(works: Boolean?) = when (works) {
        true -> "Works"
        false -> "ControlMe can't read this browser, so website rules don't work in it"
        null -> "Not checked yet. Open a website in it once."
    }
    const val CANT_READ_BROWSER = "Website rules are off here"
    fun cantReadBrowser(browser: String) = "ControlMe can't read the address bar in $browser, so your website rules don't work in it. Try another browser."
    fun closeSite(hasBar: Boolean) = if (hasBar) "To leave, go back or enter another address." else "To leave, go back."

    // Emergency
    const val EMERGENCY_BUTTON = "Emergency"
    fun hours(n: Int) = if (n == 1) "1 hour" else "$n hours"
    fun emergencySub(hours: Int) = "Turns off every limit for ${hours(hours)}. You can use it once."
    fun emergencyAskTitle(hours: Int) = "Turn everything off for ${hours(hours)}?"
    val EMERGENCY_POINTS = listOf(
        "Every app, website, and feed opens. There's no lockdown and there are no reminders.",
        "ControlMe records your time, but it doesn't count toward any limit.",
        "You can use this once. To get it back, you must spend 1 app override.",
        "ControlMe still guards its own Settings page, and looser rules still wait.",
    )
    const val EMERGENCY_START = "Start the emergency"
    fun emergencyUntil(at: Long, now: Long, zone: ZoneId) =
        "Emergency until ${clock(at, zone)}" + if (Time.day(at, zone) == Time.day(now, zone)) "" else " on ${weekday.format(Time.zoned(at, zone))}"
    fun widgetEmergencyUntil(at: Long, zone: ZoneId) = "Emergency until ${clock(at, zone)}"
    const val EMERGENCY_ON_BODY = "Every limit is off. Your time is recorded, but it doesn't count."
    const val EMERGENCY_END = "End now"
    const val EMERGENCY_USED = "You've used your emergency"
    fun emergencyUsedBody(canEarn: Boolean, left: Int?) = when {
        canEarn -> "Spend 1 app override to get it back, so it's ready when you need it."
        left == 0 -> "You need 1 app override to get it back, and you have none left. They come back on Monday."
        else -> "You need 1 app override to get it back. Turn on a way to earn one in Settings."
    }
    const val EMERGENCY_GET_BACK = "Get your emergency back"
    const val EMERGENCY_WHAT = "your emergency back"
    const val EMERGENCY_LENGTH = "Emergency length"
    fun inEmergency(ms: Long) = "${duration(ms)} in an emergency"

    // Break reminders
    fun breakReminder(app: String, min: Int) = "You've been on $app for ${minutes(min)}. Time for a break?"

    // Rules and changes
    fun looserWait(min: Int) = "Looser rules start in ${minutes(min)}. Stricter rules start right away."
    const val WAITING = "Waiting to start"
    fun startsAt(at: Long, zone: ZoneId) = "Starts ${dayAndTime(at, zone)}."
    fun clockIsOff(at: Long, zone: ZoneId) =
        "Your phone's clock doesn't match ControlMe's time, ${dayAndTime(at, zone)}. Limits and waits follow ControlMe's time. " +
            "To match them, turn on automatic date and time in Android Settings."
    fun newZone(at: Long, zone: ZoneId) = "You changed your phone's time zone. ControlMe switches to it ${dayAndTime(at, zone)}."
    /** What still applies until a waiting change starts. */
    fun until(at: Long, zone: ZoneId, now: String) = "Until ${dayAndTime(at, zone)}: $now"
    fun nowIs(value: String) = "Now: $value"
    fun willBe(value: String) = "Will be: $value"
    const val OPENS_IN_LOCKDOWN_NOT_YET = "doesn't open during lockdown"
    fun stillInGroup(apps: List<String>) = "this group's rules still cover ${apps.joinToString()}"
    fun planValue(p: StepDownPlan?) = p?.let { "Starts at ${aDay(it.startMin)}, stops at ${minutes(it.floorMin)}" } ?: NO_PLAN

    /** The value an edit sets, like "1h a day". Null if it's too long to say in one line. */
    fun value(e: Edit): String? = when (e) {
        is Edit.SetApp -> if (Sites.isSite(e.pkg)) siteSummary(e.rules, false) else rulesSummary(e.rules, false)
        is Edit.SetDailyTotal -> e.minutes?.let(::aDay) ?: NO_LIMIT
        is Edit.SetTotalPlan -> planValue(e.plan)
        is Edit.SetAppPlan -> planValue(e.plan)
        is Edit.SetLockdown -> lockdownValue(e.lockdown)
        is Edit.SetBreakReminder -> e.minutes?.let(::every) ?: OFF
        is Edit.SetLoosenDelay -> minutes(e.minutes)
        is Edit.SetGroup -> e.group?.let { groupSummary(it.rules, it.mode, it.apps.size) } ?: "No group"
        is Edit.SetFeed -> feedSummary(e.rules, e.feed).replaceFirstChar(Char::uppercase)
        is Edit.SetSiteExceptions -> e.sites.sorted().joinToString().ifEmpty { NONE }
        is Edit.SetEmergencyHours -> hours(e.hours)
        is Edit.SetGuard -> onOff(e.on)
        is Edit.SetFeedTimer -> onOff(e.on)
        is Edit.SetGrace -> onOff(e.on)
        is Edit.SetOverrides, is Edit.ResetAll -> null
    }
    const val NONE = "None"
    fun onOff(on: Boolean) = if (on) "On" else OFF
    fun dayList(days: Set<Int>) = if (days.size == 7) "every day" else days.sorted().joinToString { dayNames[it - 1].take(3) }.ifEmpty { "no days" }
    fun lockdownValue(l: Lockdown) = if (l.enabled) "${span(l.window)}, ${dayList(l.days)}" else OFF
    const val START_NOW = "Start now with an override"
    private fun dayAndTime(at: Long, zone: ZoneId) = "${weekday.format(Time.zoned(at, zone))} at ${clock(at, zone)}"

    /** One line about a waiting change, like "YouTube: new rules". */
    fun describe(e: Edit, label: (String) -> String): String = when (e) {
        is Edit.SetApp -> "${label(e.pkg)}: " + when (e.rules.group) {
            Group.Normal -> "remove rules"
            Group.Controlled -> "new rules"
            Group.Banned -> if (Sites.isSite(e.pkg)) "block" else "ban"
            Group.NotCounted -> "stop counting"
            Group.Essential -> "make essential"
        }
        is Edit.SetDailyTotal -> "Daily total: " + (e.minutes?.let { minutes(it) } ?: "no limit")
        is Edit.SetTotalPlan -> if (e.plan == null) "Stop the step-down plan" else "New step-down plan"
        is Edit.SetAppPlan -> "${label(e.pkg)}: " + if (e.plan == null) "stop the step-down plan" else "new step-down plan"
        is Edit.SetLockdown -> if (e.lockdown.enabled) "New sleep lockdown times" else "Turn off sleep lockdown"
        is Edit.SetOverrides -> "New override settings"
        is Edit.SetBreakReminder -> "Break reminder: " + (e.minutes?.let { "every ${minutes(it)}" } ?: "off")
        is Edit.SetLoosenDelay -> "Wait for looser rules: ${minutes(e.minutes)}"
        is Edit.SetGrace -> if (e.on) "Turn on the grace period" else "Turn off the grace period"
        is Edit.SetGroup -> e.group?.let { "${it.name}: new rules" } ?: "Remove a group"
        is Edit.ResetAll -> "Reset ControlMe and start setup again"
        is Edit.SetFeed -> "${feedName(e.feed)}: " + feedSummary(e.rules, e.feed)
        is Edit.SetFeedTimer -> if (e.on) "Show the feed timer" else "Hide the feed timer"
        is Edit.SetSiteExceptions -> "${siteCategory(e.category)}: new list of allowed websites"
        is Edit.SetEmergencyHours -> "Emergency length: ${hours(e.hours)}"
        is Edit.SetGuard -> if (e.on) "Guard ControlMe in Settings" else "Stop guarding ControlMe in Settings"
    }

    /** A short summary of an app's rules for lists. */
    fun rulesSummary(r: AppRules, plan: Boolean): String = when (r.group) {
        Group.Normal -> "No rules · Counts toward your total"
        Group.Banned -> "Blocks on open · Asks you to uninstall"
        Group.NotCounted -> "Doesn't count toward your total"
        Group.Essential -> "Always opens, even in lockdown · Counts toward your total"
        Group.Controlled -> buildList {
            r.dailyLimitMin?.let { add(aDay(it) + if (plan) ", stepping down" else "") }
            r.breatherSec?.let { add("Wait ${it}s before opening") }
            if (r.allowedTimes.isNotEmpty()) add("Only " + r.allowedTimes.joinToString { "${hm(it.start)}–${hm(it.end)}" })
            r.maxOpensPerDay?.let { add("Up to $it opens a day") }
            if (r.overrideEveryOpen) add("Earn every open with an override")
            r.breakReminderMin?.let { add("Break every ${minutes(it)}") }
            if (!r.countsTowardTotal) add("Not counted")
        }.joinToString(" · ").ifEmpty { "No rules turned on yet" }
    }

    /** 1140 -> "7:00 PM". */
    fun hm(minuteOfDay: Int): String = time.format(LocalTime.of(minuteOfDay / 60, minuteOfDay % 60))

    val dayNames = DayOfWeek.entries.map { it.getDisplayName(TextStyle.FULL, Locale.US) }
    val dayLetters = dayNames.map { it.take(1) }

    // Guard
    const val GUARD_TITLE = "ControlMe guards this page"
    const val GUARD_BODY = "Changes here could turn off your limits. To keep going, earn an override."
    const val GO_BACK = "Go back"
    const val EARN = "Earn an override"
    fun overridesLeftLine(left: Int?, bank: Bank) = when (left) {
        null -> "${bankName(bank)} have no weekly limit."
        else -> "You have ${bankCount(bank, left)} left this week."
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

    // Strings with values, used in the app screens
    fun every(min: Int): String = "Every ${minutes(min)}"
    fun span(w: TimeWindow): String = "${hm(w.start)} to ${hm(w.end)}"
    fun remindBefore(min: Int): String = "A notice ${minutes(min)} before lockdown starts"
    fun lockdownDelayNote(min: Int): String = "Shorter or fewer lockdowns start in ${minutes(min)}. Longer ones start right away."
    fun version(v: String): String = "Version $v"
    fun removeAllRules(label: String): String = "Remove all rules for $label"
    fun planNow(limitMin: Int, floorMin: Int): String = "Now ${aDay(limitMin)}, stopping at ${minutes(floorMin)}"
    fun planNextStep(day: Int, min: Int, pace: Boolean): String = "Next step: ${date(day)} → ${aDay(min)}${if (pace) " or less" else ""}"
    fun planFinish(day: Int, floorMin: Int, pace: Boolean): String =
        "You reach ${minutes(floorMin)} ${if (pace) "by" else "on"} ${date(day)} if no step is skipped."
    fun weeks(n: Int): String = if (n == 1) "1 week" else "$n weeks"
    fun eachWeek(amount: String): String = "$amount each week"
    fun showAll(n: Int): String = "Show all $n"
    fun appsUsed(n: Int): String = if (n == 1) "1 app used" else "$n apps used"
    fun pauseHelp(days: Int): String = "Skip next week's step if I go over my limit on $days or more days."
    fun stopLine(floorMin: Int): String = "Green line: stop at ${minutes(floorMin)}"
    fun openedOf(opens: Int, max: Int): String = "Opened $opens of $max times"
    fun endsAt(at: Long, zone: ZoneId): String = "Ends ${clock(at, zone)}"
    fun widgetLockdownUntil(at: Long, zone: ZoneId): String = "Lockdown until ${clock(at, zone)}"
    fun lockdownAt(at: Long, zone: ZoneId): String = "Lockdown at ${clock(at, zone)}"

    // App screens
    const val TIME_FOR_A_BREAK = "Time for a break?"
    const val SLEEP_LOCKDOWN_SOON = "Sleep lockdown soon"
    const val BANNED_APP_INSTALLED = "Banned app installed"
    const val NO_OVERRIDES_LEFT = "No overrides left"
    const val REMINDERS = "Reminders"
    const val BREAK_REMINDERS_AND_SLEEP_LOCKDOWN = "Break reminders and sleep lockdown notices."
    const val ALERTS = "Alerts"
    const val BANNED_APPS_YOU_INSTALLED_AND = "Banned apps you installed, and problems with ControlMe."
    const val UPDATES = "Updates"
    const val NEW_VERSIONS_OF_CONTROLME = "New versions of ControlMe."
    const val SAVE = "Save"
    const val STARTS = "Starts"
    const val ENDS = "Ends"
    const val TODAY = "Today"
    const val APPS = "Apps"
    const val PLAN = "Plan"
    const val SETTINGS = "Settings"
    const val RULES_TURN_ON_ANY_YOU = "Rules · Turn on any you want"
    const val DAILY_TIME_LIMIT = "Daily time limit"
    const val OFF = "Off"
    const val WAIT_GRACE = "If you go back within 1 minute of leaving, you don't wait again."
    const val WAIT_BEFORE_OPENING = "Wait before opening"
    const val ALLOWED_TIMES = "Allowed times"
    const val ANY_TIME = "Any time"
    const val OPENS_PER_DAY = "Opens per day"
    const val EARN_EVERY_OPEN = "Earn every open"
    const val NEEDS_AN_OVERRIDE_EACH_TIME = "Needs an override each time"
    fun secondsEachTime(sec: Int) = "$sec seconds each time"
    fun seconds(sec: Int) = "$sec seconds"
    fun upToTimes(n: Int) = "Up to $n times"
    fun times(n: Int) = "$n times"
    fun days(n: Int) = "$n days"
    fun rounds(n: Int) = "$n rounds"
    fun words(n: Int) = "$n words"
    fun usedOfLimit(usedMs: Long, limitMin: Int?) = duration(usedMs) + (limitMin?.let { " of ${minutes(it)}" } ?: "")
    const val BREAK_REMINDER = "Break reminder"
    const val COUNTS_TOWARD_DAILY_TOTAL = "Counts toward daily total"
    const val ADDS_TO_YOUR_DAILY_TOTAL = "Adds to your daily total"
    const val DOESN_T_ADD_TO_YOUR = "Doesn't add to your total"
    const val STEP_DOWN_PLAN = "Step-down plan"
    const val ON_THIS_APP_S_LIMIT = "On: this app's limit drops each week"
    const val OFF_LOWER_THIS_APP_S = "Off: lower this app's limit each week"
    const val SEARCH_APPS = "Search apps"
    const val ALL = "All"
    const val SLEEP_LOCKDOWN = "Sleep lockdown"
    const val TURN_ON_SLEEP_LOCKDOWN = "Turn on sleep lockdown"
    const val ONLY_ESSENTIAL_APPS_OPEN_DURING = "Only essential apps open during these hours"
    const val DAYS = "Days"
    const val THE_DAYS_LOCKDOWN_STARTS_ON = "The days lockdown starts on."
    const val TIMES = "Times"
    const val REMIND_ME_BEFORE = "Remind me before"
    const val NO_REMINDER = "No reminder"
    const val APPS_THAT_STILL_OPEN = "Apps that still open"
    const val NO_ESSENTIAL_APPS_YET_YOUR = "No essential apps yet. Your phone app always works."
    const val ADD_AN_APP = "+ Add an app"
    const val LOCKDOWN_TIMES = "Lockdown times"
    const val ADD_AN_ESSENTIAL_APP = "Add an essential app"
    const val DAILY_TOTAL = "Daily total"
    const val EACH_APP = "Each app"
    const val SET_AN_APP_TO_CONTROLLED = "Set an app to Controlled on the Apps tab to give it a plan."
    const val NO_PLAN = "No plan"
    const val STEP_DOWN_A_LITTLE_EACH = "Step down a little each week"
    const val YOUR_LIMIT_DROPS_ON_THE = "Your limit drops on the same day each week until it reaches a stopping point. Small steps are easier to keep."
    const val START_A_PLAN = "Start a plan"
    const val DAILY_LIMIT_BY_WEEK = "Daily limit by week"
    const val YOU_VE_REACHED_YOUR_STOPPING = "You've reached your stopping point."
    const val START_AT = "Start at"
    const val STEP_DOWN_BY = "Step down by"
    const val HOW_TO_STEP_DOWN = "How to step down"
    const val STEP_PERCENT = "By a percent"
    const val STEP_PERCENT_HELP = "Bigger steps first, then smaller ones as your limit gets lower."
    const val STEP_MINUTES = "By a fixed amount"
    const val STEP_MINUTES_HELP = "The same number of minutes each week. You can also pick how many weeks it takes."
    const val STEP_PACE = "Match my pace"
    const val STEP_PACE_HELP = "Your next limit is the time you stayed within on ${StepDown.PACE_DAYS} of the last 7 days. " +
        "It drops at least ${StepDown.PACE_LEAST_MIN}m and at most ${StepDown.PACE_MOST_PCT}% a week."
    const val FINISH_IN = "Finish in"
    const val PACE_CHART_NOTE = "The weeks ahead show the slowest your limit can drop."
    const val PLAN_ONE_CUT = "Would you rather make one big cut? Skip the plan and set a lower daily limit. " +
        "In studies of quitting smoking, stopping at once often worked better than cutting down."
    const val STOP_AT = "Stop at"
    const val STEP_DOWN_DAY = "Step-down day"
    const val PAUSE_IF_I_GO_OVER = "Pause if I go over"
    const val KEEP_STEPPING_DOWN_EVEN_IF = "Keep stepping down even if I go over."
    const val STOP_THIS_PLAN = "Stop this plan"
    const val PAUSE_AFTER_THIS_MANY_DAYS = "Pause after this many days over"
    const val PROTECTION = "Protection"
    const val ACCESSIBILITY = "Accessibility"
    const val NEEDED_TO_SEE_WHICH_APP = "Needed to see which app is open"
    const val DEVICE_ADMIN = "Device admin"
    const val STOPS_CONTROLME_FROM_BEING_UNINSTALLED = "Stops ControlMe from being uninstalled"
    const val NOTIFICATIONS = "Notifications"
    const val FOR_BREAK_REMINDERS_AND_LOCKDOWN = "For break reminders and lockdown notices"
    const val BATTERY = "Battery"
    const val KEEPS_ANDROID_FROM_STOPPING_CONTROLME = "Keeps Android from stopping ControlMe"
    const val GUARD_CONTROLME_IN_SETTINGS = "Guard ControlMe in Settings"
    const val COVERS_CONTROLME_S_PAGES_IN = "Covers ControlMe's pages in Android Settings"
    const val RULES = "Rules"
    const val WAIT_BEFORE_LOOSER_RULES_START = "Wait before looser rules start"
    const val BREAK_REMINDER_FOR_ALL_APPS = "Break reminder for all apps"
    const val ESSENTIAL_APPS = "Essential apps"
    const val OVERRIDES = "Overrides"
    fun eachWeek(b: Bank) = "${bankName(b)} each week"
    const val WAYS_TO_EARN_ONE = "Ways to earn one"
    const val SLIDER_ROUNDS = "Slider rounds"
    const val TAP_IN_ORDER_ROUNDS = "Tap-in-order rounds"
    const val REASON_LENGTH = "Reason length"
    const val CHECKING = "Checking…"
    const val DOWNLOADING = "Downloading…"
    const val CONTROLME_CHECKS_ONCE_A_DAY = "ControlMe checks once a day."
    const val ON = "On ✓"
    const val TURN_ON = "Turn on"
    const val SET_UP_CONTROLME = "Set up ControlMe"
    const val TURN_THESE_ON_SO_CONTROLME = "Turn these on so ControlMe can do its job."
    const val TURN_ON_ACCESSIBILITY = "Turn on Accessibility"
    const val CONTROLME_USES_IT_TO_SEE = "ControlMe uses it to see which app is open. It doesn't read your messages or send anything off your phone. In the list, tap ControlMe, then turn it on."
    const val TURN_ON_DEVICE_ADMIN = "Turn on device admin"
    const val THIS_STOPS_CONTROLME_FROM_BEING = "This stops ControlMe from being uninstalled on a whim."
    const val ALLOW_NOTIFICATIONS = "Allow notifications"
    const val FOR_BREAK_REMINDERS_LOCKDOWN_NOTICES = "For break reminders, lockdown notices, and updates."
    const val LET_CONTROLME_RUN_IN_THE = "Let ControlMe run in the background"
    const val SOME_PHONES_STOP_APPS_TO = "Some phones stop apps to save battery. This keeps ControlMe running."
    const val ALLOW_UPDATES = "Allow updates"
    const val LETS_CONTROLME_INSTALL_ITS_OWN = "Lets ControlMe install its own updates from GitHub. You can do this later."
    const val CONTINUE = "Continue"
    const val TURN_ON_STEPS_1_AND = "Turn on steps 1 and 2 to continue"
    const val I_TURNED_THEM_ON_CHECK = "I turned them on. Check again."
    const val RECOMMENDED = " (recommended)"
    const val TOP_APPS_TODAY = "Top apps today"
    const val TOP_GROUPS_TODAY = "Top groups today"
    const val SHOW_FEWER = "Show fewer"
    const val INCLUDE_UNTRACKED = "Include Not counted apps"
    const val NO_APP_TIME_YET_TODAY = "No app time yet today."
    const val OVERRIDES_THIS_WEEK = "Overrides this week"
    const val LOCKDOWN = "Lockdown"
    const val OPEN_CONTROLME_AND_GO_TO = "Open ControlMe and go to Settings to update."
    const val WIDGET_LEFT = "left"
    const val WIDGET_OVER = "over"
    const val WIDGET_TODAY = "today"

    // Setup: Android 13+ blocks Accessibility for apps from outside the Play Store
    const val RESTRICTED_TITLE = "Does Android say \"Restricted setting\"?"
    const val RESTRICTED_WHY = "Android blocks this for apps you didn't get from the Play Store. To allow it:"
    val RESTRICTED_STEPS = listOf(
        "Tap Open App info below.",
        "Tap ⋮ in the top right, then Allow restricted settings.",
        "Come back here and tap Turn on again.",
    )
    const val OPEN_APP_INFO = "Open App info"

    // Suggested app groups
    const val GROUP_SOCIAL = "Social"
    const val GROUP_VIDEO = "Video"
    const val GROUP_GAMES = "Games"
    const val GROUP_NEWS = "News and reading"
    const val GROUP_SHOPPING = "Shopping"
    const val GROUP_MESSAGES = "Messages and calls"
    const val GROUP_MAPS = "Maps"
    const val GROUP_TRANSIT = "Transit"
    const val GROUP_RIDES = "Rides and scooters"
    const val GROUP_FOOD = "Food and delivery"
    const val GROUP_MONEY = "Money and banking"
    const val GROUP_PHOTOS = "Photos and camera"
    const val GROUP_HEALTH = "Health and fitness"
    const val GROUP_EMAIL = "Email"
    const val GROUP_MEETINGS = "Work chat and meetings"
    const val GROUP_TASKS = "Calendar, notes, and docs"
    const val GROUP_BROWSERS = "Browsers and AI"
    const val GROUP_TOOLS = "Phone tools"
    const val GROUP_MUSIC = "Music and podcasts"

    // Kinds of rules
    fun kindName(g: Group) = when (g) {
        Group.Normal -> "No rules"
        Group.Controlled -> "Controlled"
        Group.Banned -> "Banned"
        Group.NotCounted -> "Not counted"
        Group.Essential -> "Essential"
    }
    /** What a kind of rule does, for one app or for a group of apps. */
    fun kindHelp(g: Group, forGroup: Boolean) = when (g) {
        Group.Normal -> if (forGroup) "These apps have no rules. Their time counts toward your daily total."
            else "This app has no rules. Its time counts toward your daily total."
        Group.Controlled -> "You choose how ${if (forGroup) "these apps" else "this app"} can be used."
        Group.Banned -> if (forGroup) "ControlMe blocks these apps and asks you to uninstall them."
            else "ControlMe blocks this app and asks you to uninstall it."
        Group.NotCounted -> "${if (forGroup) "Time in these apps" else "This app's time"} doesn't count toward your daily total."
        Group.Essential -> "${if (forGroup) "These apps always open" else "This app always opens"}, even during sleep lockdown or when your daily total runs out. ${if (forGroup) "Their" else "Its"} time counts toward the total."
    }

    // App groups
    fun graceNote(endsAt: Long, zone: ZoneId, delayMin: Int) =
        "Until ${dayAndTime(endsAt, zone)}, every change starts right away. After that, looser rules wait ${minutes(delayMin)}."
    fun inGroup(name: String) = "In $name"
    fun followsGroup(name: String) = "This app follows $name's rules. Set its own rules below to replace them."
    fun ownRulesReplace(name: String) = "This app's own rules replace $name's rules."
    const val OWN_RULES = "This app's own rules"
    const val GROUPS = "Groups"
    const val ADD_A_GROUP = "+ Add a group"
    const val NEW_GROUP = "New group"
    const val HOW_THE_LIMIT_WORKS = "How the limit works"
    const val SHARED = "Shared"
    const val SHARED_HELP = "All the apps share one limit. 40m on one app leaves less time for the others."
    const val EACH_APP_HELP = "Each app gets the full limit."
    const val APPS_IN_GROUP = "Apps in this group"
    const val NO_APPS_IN_GROUP = "No apps yet."
    const val ADD_APPS = "+ Add apps"
    const val HAS_OWN_RULES = "Has its own rules"
    const val RENAME = "Rename"
    const val GROUP_NAME = "Group name"
    const val DELETE_GROUP = "Delete this group"
    const val DELETE_GROUP_TITLE = "Delete this group?"
    const val DELETE_GROUP_BODY = "Its apps go back to having no group. Apps with their own rules keep them."
    const val DELETE = "Delete"
    const val ADD = "Add"
    fun appCount(n: Int) = if (n == 1) "1 app" else "$n apps"
    fun groupSummary(r: AppRules, mode: GroupMode, apps: Int): String {
        val rules = rulesSummary(r, plan = false)
        val shared = if (r.group == Group.Controlled && (r.dailyLimitMin != null || r.maxOpensPerDay != null)) {
            if (mode == GroupMode.Shared) " · shared" else " · each app"
        } else ""
        return "${appCount(apps)} · $rules$shared"
    }
    fun perDay(ms: Long) = "${duration(ms)} a day"

    // Setup walkthrough
    const val BACK = "Back"
    const val NEXT = "Next"
    const val SKIP = "Skip"
    const val FINISH = "Finish"
    const val W_START = "Start"
    const val W_WELCOME_TITLE = "Let's set up ControlMe"
    const val W_WELCOME_SUB = "It takes about 5 minutes."
    val W_WELCOME_POINTS = listOf(
        "Turn on what ControlMe needs to work.",
        "ControlMe sorts your apps into groups, like Social and Games. You choose each group's rules.",
        "Block parts of apps, like Shorts or Spotlight, and keep the rest.",
        "Pick a daily goal, a bedtime, and how you can earn more time.",
        "Choose how long looser changes must wait after setup.",
    )
    const val W_WELCOME_NOTE = "Everything you set now starts right away. You can change it all later."
    const val W_PERMISSIONS_TITLE = "Turn on protection"
    const val W_PERMISSIONS_SUB = "You must turn on steps 1 and 2. The rest are optional."
    const val W_USAGE_TITLE = "See how you use your phone"
    const val W_USAGE_SUB = "Optional"
    const val W_USAGE_WHY = "Android keeps a record of how long you use each app. With usage access, ControlMe reads your last 7 days and suggests limits that fit."
    const val W_USAGE_ALLOW = "Allow usage access"
    const val W_USAGE_HOW = "In the list, tap ControlMe, then turn on Permit usage access. Then come back here."
    const val W_USAGE_OPTIONAL = "ControlMe only reads this on your phone. Nothing leaves your phone."
    fun youUseAbout(ms: Long) = "You use about ${duration(ms)} a day on apps that count."
    const val W_GROUPS_TITLE = "Your app groups"
    const val W_GROUPS_SUB = "ControlMe sorted your apps. Tap a group to change its rules or its apps."
    const val W_NOT_IN_GROUP = "Not in a group"
    const val W_NOT_IN_GROUP_HELP = "These apps have no rules, and their time counts toward your daily total. Tap one to put it in a group."
    const val W_PUT_IN_GROUP = "Add to group"
    fun putInGroup(app: String) = "Put $app in a group"
    const val W_TOTAL_TITLE = "Your daily goal"
    const val W_TOTAL_SUB = "How much phone time do you want each day?"
    const val W_TOTAL_HELP = "This counts every app except the ones you made Not counted. When you reach it, those apps pause until midnight. Essential apps still open."
    const val W_STEP_TITLE = "Get there step by step"
    fun stepToward(fromMin: Int, goalMin: Int) =
        "Start at ${minutes(StepDown.roundedUp(fromMin))} and drop 10% each week until you reach ${minutes(goalMin)}."
    const val W_LOCKDOWN_SUB = "Put your phone to bed when you do."
    const val W_BEDTIME = "Bedtime to wake-up"
    const val W_LOCKDOWN_NO_ESSENTIAL = "Only essential apps open during lockdown. Your phone app always works."
    fun stillOpen(groups: List<String>) = "During lockdown, these still open: ${groups.joinToString(", ")}. Your phone app always works."
    const val W_OVERRIDES_TITLE = "Earning more time"
    const val W_OVERRIDES_SUB = "When you hit a limit, you can earn more time with an override."
    const val W_OVERRIDES_NOTE = "Every override takes the same effort. When you finish one, you choose how much time you need."
    const val W_SPEED_TITLE = "How fast can rules get looser?"
    const val W_SPEED_SUB = "This stops you from undoing your rules in a weak moment."
    const val W_SPEED_HELP = "When you make a rule looser, ControlMe waits this long before it starts. Stricter rules always start right away."
    const val W_GRACE_TITLE = "24-hour grace period"
    const val W_GRACE_HELP = "For 24 hours after setup, every change starts right away, so you can tune your rules."
    const val W_SPEED_NOTE = "You can make the wait longer at any time. Making it shorter waits too."
    const val W_DONE_TITLE = "You're all set"
    const val W_DONE_SUB = "Here's what you set up."
    const val W_DONE_GRACE = "For the next 24 hours, every change starts right away. After that, looser changes wait."
    fun setupSummary(r: Rules): List<String> = buildList {
        add(if (r.groups.isEmpty()) "No app groups" else "${r.groups.size} app groups: ${r.groups.values.joinToString(", ") { it.name }}")
        val goal = r.totalPlan?.floorMin ?: r.dailyTotalMin
        add(when {
            goal == null -> "No daily goal"
            r.totalPlan != null -> "Daily goal: ${minutes(goal)}, step by step"
            else -> "Daily goal: ${minutes(goal)}"
        })
        val parts = (Feed.entries + null).filter { Feeds.rules(r, it).active }
        if (parts.isNotEmpty()) add("Parts of apps with rules: ${parts.joinToString(", ") { feedName(it) }}")
        add(if (r.lockdown.enabled) "Sleep lockdown: ${span(r.lockdown.window)}" else "No sleep lockdown")
        for (b in Bank.entries) add(r.overrides.budget(b)?.let { "${bankCount(b, it)} a week" } ?: "No limit on ${bankName(b).lowercase()}")
        add("Looser changes wait ${minutes(r.loosenDelayMin)}")
    }

    // Settings: change speed
    const val GRACE_PERIOD = "Grace period"
    fun graceUntil(at: Long, zone: ZoneId) = "On until ${dayAndTime(at, zone)}"

    // System apps
    const val SYSTEM_APPS = "System apps"
    const val SYSTEM_APPS_SUB = "Your phone needs these. ControlMe never blocks or counts them."
    const val SYSTEM_APPS_HELP = "ControlMe finds these apps by what they do on your phone. You can't add or remove them. If one is missing, it follows your rules like any other app."
    fun systemParts(n: Int) = if (n == 1) "1 part of Android with no icon" else "$n parts of Android with no icon"
    const val SHOW = "Show"
    const val HIDE = "Hide"
    fun systemJob(j: SystemJob) = when (j) {
        SystemJob.Launcher -> "Home screen"
        SystemJob.Keyboard -> "Keyboard"
        SystemJob.Phone -> "Phone calls"
        SystemJob.Emergency -> "Emergency help"
        SystemJob.Settings -> "Android's settings"
        SystemJob.Clock -> "Clock and alarms"
        SystemJob.Accessibility -> "Accessibility service"
        SystemJob.Vpn -> "VPN"
        SystemJob.Wallpaper -> "Live wallpaper"
        SystemJob.Background -> "Part of Android"
    }

    // Add apps to a group
    const val SEARCH = "Search"
    const val SHOW_APPS_IN_OTHER_GROUPS = "Show apps in other groups"
    const val NO_APPS_TO_ADD = "Every app is in a group. Tick the box above to see them."
    const val NO_MATCHES = "No apps match your search."
    fun movesFrom(name: String) = "Moves out of $name"
    fun willMove(n: Int) = if (n == 1) "1 app will move out of its current group." else "$n apps will move out of their current groups."

    // Start over
    const val RESET = "Reset"
    const val RESET_TITLE = "Reset and start setup again"
    const val RESET_SUB = "Clears all your rules and groups, then opens setup."
    const val RESET_CONFIRM_TITLE = "Reset ControlMe?"
    const val RESET_NOW_BODY = "ControlMe clears all your rules and groups right away, then opens setup. Today's use still counts."
    fun resetWaitBody(delayMin: Int) =
        "Resetting makes your rules looser, so it waits ${minutes(delayMin)}. Then ControlMe clears all your rules and groups and opens setup. You can cancel it, or start it now with an override. Today's use still counts."

    // Sort one by one
    const val SORT_TITLE = "Sort one by one"
    const val SORT_HELP = "See each app on its own and pick its group, or make a new one. The apps you use most come first."
    fun sortAll(n: Int) = "All $n apps"
    fun sortLoose(n: Int) = "$n not in a group"
    fun sortProgress(n: Int, of: Int) = "App $n of $of"
    const val PUT_IT_IN = "Put it in"
    const val NO_GROUP = "No group"
    const val KEEP = "Keep"
    const val SORT_STOP = "Stop"

    // New apps
    const val NEW_APP_TITLE = "New app to sort"
    fun newAppBody(app: String) = "You installed $app. Tap to put it in a group."
    fun newAppsBody(n: Int) = "You installed $n new apps. Tap to put them in groups."
    fun newAppsCard(n: Int) = if (n == 1) "1 new app to sort" else "$n new apps to sort"
    const val NEW_APPS_HELP = "New apps have no rules until you put them in a group. For 24 hours, any change to a new app's rules starts right away."
    fun newAppGrace(endsAt: Long, zone: ZoneId) =
        "This app is new. Until ${dayAndTime(endsAt, zone)}, changes to its own rules start right away."
    const val SORT_NOW = "Sort now"
    const val NOT_NOW = "Not now"

    // Shown in a notification if Android doesn't let the cover screen appear
    const val GUARD_FALLBACK_TITLE = "ControlMe's settings are guarded."
    const val GUARD_FALLBACK_BODY = "Open ControlMe to earn an override if you need to change them."
}
