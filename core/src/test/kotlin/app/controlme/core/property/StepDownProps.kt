package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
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

class StepDownPaceProps : FunSpec({
    val week = Arb.list(Arb.long(0L..900L), 7..7)

    test("a pace step stays between the smallest and largest drop, and never passes the stop point") {
        checkAll(Gens.plan, Arb.int(0..600), week) { p0, limit, used ->
            val p = p0.copy(amount = StepAmount.Pace)
            val next = StepDown.pace(limit, p, used)
            if (limit <= p.floorMin) next shouldBe limit
            else {
                next shouldBeLessThanOrEqual maxOf(p.floorMin, limit - StepDown.PACE_LEAST_MIN)
                next shouldBeGreaterThanOrEqual maxOf(p.floorMin, minOf(limit - StepDown.PACE_LEAST_MIN, limit - limit * StepDown.PACE_MOST_PCT / 100))
            }
        }
    }

    test("using less never gives a higher next limit") {
        checkAll(Gens.plan, Arb.int(0..600), week, Arb.int(0..6), Arb.long(0L..300L)) { p0, limit, used, i, less ->
            val p = p0.copy(amount = StepAmount.Pace)
            val lighter = used.mapIndexed { j, u -> if (j == i) maxOf(0L, u - less) else u }
            StepDown.pace(limit, p, lighter) shouldBeLessThanOrEqual StepDown.pace(limit, p, used)
        }
    }

    test("a pace plan never drops slower than its forecast, and never goes up") {
        checkAll(Gens.plan, Arb.int(0..200), Gens.usage) { p0, o, u ->
            val p = p0.copy(amount = StepAmount.Pace, pauseIfOverDays = null)
            val d = p.startDay + o
            val rec = StepDown.decide(p, null, d) { (u[it]?.values?.sum() ?: 0L) / Time.MINUTE }
            StepDown.limitOn(p, d, rec) shouldBeLessThanOrEqual StepDown.limitOn(p, d)
            StepDown.limitOn(p, d, rec) shouldBeLessThanOrEqual StepDown.limitOn(p, d - 1, rec)
        }
    }
})

class StepDownEditProps : FunSpec({
    val used = { u: Map<Int, Map<String, Long>> -> { d: Int -> (u[d]?.values?.sum() ?: 0L) / Time.MINUTE } }

    test("restarting a plan from today keeps today's limit and every step ahead") {
        checkAll(Gens.plan, Arb.int(0..200), Gens.usage) { p, o, u ->
            val today = p.startDay + o
            val rec = StepDown.decide(p, null, today, used(u))
            val again = StepDown.fromToday(p, rec, today)
            StepDown.limits(again, today, 200).toList() shouldBe StepDown.limits(p, today, 200, rec).toList()
        }
    }

    test("a new way to step down is compared with the limit you have now") {
        checkAll(Gens.plan, Arb.int(0..200), Gens.usage, Gens.amount) { p, o, u, amount ->
            val today = p.startDay + o
            val rec = StepDown.decide(p, null, today, used(u))
            val now = StepDown.limitOn(p, today, rec)
            val before = Rules(totalPlan = p)
            val higher = p.copy(startMin = now + 1, startDay = today, amount = amount)
            Strictness.total(before, before.copy(totalPlan = higher), today, mapOf(Limits.TOTAL_KEY to rec)) shouldBe Dir.Looser
            Strictness.total(before, before, today, mapOf(Limits.TOTAL_KEY to rec)) shouldBe Dir.Same
        }
    }

    test("a fixed amount picked from a number of weeks finishes in that many weeks or sooner") {
        checkAll(Gens.plan, Arb.int(1..52)) { p0, weeks ->
            val p = p0.copy(amount = StepAmount.Minutes(StepDown.minutesFor(p0.startMin, p0.floorMin, weeks)))
            StepDown.limitOn(p, p.startDay + 7 * weeks) shouldBeLessThanOrEqual maxOf(p.floorMin, minOf(p.startMin, p.floorMin))
            val end = StepDown.finishDay(p, null, p.startDay)!!
            StepDown.limitOn(p, end) shouldBeLessThanOrEqual p.floorMin
            end shouldBeLessThanOrEqual p.startDay + 7 * weeks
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
