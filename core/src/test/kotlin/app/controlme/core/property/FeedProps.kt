package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

class FeedProps : FunSpec({
    val env = Gens.env
    val minute = Arb.int(0 until Time.DAY_MINUTES)

    /** Watches in short steps, like the phone does, and returns the state after [ms]. */
    fun watch(s0: State, feed: Feed, from: Long, ms: Long, story: Boolean = false): State {
        var s = Core.step(env, s0, Event.FeedSeen(feed, from, story)).state
        var t = from
        while (t < from + ms) {
            t = minOf(from + ms, t + Core.FEED_CHECK_MS)
            s = Core.step(env, s, Event.FeedSeen(feed, t, story)).state
        }
        return s
    }

    test("a blocked feed never plays without an override") {
        checkAll(Gens.rules, Gens.feed, minute) { r, f, m ->
            val s = State(rules = r.copy(feeds = r.feeds + (f to FeedRules(blocked = true))))
            Feeds.check(env, s, f, story = false, message = false, at = Time.at(Gens.BASE_DAY, m, env.zone))?.reason shouldBe FeedBlockReason.Blocked
        }
    }

    test("an override opens its feed until it runs out") {
        checkAll(Gens.rules, Gens.feed, minute, Arb.int(1..240)) { r, f, m, mins ->
            val at = Time.at(Gens.BASE_DAY, m, env.zone)
            val start = State(rules = r.copy(feeds = mapOf(f to FeedRules(blocked = true)), overrides = OverrideSettings(weeklyBudget = 1)))
            val s = Core.step(env, start, Event.OverrideEarned(OverrideTarget.FeedPart(f), mins, at)).state
            Feeds.check(env, s, f, false, false, at + mins * Time.MINUTE - 1) shouldBe null
            Feeds.check(env, s, f, false, false, at + mins * Time.MINUTE) shouldNotBe null
        }
    }

    test("a feed's rules never block an app") {
        checkAll(Gens.rules, Gens.usage, Gens.pkg, minute) { r, u, p, m ->
            val at = Time.at(Gens.BASE_DAY, m, env.zone)
            val plain = r.copy(feeds = emptyMap(), allFeeds = FeedRules())
            Gate.check(env, State(rules = r, usage = u), p, at, true) shouldBe Gate.check(env, State(rules = plain, usage = u), p, at, true)
        }
    }

    test("Stories follow the rules only if you include them, and sent videos play only if you allow them") {
        checkAll(Gens.feed, Gens.feedRules, minute) { f, fr, m ->
            val at = Time.at(Gens.BASE_DAY, m, env.zone)
            fun closed(r: FeedRules, story: Boolean, message: Boolean) =
                Feeds.check(env, State(rules = Rules(feeds = mapOf(f to r))), f, story, message, at) != null
            closed(fr.copy(includeStories = false), story = true, message = false) shouldBe false
            closed(fr.copy(allowMessages = true), story = false, message = true) shouldBe false
            closed(fr.copy(includeStories = true), story = true, message = false) shouldBe closed(fr.copy(includeStories = true), false, false)
        }
    }

    test("a limit closes the feed within a second of the time you set") {
        checkAll(50, Gens.feed, Arb.int(1..30), Arb.boolean()) { f, lim, all ->
            val fr = FeedRules(dailyLimitMin = lim)
            var s = State(rules = if (all) Rules(allFeeds = fr) else Rules(feeds = mapOf(f to fr)))
            val from = Time.at(Gens.BASE_DAY, 600, env.zone)
            var t = from
            while (true) {
                val d = Core.step(env, s, Event.FeedSeen(f, t))
                s = d.state
                val go = d.effects.filterIsInstance<Effect.AllowFeed>().singleOrNull() ?: break
                t += maxOf(1000L, go.checkInMs)
            }
            (t - from) shouldBeInRange (lim * Time.MINUTE)..(lim * Time.MINUTE + 1000)
        }
    }

    test("watch time adds up, however the checks are spaced") {
        checkAll(Gens.feed, Arb.list(Arb.long(1L..Core.MAX_GAP_MS), 1..30), Arb.boolean()) { f, gaps, story ->
            var t = Time.at(Gens.BASE_DAY, 60, env.zone)
            var s = Core.step(env, State(), Event.FeedSeen(f, t, story)).state
            for (g in gaps) { t += g; s = Core.step(env, s, Event.FeedSeen(f, t, story)).state }
            s.feedUse.keys.sumOf { Feeds.usedMs(s, it, f, stories = true) } shouldBe gaps.sum()
            s.feedUse.keys.sumOf { Feeds.usedMs(s, it, f, stories = false) } shouldBe if (story) 0L else gaps.sum()
        }
    }

    test("an interval never counts more than you watched or more than its length") {
        checkAll(Arb.list(Arb.long(1L..Time.HOUR), 1..20), Arb.int(5..240)) { spans, every ->
            val len = every * Time.MINUTE
            var use: IntervalUse? = null
            var t = Gens.BASE
            for ((i, x) in spans.withIndex()) {
                if (i % 2 == 0) {
                    use = Feeds.addInterval(use, t, t + x, len).shouldNotBeNull()
                    use.usedMs shouldBeInRange 0L..minOf(len, spans.sum())
                    (t + x - use.startedAt) shouldBeInRange 0L..(len - 1)
                }
                t += x
            }
        }
    }

    test("a closed interval opens again when ControlMe says it will") {
        checkAll(100, Gens.feed, Arb.int(1..10), Arb.int(15..60)) { f, allow, every ->
            val from = Time.at(Gens.BASE_DAY, 600, env.zone)
            val s = watch(State(rules = Rules(feeds = mapOf(f to FeedRules(interval = FeedInterval(allow, every))))), f, from, allow * Time.MINUTE)
            val now = from + allow * Time.MINUTE
            val again = Feeds.check(env, s, f, false, false, now).shouldNotBeNull().opensAgainAt.shouldNotBeNull()
            again shouldBe from + every * Time.MINUTE
            Feeds.check(env, s, f, false, false, again - 1) shouldNotBe null
            Feeds.check(env, s, f, false, false, again) shouldBe null
        }
    }

    test("a closed feed says when it opens, and that time is always later") {
        checkAll(Gens.rules, Gens.feed, minute) { r, f, m ->
            val at = Time.at(Gens.BASE_DAY, m, env.zone)
            Feeds.check(env, State(rules = r), f, false, false, at)?.opensAgainAt?.let { it shouldBeGreaterThan at }
        }
    }

    test("if a feed change is tighter, undoing it is looser") {
        checkAll(Gens.feedRules, Gens.feedRules) { a, b ->
            val there = Feeds.compare(a, b)
            val back = Feeds.compare(b, a)
            if (there == Dir.Tighter) back shouldBe Dir.Looser
            if (there == Dir.Same) back shouldBe Dir.Same
        }
    }

    test("a change that isn't looser never opens a closed feed") {
        checkAll(2000, Gens.feed, Gens.feedRules, Gens.feedRules, minute, Arb.boolean(), Arb.boolean()) { f, a, b, m, story, message ->
            if (Feeds.compare(a, b) != Dir.Looser) {
                val at = Time.at(Gens.BASE_DAY, m, env.zone)
                fun closed(r: FeedRules) = Feeds.check(env, State(rules = Rules(feeds = mapOf(f to r))), f, story, message, at) != null
                if (closed(a)) closed(b) shouldBe true
            }
        }
    }

    test("blocking a feed starts now; unblocking it waits") {
        checkAll(Gens.feed) { f ->
            val at = Time.at(Gens.BASE_DAY, 600, env.zone)
            val on = Core.step(env, State(rules = Rules(grace = false), setupDoneAt = 0L), Event.EditRules(Edit.SetFeed(f, FeedRules(blocked = true)), at)).state
            on.rules.feeds[f]?.blocked shouldBe true
            val off = Core.step(env, on, Event.EditRules(Edit.SetFeed(f, FeedRules()), at)).state
            off.rules.feeds[f]?.blocked shouldBe true
            off.pending.size shouldBe 1
        }
    }
})
