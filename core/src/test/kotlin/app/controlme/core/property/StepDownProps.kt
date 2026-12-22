package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.set
import io.kotest.property.checkAll

class StepDownProps : FunSpec({
    val offset = Arb.int(-10..400)

    test("limits never go up from one day to the next") {
        checkAll(Gens.plan, offset) { p, o ->
            val d = p.startDay + o
            StepDown.limitOn(p, d + 1) shouldBeLessThanOrEqual StepDown.limitOn(p, d)
        }
    }

    test("limits never drop below the stop point, or below the start if it was already lower") {
        checkAll(Gens.plan, offset) { p, o ->
            StepDown.limitOn(p, p.startDay + o) shouldBeGreaterThanOrEqual minOf(p.startMin, p.floorMin)
        }
    }

    test("limits only change on step days") {
        checkAll(Gens.plan, offset) { p, o ->
            val d = p.startDay + o
            if (StepDown.limitOn(p, d) != StepDown.limitOn(p, d - 1)) Time.dow(d) shouldBe p.stepDow
        }
    }

    test("a skipped step keeps the limit the same that week") {
        checkAll(Gens.plan, Arb.int(1..30)) { p, k ->
            val steps = StepDown.stepDays(p, p.startDay + 7 * k)
            val d = steps.last()
            val skipped = setOf(d)
            StepDown.limitOn(p, d, skipped) shouldBe StepDown.limitOn(p, d - 1, skipped)
        }
    }

    test("skipping steps never makes the limit lower") {
        checkAll(Gens.plan, offset, Arb.set(Arb.int(0..400), 0..20)) { p, o, sk ->
            val skipped = sk.map { p.startDay + it }.toSet()
            StepDown.limitOn(p, p.startDay + o, skipped) shouldBeGreaterThanOrEqual StepDown.limitOn(p, p.startDay + o)
        }
    }

    test("a plan without a pause rule never skips") {
        checkAll(Gens.plan, offset) { p, o ->
            StepDown.decide(p.copy(pauseIfOverDays = null), null, p.startDay + o) { Long.MAX_VALUE }.skipped shouldBe emptySet()
        }
    }

    test("if you never go over, no step is skipped") {
        checkAll(Gens.plan, offset) { p, o ->
            StepDown.decide(p, null, p.startDay + o) { 0L }.skipped shouldBe emptySet()
        }
    }

    test("if you always go over and the pause needs 1 day, every step is skipped") {
        checkAll(Gens.plan, offset) { p0, o ->
            val p = p0.copy(pauseIfOverDays = 1, startMin = maxOf(p0.startMin, 1))
            val d = p.startDay + o
            val rec = StepDown.decide(p, null, d) { Long.MAX_VALUE }
            StepDown.limitOn(p, d, rec.skipped) shouldBe p.startMin
        }
    }

    test("deciding in two parts equals deciding at once") {
        checkAll(Gens.plan, Arb.int(0..200), Arb.int(0..200), Gens.usage) { p, a, b, u ->
            val used = { d: Int -> (u[d]?.values?.sum() ?: 0L) / Time.MINUTE }
            val once = StepDown.decide(p, null, p.startDay + a + b, used)
            val twice = StepDown.decide(p, StepDown.decide(p, null, p.startDay + a, used), p.startDay + a + b, used)
            twice shouldBe once
        }
    }
})

class StepDownFastProps : FunSpec({
    test("the fast limit list matches the day-by-day limits") {
        checkAll(Gens.plan, Arb.int(-10..400)) { p, o ->
            val from = p.startDay + o
            StepDown.limits(p, from, 30).toList() shouldBe (from until from + 30).map { StepDown.limitOn(p, it) }
        }
    }
})
