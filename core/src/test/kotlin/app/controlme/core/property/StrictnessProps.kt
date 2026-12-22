package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll

class StrictnessProps : FunSpec({
    val cfg = PropTestConfig(iterations = 300)
    val today = Gens.BASE_DAY

    test("a rule set compared with itself is the same") {
        checkAll(cfg, Gens.rules) { r -> Strictness.compare(r, r, today) shouldBe Dir.Same }
    }

    test("if a change is tighter, undoing it is looser") {
        checkAll(cfg, Gens.rules, Gens.edit) { a, e ->
            val b = Strictness.apply(a, e)
            if (Strictness.compare(a, b, today) == Dir.Tighter) Strictness.compare(b, a, today) shouldBe Dir.Looser
        }
    }

    test("'same' works both ways") {
        checkAll(cfg, Gens.rules, Gens.edit) { a, e ->
            val b = Strictness.apply(a, e)
            if (Strictness.compare(a, b, today) == Dir.Same) Strictness.compare(b, a, today) shouldBe Dir.Same
        }
    }

    test("raising a daily total is looser; lowering it is tighter") {
        checkAll(cfg, Gens.rules, Arb.int(0..500), Arb.int(1..100)) { r0, lim, more ->
            val r = r0.copy(totalPlan = null, dailyTotalMin = lim)
            Strictness.compare(r, r.copy(dailyTotalMin = lim + more), today) shouldBe Dir.Looser
            Strictness.compare(r.copy(dailyTotalMin = lim + more), r, today) shouldNotBe Dir.Looser
        }
    }

    test("banning an app is never looser") {
        checkAll(cfg, Gens.rules, Gens.pkg) { r, p ->
            Strictness.compare(r, Strictness.apply(r, Edit.SetApp(p, AppRules(group = Group.Banned))), today) shouldNotBe Dir.Looser
        }
    }

    test("making an app essential is never tighter") {
        checkAll(cfg, Gens.rules, Gens.pkg) { r, p ->
            Strictness.compare(r, Strictness.apply(r, Edit.SetApp(p, AppRules(group = Group.Essential))), today) shouldNotBe Dir.Tighter
        }
    }

    test("turning lockdown off is never tighter") {
        checkAll(cfg, Gens.rules) { r ->
            Strictness.compare(r, r.copy(lockdown = r.lockdown.copy(enabled = false)), today) shouldNotBe Dir.Tighter
        }
    }

    test("raising the weekly override budget is looser") {
        checkAll(cfg, Gens.rules, Arb.int(0..5)) { r0, b ->
            val r = r0.copy(overrides = r0.overrides.copy(weeklyBudget = b))
            Strictness.compare(r, r.copy(overrides = r.overrides.copy(weeklyBudget = b + 1)), today) shouldBe Dir.Looser
        }
    }
})
