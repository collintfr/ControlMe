package app.controlme.core

import kotlinx.serialization.Serializable

/**
 * A part of an app that ControlMe can block while the rest of the app stays open: its short-video feed.
 * The names match libscrolless's BlockableApp, and an app test keeps the two in step.
 */
@Serializable
enum class Feed(val packages: List<String>, val hasStories: Boolean = false, val hasMessages: Boolean = false) {
    REELS(listOf("com.instagram.android"), hasStories = true, hasMessages = true),
    INSTAGRAM_LITE(listOf("com.instagram.lite")),
    SHORTS(listOf("com.google.android.youtube", "com.google.android.apps.youtube.kids", "app.revanced.android.youtube", "app.morphe.android.youtube")),
    TIKTOK(listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.ss.android.ugc.aweme"), hasMessages = true),
    TIKTOK_LITE(listOf("com.zhiliaoapp.musically.go")),
    FACEBOOK(listOf("com.facebook.katana"), hasStories = true),
    FACEBOOK_LITE(listOf("com.facebook.lite"), hasStories = true),
    SNAPCHAT(listOf("com.snapchat.android"), hasStories = true),
    ;

    companion object {
        fun of(pkg: String): Feed? = entries.firstOrNull { pkg in it.packages }
    }
}

/** You can watch for [allowMin] minutes in every [everyMin] minutes. The interval starts when you start watching. */
@Serializable
data class FeedInterval(val allowMin: Int, val everyMin: Int) {
    val allowMs: Long get() = allowMin * Time.MINUTE
    val everyMs: Long get() = everyMin * Time.MINUTE
}

/** Rules for one feed, or for all feeds together. */
@Serializable
data class FeedRules(
    val blocked: Boolean = false,
    val dailyLimitMin: Int? = null,
    val interval: FeedInterval? = null,
    /** Times of day when the feed is closed. */
    val blockedTimes: List<TimeWindow> = emptyList(),
    /** Stories follow these rules too, and their time counts. */
    val includeStories: Boolean = false,
    /** Videos people send you in messages still play. */
    val allowMessages: Boolean = false,
) {
    /** True if any rule can close the feed. */
    val active: Boolean get() = blocked || dailyLimitMin != null || interval != null || blockedTimes.isNotEmpty()
}

/** Time watched in the interval that began at [startedAt]. */
@Serializable
data class IntervalUse(val startedAt: Long, val usedMs: Long)

/** The feed on screen now. Its time is counted up to [countedUntil]. */
@Serializable
data class FeedSession(val feed: Feed, val story: Boolean, val message: Boolean, val countedUntil: Long)

@Serializable
enum class FeedBlockReason { Blocked, BlockedTime, DailyLimit, Interval }

/** Why a feed is closed. [opensAgainAt] is null if it stays closed until you change the rule. */
data class FeedBlock(val reason: FeedBlockReason, val opensAgainAt: Long?, val rules: FeedRules)

/** What the floating timer shows: time used today, or in the current interval if [lengthMs] is set. */
data class FeedTimer(val startedAt: Long, val usedMs: Long, val lengthMs: Long?)

/** Decides when feeds close. Your rules for one feed and your rules for all feeds both apply. */
object Feeds {
    const val ALL = "all"
    private const val STORIES = ":stories"

    fun key(feed: Feed?): String = feed?.name ?: ALL
    private fun useKey(feed: Feed, story: Boolean) = if (story) feed.name + STORIES else feed.name

    fun rules(r: Rules, feed: Feed?): FeedRules = if (feed == null) r.allFeeds else r.feeds[feed] ?: FeedRules()

    /** True if ControlMe needs to look for [feed]. Looking costs battery, so it stops when nothing uses it. */
    fun watching(r: Rules, feed: Feed): Boolean = r.feedTimer || r.allFeeds.active || rules(r, feed).active

    /** Time today in [feed], or in every feed if it's null. */
    fun usedMs(s: State, day: Int, feed: Feed?, stories: Boolean): Long {
        val today = s.feedUse[day].orEmpty()
        return (if (feed == null) Feed.entries else listOf(feed)).sumOf {
            (today[useKey(it, false)] ?: 0L) + if (stories) today[useKey(it, true)] ?: 0L else 0L
        }
    }

    /** The interval running at [at], or null if the last one is over. A clock set back keeps the old interval. */
    fun intervalAt(use: IntervalUse?, at: Long, lengthMs: Long): IntervalUse? = use?.takeIf { at < it.startedAt + lengthMs }

    private fun intervalAt(s: State, target: Feed?, at: Long, interval: FeedInterval): IntervalUse? =
        intervalAt(s.feedIntervals[key(target)], at, interval.everyMs)

    /** Adds watching from [from] to [to]. Time after an interval ends starts the next one. */
    fun addInterval(use: IntervalUse?, from: Long, to: Long, lengthMs: Long): IntervalUse? {
        if (to <= from || lengthMs <= 0) return use
        val cur = intervalAt(use, from, lengthMs) ?: IntervalUse(from, 0L)
        val passed = maxOf(0L, to - cur.startedAt) / lengthMs
        if (passed == 0L) return cur.copy(usedMs = cur.usedMs + (to - maxOf(from, cur.startedAt)).coerceAtLeast(0L))
        val start = cur.startedAt + passed * lengthMs
        return IntervalUse(start, to - maxOf(from, start))
    }

