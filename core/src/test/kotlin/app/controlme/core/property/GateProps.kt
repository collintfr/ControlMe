package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

class GateProps : FunSpec({
    val env = Gens.env
    val time = Arb.long(Gens.BASE - 2 * 24 * Time.HOUR..Gens.BASE + 3 * 24 * Time.HOUR)

    test("a banned app never opens") {
        checkAll(Gens.rules, Gens.usage, Gens.pkg, time, Arb.boolean()) { r, u, p, at, open ->
            val s = State(rules = r.copy(apps = r.apps + (p to AppRules(group = Group.Banned))), usage = u)
            Gate.check(env, s, p, at, open) shouldBe Verdict.Block(BlockReason.Banned)
        }
    }

    test("an essential app always opens, and so do the launcher and ControlMe") {
        checkAll(Gens.rules, Gens.usage, Gens.pkg, time, Arb.boolean()) { r, u, p, at, open ->
            val s = State(rules = r.copy(apps = r.apps + (p to AppRules(group = Group.Essential))), usage = u)
            Gate.check(env, s, p, at, open) shouldBe Verdict.Allow
            Gate.check(env, s, Gens.LAUNCHER, at, open) shouldBe Verdict.Allow
            Gate.check(env, s, Gens.SELF, at, open) shouldBe Verdict.Allow
        }
    }

    test("a not-counted app is never blocked by your daily total") {
        checkAll(Gens.rules, Gens.usage, Gens.pkg, time, Arb.boolean()) { r, u, p, at, open ->
            val s = State(rules = r.copy(apps = r.apps + (p to AppRules(group = Group.NotCounted))), usage = u)
            Gate.check(env, s, p, at, open) shouldNotBe Verdict.Block(BlockReason.DailyTotal)
        }
    }

    test("during lockdown, only essential apps open unless you ended it early") {
        checkAll(Gens.rules, Gens.usage, Gens.pkg, time, Arb.boolean()) { r, u, p, at, open ->
            val s = State(rules = r, usage = u)
            if (Lockdowns.current(r.lockdown, at, env.zone) != null && r.effective(p).group != Group.Essential) {
                Gate.check(env, s, p, at, open).shouldBeInstanceOf<Verdict.Block>()
            }
        }
    }

    test("using more time never turns a block into an open") {
        checkAll(Gens.rules, Gens.usage, Gens.pkg, Gens.pkg, Arb.long(0L..3 * Time.HOUR), time) { r, u, p, other, extra, at ->
            val day = Time.day(at, env.zone)
            val more = Usage.add(u, other, Time.startOfDay(day, env.zone), Time.startOfDay(day, env.zone) + extra, env.zone)
            val before = Gate.check(env, State(rules = r, usage = u), p, at, false)
            val after = Gate.check(env, State(rules = r, usage = more), p, at, false)
            if (before is Verdict.Block) after.shouldBeInstanceOf<Verdict.Block>()
        }
    }

    test("an app grant opens anything except banned apps and lockdown") {
        checkAll(Gens.rules, Gens.usage, Gens.pkg, time, Arb.boolean()) { r, u, p, at, open ->
            val s = State(rules = r, usage = u, grants = listOf(Grant(GrantTarget.App(p), at + Time.HOUR)))
            val v = Gate.check(env, s, p, at, open)
            if (v is Verdict.Block) (v.reason in setOf(BlockReason.Banned, BlockReason.Lockdown)) shouldBe true
        }
    }
})
