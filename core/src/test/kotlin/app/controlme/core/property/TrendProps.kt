package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeSortedWith
import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import kotlin.math.abs

class TrendProps : FunSpec({
    val env = Gens.env
    val today = Gens.BASE_DAY
    val history = Arb.map(Arb.int(today - 60..today), Arb.map(Gens.pkg, Arb.long(0L..6 * Time.HOUR), 0, 5), 0, 40)

    test("each day in the chart matches that day's total, and days with no record say so") {
        checkAll(Gens.rules, history) { r, u ->
            val s = State(rules = r, usage = u)
            val points = Trends.byDay(s, env, today, 14)
            points.map { it.day } shouldBe (today - 13..today).toList()
            for (p in points) p.usedMs shouldBe if (p.day in u) Usage.totalMs(s, env, p.day) else null
        }
    }

    test("a week's average lies between its lightest and heaviest day") {
        checkAll(Gens.rules, history) { r, u ->
            val s = State(rules = r, usage = u)
            for (p in Trends.byWeek(s, env, today, 8)) p.usedMs?.let { avg ->
                val days = (p.day..p.day + 6).filter { it in u && it < today }.map { Usage.totalMs(s, env, it) }
                avg shouldBeInRange days.min()..days.max()
            }
        }
    }

    test("today's use never changes the comparison, because today isn't over") {
        checkAll(Gens.rules, history, Arb.map(Gens.pkg, Arb.long(0L..6 * Time.HOUR), 1, 5)) { r, u, more ->
            val before = u - today + (today - 60 to emptyMap())
            Trends.compare(State(rules = r, usage = before + (today to more)), env, today) shouldBe
                Trends.compare(State(rules = r, usage = before), env, today)
        }
    }

    test("app changes list only apps that count, biggest change first") {
        checkAll(Gens.rules, history) { r, u ->
            val list = Trends.appChanges(State(rules = r, usage = u), env, today)
            list.all { Usage.counts(r, env, it.pkg) } shouldBe true
            list shouldBeSortedWith { a, b -> abs(b.changeMs).compareTo(abs(a.changeMs)) }
        }
    }

    test("ControlMe records the limit in force each day") {
        checkAll(Gens.rules, Arb.int(0..30)) { r, d ->
            val at = Time.at(today + d, 12 * 60, env.zone)
            val s = Core.step(env, State(rules = r, setupDoneAt = 0L), Event.Tick(at)).state
            s.totalLimits[today + d] shouldBe Limits.totalMin(s, today + d)
        }
    }
})