    /** Counts time in the feed on screen up to [at]. */
    fun count(env: Env, s: State, at: Long): State {
        val cur = s.feedSession ?: return s
        if (at <= cur.countedUntil) return s
        val counted = s.copy(feedSession = cur.copy(countedUntil = at))
        if (at - cur.countedUntil > Core.MAX_GAP_MS) return counted
        // Time in an emergency doesn't count.
        val from = Emergency.split(s, cur.countedUntil, at)
        val intervals = listOf(cur.feed, null).mapNotNull { target ->
            val r = rules(s.rules, target)
            val interval = r.interval?.takeIf { !cur.story || r.includeStories } ?: return@mapNotNull null
            addInterval(s.feedIntervals[key(target)], from, at, interval.everyMs)?.let { key(target) to it }
        }
        return counted.copy(
            feedUse = Usage.add(s.feedUse, useKey(cur.feed, cur.story), from, at, env.zone),
            feedIntervals = s.feedIntervals + intervals,
        )
    }

    /** The rules that apply to what's on screen: this feed's own, and the ones for all feeds. */
    private fun applying(r: Rules, feed: Feed, story: Boolean, message: Boolean): List<Pair<Feed?, FeedRules>> =
        listOf(feed, null).map { it to rules(r, it) }.filter { (_, f) ->
            f.active && !(story && !f.includeStories) && !(message && f.allowMessages)
        }

    /** Why the feed is closed now, or null if it's open. If several rules close it, gives the one that lasts longest. */
    fun check(env: Env, s: State, feed: Feed, story: Boolean, message: Boolean, at: Long): FeedBlock? {
        if (Emergency.isOn(s, at) || Gate.hasGrant(s, GrantTarget.FeedPart(feed), at)) return null
        val day = Time.day(at, env.zone)
        val found = applying(s.rules, feed, story, message).flatMap { (target, r) ->
            buildList {
                if (r.blocked) add(FeedBlock(FeedBlockReason.Blocked, null, r))
                if (r.blockedTimes.any { Time.minuteOfDay(at, env.zone) in it }) {
                    add(FeedBlock(FeedBlockReason.BlockedTime, blockedTimeEnds(r, at, env), r))
                }
                if (r.dailyLimitMin != null && usedMs(s, day, target, r.includeStories) >= r.dailyLimitMin * Time.MINUTE) {
                    add(FeedBlock(FeedBlockReason.DailyLimit, Time.startOfDay(day + 1, env.zone), r))
                }
                val use = r.interval?.let { intervalAt(s, target, at, it) }
                if (use != null && use.usedMs >= r.interval.allowMs) {
                    add(FeedBlock(FeedBlockReason.Interval, use.startedAt + r.interval.everyMs, r))
                }
            }
        }
        return found.maxByOrNull { it.opensAgainAt ?: Long.MAX_VALUE }
    }

    /** When the blocked time running at [at] ends, or null if it covers the whole day. */
    private fun blockedTimeEnds(r: FeedRules, at: Long, env: Env): Long? {
        val now = Time.minuteOfDay(at, env.zone)
        val wait = (1 until Time.DAY_MINUTES).firstOrNull { w -> r.blockedTimes.none { (now + w) % Time.DAY_MINUTES in it } } ?: return null
        return Time.at(Time.day(at, env.zone), now + wait, env.zone)
    }

    /** How long the feed can stay open before a limit could close it. Null if no limit is running. */
    fun leftMs(env: Env, s: State, feed: Feed, story: Boolean, message: Boolean, at: Long): Long? {
        val day = Time.day(at, env.zone)
        return applying(s.rules, feed, story, message).flatMap { (target, r) ->
            listOfNotNull(
                r.dailyLimitMin?.let { it * Time.MINUTE - usedMs(s, day, target, r.includeStories) },
                r.interval?.let { it.allowMs - (intervalAt(s, target, at, it)?.usedMs ?: 0L) },
            )
        }.minOrNull()?.coerceAtLeast(0L)
    }

    /** What the floating timer shows. An interval wins; otherwise it's today's time in feeds. */
    fun timer(env: Env, s: State, feed: Feed, story: Boolean, message: Boolean, at: Long): FeedTimer? {
        if (!s.rules.feedTimer || Emergency.isOn(s, at)) return null
        val day = Time.day(at, env.zone)
        val rules = applying(s.rules, feed, story, message)
        rules.firstNotNullOfOrNull { (target, r) -> r.interval?.let { target to it } }?.let { (target, interval) ->
            val use = intervalAt(s, target, at, interval) ?: IntervalUse(at, 0L)
            return FeedTimer(use.startedAt, use.usedMs, interval.everyMs)
        }
        // Show the time that counts against your limit. With no limit, show all feeds.
        val (target, r) = rules.firstOrNull { it.second.dailyLimitMin != null } ?: (null to s.rules.allFeeds)
        return FeedTimer(Time.startOfDay(day, env.zone), usedMs(s, day, target, r.includeStories || story), null)
    }

    /** Compares two rule sets for a feed. Rules that can't close anything all count as the same. */
    fun compare(a: FeedRules, b: FeedRules): Dir {
        fun plain(r: FeedRules) = if (r.active) r else FeedRules(allowMessages = true)
        val x = plain(a)
        val y = plain(b)
        fun open(r: FeedRules) = Strictness.allMinutes - Strictness.minutesIn(r.blockedTimes)
        val limits = if (x.blocked || y.blocked) emptyList() else listOf(
            Strictness.limit(x.dailyLimitMin, y.dailyLimitMin),
            Strictness.limit(x.interval?.allowMin, y.interval?.allowMin),
            Strictness.higher(x.interval?.everyMin ?: 0, y.interval?.everyMin ?: 0),
            Strictness.allowSet(open(x), open(y)),
        )
        return Strictness.combine(
            limits + listOf(
                Strictness.flag(x.blocked, y.blocked),
                Strictness.flag(x.includeStories, y.includeStories),
                Strictness.flag(!x.allowMessages, !y.allowMessages),
            ),
        )
    }
}
