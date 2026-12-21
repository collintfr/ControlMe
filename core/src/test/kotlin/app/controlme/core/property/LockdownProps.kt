package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

class LockdownProps : FunSpec({
    val zone = Gens.UTC
    val time = Arb.long(Gens.BASE..Gens.BASE + 60 * 24 * Time.HOUR)

    /** The plain-words definition: a window starts on each chosen day and may run past midnight. */
    fun inside(l: Lockdown, at: Long): Boolean {
        if (!l.enabled) return false
        val day = Time.day(at, zone)
        val m = Time.minuteOfDay(at, zone)
        val w = l.window
        return if (!w.crossesMidnight) Time.dow(day) in l.days && m in w.start until w.end
        else (Time.dow(day) in l.days && m >= w.start) || (Time.dow(day - 1) in l.days && m < w.end)
    }

    test("lockdown is on exactly inside a scheduled window") {
        checkAll(Gens.lockdown, time) { l, at ->
            (Lockdowns.current(l, at, zone) != null) shouldBe inside(l, at)
        }
    }

    test("the current window contains the time, and the next one starts later") {
        checkAll(Gens.lockdown, time) { l, at ->
            Lockdowns.current(l, at, zone)?.let { (at in it) shouldBe true }
            Lockdowns.next(l, at, zone)?.let { (it.startsAt > at) shouldBe true }
        }
    }

    test("week coverage matches the schedule minute by minute") {
        checkAll(Gens.lockdown, time) { l, at ->
            val bits = Lockdowns.weekCoverage(l)
            val idx = (Time.dow(Time.day(at, zone)) - 1) * Time.DAY_MINUTES + Time.minuteOfDay(at, zone)
            bits[idx] shouldBe inside(l, at)
        }
    }
})
