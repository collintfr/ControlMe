package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

class CoreProps : FunSpec({
    val cfg = PropTestConfig(iterations = 300)
    val env = Gens.env

    test("time used is never negative, and opens are never negative") {
        checkAll(cfg, Gens.rules, Gens.events) { r, evs ->
            val (s, _) = Gens.run(State(rules = r, setupDoneAt = 0L), evs)
            s.usage.values.flatMap { it.values }.forEach { it shouldBeGreaterThanOrEqual 0L }
            s.opens.values.flatMap { it.values }.forEach { it shouldBeGreaterThanOrEqual 0 }
        }
    }

    test("the same events always give the same result") {
        checkAll(cfg, Gens.rules, Gens.events) { r, evs ->
            Gens.run(State(rules = r, setupDoneAt = 0L), evs) shouldBe Gens.run(State(rules = r, setupDoneAt = 0L), evs)
        }
    }

    test("state survives saving and loading") {
        checkAll(cfg, Gens.rules, Gens.events) { r, evs ->
            val (s, _) = Gens.run(State(rules = r, setupDoneAt = 0L), evs)
            stateFromJson(s.toJson()) shouldBe s
        }
    }

    test("saving and loading in the middle changes nothing") {
        checkAll(cfg, Gens.rules, Gens.events, Gens.events) { r, a, b ->
            val tail = b.map { it.shift((a.lastOrNull()?.at ?: Gens.BASE) - Gens.BASE) }
            val (mid, _) = Gens.run(State(rules = r, setupDoneAt = 0L), a)
            Gens.run(stateFromJson(mid.toJson()), tail) shouldBe Gens.run(mid, tail)
        }
    }

    test("you never use more overrides than your weekly budget") {
        checkAll(cfg, Gens.rules, Gens.events) { r, evs ->
            var s = State(rules = r, setupDoneAt = 0L)
            for (e in evs) {
                s = Core.step(env, s, e).state
                for (bank in Bank.entries) s.rules.overrides.budget(bank)?.let { b ->
                    // The budget can drop after you used some; you just get none left.
                    val used = if (bank == Bank.Apps) s.overridesUsed else s.ruleOverridesUsed
                    (Core.overridesLeft(s, env, e.at, bank) ?: 0) shouldBeGreaterThanOrEqual 0
                    if (used > b) (Core.overridesLeft(s, env, e.at, bank) ?: 0) shouldBe 0
                }
            }
        }
    }

    test("every override costs the same, however many you've used") {
        checkAll(cfg, Gens.rules, Arb.int(0..6), Gens.pkg) { r, n, p ->
            var s = State(rules = r, setupDoneAt = 0L)
            val settings = r.overrides
            repeat(n) { i -> s = Core.step(env, s, Event.OverrideEarned(OverrideTarget.App(p), 5, Gens.BASE + i * Time.MINUTE)).state }
            s.rules.overrides shouldBe settings
        }
    }

    test("each override earned in a week uses one, until none are left") {
        checkAll(cfg, Gens.rules, Arb.int(0..10), Gens.pkg) { r, n, p ->
            var s = State(rules = r, setupDoneAt = 0L)
            repeat(n) { i -> s = Core.step(env, s, Event.OverrideEarned(OverrideTarget.App(p), 600, Gens.BASE + i * Time.MINUTE)).state }
            val budget = r.overrides.weeklyBudget
            s.grants.count { it.target == GrantTarget.App(p) } shouldBe (if (budget == null) n else minOf(n, budget))
        }
    }

    test("overrides come back at the start of the next week") {
        checkAll(cfg, Gens.rules, Arb.int(0..10), Gens.pkg) { r, n, p ->
            var s = State(rules = r, setupDoneAt = 0L)
            repeat(n) { i -> s = Core.step(env, s, Event.OverrideEarned(OverrideTarget.App(p), 5, Gens.BASE + i * Time.MINUTE)).state }
            val nextWeek = Gens.BASE + 7 * 24 * Time.HOUR
            Core.overridesLeft(Core.step(env, s, Event.Tick(nextWeek)).state, env, nextWeek, Bank.Apps) shouldBe r.overrides.weeklyBudget
        }
    }

    test("a looser change waits for the delay; a tighter one starts now") {
        checkAll(cfg, Gens.rules, Gens.edit, Arb.long(0L..72 * Time.HOUR)) { r, e, wait ->
            val t0 = Gens.BASE + 9 * Time.HOUR
            val s0 = State(rules = r, setupDoneAt = 0L)
            val after = Core.step(env, s0, Event.EditRules(e, t0)).state
            val dir = Strictness.compare(r, Strictness.apply(r, e), Time.day(t0, env.zone),
                Limits.settlePlans(State(rules = r), env, Time.day(t0, env.zone)).plans)
            val applied = Strictness.apply(r, e)
            val later = Core.step(env, after, Event.Tick(t0 + wait)).state
            if (dir == Dir.Looser) {
                after.rules shouldBe r
                later.rules shouldBe if (wait >= r.loosenDelayMin * Time.MINUTE) applied else r
            } else {
                after.rules shouldBe applied
            }
        }
    }

    test("an override can start a waiting change right away") {
        checkAll(cfg, Gens.rules, Gens.edit) { r0, e ->
            val r = r0.copy(overrides = r0.overrides.copy(ruleBudget = null), loosenDelayMin = 24 * 60)
            val t0 = Gens.BASE + 9 * Time.HOUR
            val s = Core.step(env, State(rules = r, setupDoneAt = 0L), Event.EditRules(e, t0)).state
            val waiting = s.pending.singleOrNull() ?: return@checkAll
            val done = Core.step(env, s, Event.OverrideEarned(OverrideTarget.Pending(waiting.id), 1, t0 + 1)).state
            done.rules shouldBe Strictness.apply(r, e)
            done.pending shouldBe emptyList()
        }
    }

    test("a waiting change can be canceled") {
        checkAll(cfg, Gens.rules, Gens.edit) { r, e ->
            val t0 = Gens.BASE
            val s = Core.step(env, State(rules = r, setupDoneAt = 0L), Event.EditRules(e, t0)).state
            val p = s.pending.singleOrNull() ?: return@checkAll
            val c = Core.step(env, s, Event.CancelPending(p.id, t0 + 1)).state
            Core.step(env, c, Event.Tick(t0 + 100 * Time.HOUR)).state.rules shouldBe r
        }
    }

    test("an old lockdown notice is cleared exactly when lockdown times change, setup ends, or an emergency starts") {
        checkAll(cfg, Gens.rules, Arb.boolean(), Gens.events) { r, done, evs ->
            var s = State(rules = r, setupDoneAt = if (done) 0L else null)
            for (e in evs) {
                val d = Core.step(Gens.env, s, e)
                val should = s.rules.lockdown != d.state.rules.lockdown || (s.setupDoneAt == null && d.state.setupDoneAt != null) ||
                    (e is Event.EmergencyStarted && Emergency.canStart(s, e.at))
                (Effect.ClearLockdownNotice in d.effects) shouldBe should
                if (should) d.effects.first() shouldBe Effect.ClearLockdownNotice
                s = d.state
            }
        }
    }
})

internal fun Event.shift(by: Long): Event = when (this) {
    is Event.Foreground -> copy(at = at + by)
    is Event.Tick -> copy(at = at + by)
    is Event.ScreenOff -> copy(at = at + by)
    is Event.PackageAdded -> copy(at = at + by)
    is Event.GuardedPage -> copy(at = at + by)
    is Event.BreatherDone -> copy(at = at + by)
    is Event.OverrideEarned -> copy(at = at + by)
    is Event.EditRules -> copy(at = at + by)
    is Event.CancelPending -> copy(at = at + by)
    is Event.ServiceStarted -> copy(at = at + by)
    is Event.SetupFinished -> copy(at = at + by)
    is Event.PackageRemoved -> copy(at = at + by)
    is Event.NewAppsSorted -> copy(at = at + by)
    is Event.FeedSeen -> copy(at = at + by)
    is Event.EmergencyStarted -> copy(at = at + by)
    is Event.EmergencyEnded -> copy(at = at + by)
    is Event.SiteSeen -> copy(at = at + by)
    is Event.BrowserUnreadable -> copy(at = at + by)
}
