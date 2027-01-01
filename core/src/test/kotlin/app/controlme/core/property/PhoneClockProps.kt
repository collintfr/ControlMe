package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll
import kotlin.math.abs

class PhoneClockProps : FunSpec({
    val cfg = PropTestConfig(iterations = 300)
    val noon = Gens.BASE + 12 * Time.HOUR
    val jump = Arb.long(-30 * 24 * Time.HOUR..30 * 24 * Time.HOUR).filter { abs(it) >= PhoneClock.TOLERANCE_MS }
    val passed = Arb.long(0L..5 * Time.HOUR)
    val start = ClockReading(noon, 7 * Time.HOUR, 3)
    val busy = State(
        pending = listOf(PendingChange(1, Edit.SetDailyTotal(null), noon + 24 * Time.HOUR)),
        grants = listOf(Grant(GrantTarget.App("yt"), noon + 10 * Time.MINUTE)),
        emergencyUntil = noon + 20 * Time.HOUR, setupDoneAt = noon - Time.HOUR,
        installs = mapOf("new" to noon - Time.HOUR, "old" to 0L),
        session = Session("yt", noon - Time.MINUTE, noon), lastSeen = noon, clock = start,
    )

    test("moving the clock never changes how long anything has left") {
        checkAll(cfg, jump, passed) { ms, later ->
            val now = ClockReading(noon + later + ms, start.upMs + later, 3)
            val s = PhoneClock.follow(busy, now)
            s.pending.single().effectiveAt - now.at shouldBe 24 * Time.HOUR - later
            s.grants.single().until - now.at shouldBe 10 * Time.MINUTE - later
            s.emergencyUntil!! - now.at shouldBe 20 * Time.HOUR - later
            now.at - s.setupDoneAt!! shouldBe Time.HOUR + later
            now.at - s.session!!.countedUntil shouldBe later
            s.installs shouldBe mapOf("new" to noon - Time.HOUR + ms, "old" to 0L)
        }
    }

    test("moving the clock and then putting it back changes nothing") {
        checkAll(cfg, jump) { ms ->
            PhoneClock.follow(PhoneClock.follow(busy, start.copy(at = noon + ms)), start) shouldBe busy
        }
    }

    test("a clock nobody moves changes no saved time, even after a restart") {
        checkAll(cfg, passed, passed) { on, off ->
            PhoneClock.follow(busy, ClockReading(noon + on, start.upMs + on, 3)).copy(clock = start) shouldBe busy
            PhoneClock.follow(busy, ClockReading(noon + off + on, on, 4)).copy(clock = start) shouldBe busy
        }
    }

    test("many small moves add up") {
        var s = busy
        var now = start
        repeat(100) { now = ClockReading(now.at + 1_000 + 500, now.upMs + 1_000, 3); s = PhoneClock.follow(s, now) }
        abs(s.pending.single().effectiveAt - now.at - (24 * Time.HOUR - 100_000)) shouldBeLessThan PhoneClock.TOLERANCE_MS
    }

    test("a clock that's wrong after a restart can't stretch an emergency") {
        checkAll(cfg, Arb.long(1L..30 * 24 * Time.HOUR), Arb.long(0L..Time.HOUR)) { back, on ->
            val now = ClockReading(noon - back, on, 4)
            PhoneClock.follow(busy, now).emergencyUntil!! - now.at shouldBeLessThan 20 * Time.HOUR + PhoneClock.TOLERANCE_MS
        }
    }
})
