package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

class EmergencyProps : FunSpec({
    val cfg = PropTestConfig(iterations = 300)
    val env = Gens.env
    val noon = Gens.BASE + 12 * Time.HOUR

    /** [evs] squeezed into the hour after [from], in the same order. */
    fun within(evs: List<Event>, from: Long): List<Event> = evs.mapIndexed { i, e -> e.shift(from + (i + 1) * 30_000L - e.at) }

    /** Keeps the emergency running: leaves out ending it, starting it, and resets of the record. */
    fun List<Event>.quiet() = filterNot { it is Event.EmergencyEnded || it is Event.EmergencyStarted }

    test("in an emergency, only ControlMe's own Settings page is blocked, and nothing reminds you") {
        checkAll(cfg, Gens.rules, Gens.events, Gens.usage) { r, evs, u ->
            val on = Core.step(env, State(rules = r, setupDoneAt = 0L, usage = u), Event.EmergencyStarted(noon)).state
            val (_, fx) = Gens.run(on, within(evs.quiet(), noon))
            fx.filter {
                it is Effect.Block || it is Effect.Breather || it is Effect.BlockFeed || it is Effect.BreakReminder ||
                    it is Effect.LockdownSoon || it is Effect.LockdownStarted || it is Effect.AskUninstall
            }.shouldBeEmpty()
            val guard = Core.step(env, on.copy(rules = r.copy(guardSettings = true)), Event.GuardedPage(Page.ControlMeSettings, noon + 1))
            guard.effects.any { it is Effect.Guard } shouldBe true
        }
    }

    test("time in an emergency never changes your use, opens, or feed time") {
        checkAll(cfg, Gens.rules, Gens.events, Gens.usage) { r, evs, u ->
            val on = Core.step(env, State(rules = r, setupDoneAt = 0L, usage = u), Event.EmergencyStarted(noon)).state
            val (s, _) = Gens.run(on, within(evs.quiet(), noon))
            s.usage shouldBe on.usage
            s.opens shouldBe on.opens
            s.feedUse shouldBe on.feedUse
            s.feedIntervals shouldBe on.feedIntervals
        }
    }

    test("no time is lost: it counts before and after the emergency, and is recorded apart during it") {
        checkAll(cfg, Arb.int(1..100), Arb.int(1..180), Arb.int(1..100), Gens.pkg) { before, during, after, p ->
            var s = State(rules = Rules(emergencyHours = 3), setupDoneAt = 0L)
            var t = noon
            fun send(e: Event) { s = Core.step(env, s, e).state }
            fun use(min: Int) = repeat(min) { t += Time.MINUTE; send(Event.Tick(t)) }
            send(Event.Foreground(p, t)); use(before)
            send(Event.EmergencyStarted(t)); use(during)
            send(Event.EmergencyEnded(t)); use(after)
            Usage.appMs(s, Gens.BASE_DAY, p) shouldBe (before + after) * Time.MINUTE
            Emergency.appMs(s, Gens.BASE_DAY, p) shouldBe during * Time.MINUTE
        }
    }

    test("an emergency ends on time, even between 2 ticks") {
        checkAll(cfg, Arb.long(1L..Core.MAX_GAP_MS), Arb.long(0L..Core.MAX_GAP_MS), Gens.pkg) { left, over, p ->
            if (left + over > Core.MAX_GAP_MS) return@checkAll
            val s = State(setupDoneAt = 0L, emergencyUntil = noon + left, emergencyReady = false, session = Session(p, noon, noon))
            val after = Core.step(env, s, Event.Tick(noon + left + over)).state
            Emergency.appMs(after, Gens.BASE_DAY, p) shouldBe left
            Usage.appMs(after, Gens.BASE_DAY, p) shouldBe over
            after.emergencyUntil shouldBe null
        }
    }

    test("whatever happens, each emergency after the first costs an app override") {
        checkAll(cfg, Gens.rules, Gens.events) { r, evs ->
            var s = State(rules = r, setupDoneAt = 0L)
            var started = 0
            var refills = 0
            for (e in evs) {
                val next = Core.step(env, s, e).state
                if (e is Event.EmergencyStarted && s.emergencyReady && !next.emergencyReady) started++
                if (!s.emergencyReady && next.emergencyReady) { refills++; (e as Event.OverrideEarned).target shouldBe OverrideTarget.EmergencyRefill }
                s = next
                (started <= refills + 1) shouldBe true
            }
        }
    }

    test("you can't spend an override on an emergency you still have") {
        checkAll(cfg, Gens.rules) { r ->
            val s = Core.step(env, State(rules = r, setupDoneAt = 0L), Event.Tick(noon)).state
            Core.step(env, s, Event.OverrideEarned(OverrideTarget.EmergencyRefill, 1, noon + 1)).state.overridesUsed shouldBe s.overridesUsed
        }
    }

    test("a reset doesn't refill the emergency or end one") {
        checkAll(cfg, Gens.rules) { r ->
            val on = Core.step(env, State(rules = r), Event.EmergencyStarted(noon)).state
            val reset = Core.step(env, on, Event.EditRules(Edit.ResetAll, noon + 1)).state
            reset.emergencyReady shouldBe false
            reset.emergencyUntil shouldBe on.emergencyUntil
        }
    }

    test("the update gives everyone their emergency back once") {
        checkAll(cfg, Gens.rules) { r ->
            val saved = State(rules = r, setupDoneAt = 0L, emergencyReady = false)
            val first = Core.step(env, saved, Event.Tick(noon)).state
            first.emergencyReady shouldBe true
            val used = Core.step(env, first, Event.EmergencyStarted(noon + 1)).state
            Core.step(env, used, Event.Tick(noon + 72 * Time.HOUR)).state.emergencyReady shouldBe false
        }
    }

    test("a longer emergency is looser, and it stays between 1 and 48 hours") {
        checkAll(cfg, Gens.rules, Arb.int(-10..100)) { r, h ->
            val b = Strictness.apply(r, Edit.SetEmergencyHours(h))
            (b.emergencyHours in Emergency.HOURS) shouldBe true
            val dir = Strictness.compare(r, b, Gens.BASE_DAY)
            if (b.emergencyHours > r.emergencyHours) dir shouldBe Dir.Looser else dir shouldNotBe Dir.Looser
        }
    }

    test("a state saved before this update still loads, with an emergency ready") {
        val old = stateFromJson("""{"rules":{"dailyTotalMin":90},"overridesUsed":2}""")
        old.emergencyReady shouldBe true
        old.rules.emergencyHours shouldBe 24
    }
})
