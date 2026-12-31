package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll
import java.time.ZoneId

class TimeAndUsageProps : FunSpec({
    val zones = Arb.element(listOf(Gens.UTC, ZoneId.of("America/New_York"), ZoneId.of("Asia/Kolkata"), ZoneId.of("Australia/Lord_Howe")))
    val start = Arb.long(Gens.BASE - 400 * Time.HOUR..Gens.BASE + 4000 * Time.HOUR)

    test("splitting time at midnight keeps the total") {
        checkAll(zones, start, Arb.long(0L..5 * 24 * Time.HOUR), Gens.pkg) { zone, from, len, pkg ->
            val u = Usage.add(emptyMap(), pkg, from, from + len, zone)
            u.values.sumOf { it[pkg] ?: 0L } shouldBe len
        }
    }

    test("no day gets negative time or more than 25 hours") {
        checkAll(zones, start, Arb.long(-Time.HOUR..5 * 24 * Time.HOUR), Gens.pkg) { zone, from, len, pkg ->
            val u = Usage.add(emptyMap(), pkg, from, from + len, zone)
            for (day in u.values) {
                day.getValue(pkg) shouldBeGreaterThanOrEqual 0L
                day.getValue(pkg) shouldBeLessThanOrEqual 25 * Time.HOUR
            }
        }
    }

    test("adding in two parts equals adding at once") {
        checkAll(zones, start, Arb.long(0L..48 * Time.HOUR), Arb.long(0L..48 * Time.HOUR), Gens.pkg) { zone, a, l1, l2, pkg ->
            val once = Usage.add(emptyMap(), pkg, a, a + l1 + l2, zone)
            val twice = Usage.add(Usage.add(emptyMap(), pkg, a, a + l1, zone), pkg, a + l1, a + l1 + l2, zone)
            once shouldBe twice
        }
    }

    test("not-counted apps never add to the total, and every other app does, even an essential one") {
        checkAll(Gens.rules, Gens.usage) { rules, usage ->
            val s = State(rules = rules, usage = usage)
            for (day in usage.keys) {
                val expected = usage.getValue(day).filter { (p, _) ->
                    val g = rules.effective(p).group
                    g != Group.NotCounted && !(g == Group.Controlled && !rules.effective(p).countsTowardTotal)
                }.values.sum()
                Usage.totalMs(s, Gens.env, day) shouldBe expected
            }
        }
    }

    test("week start is a Monday on or before the day") {
        checkAll(Arb.int(Gens.BASE_DAY - 1000..Gens.BASE_DAY + 1000)) { d ->
            val w = Time.weekStart(d)
            Time.dow(w) shouldBe 1
            (d - w in 0..6) shouldBe true
        }
    }
})
