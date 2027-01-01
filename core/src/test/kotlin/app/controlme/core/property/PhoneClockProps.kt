package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll
import kotlin.math.abs

class PhoneClockProps : FunSpec({
    val cfg = PropTestConfig(iterations = 300)
    val noon = Gens.BASE + 12 * Time.HOUR
    val month = 30 * 24 * Time.HOUR
    val jump = Arb.long(-month..month).filter { abs(it) >= PhoneClock.CLOSE_MS }
    val passed = Arb.long(0L..5 * Time.HOUR)
    val start = ClockReading(noon, 7 * Time.HOUR, 3, "UTC")
    val busy = State(
        pending = listOf(PendingChange(1, Edit.SetDailyTotal(null), noon + 24 * Time.HOUR)),
        grants = listOf(Grant(GrantTarget.App("yt"), noon + 10 * Time.MINUTE)),
        emergencyUntil = noon + 20 * Time.HOUR, setupDoneAt = noon - Time.HOUR,
        installs = mapOf("new" to noon - Time.HOUR, "old" to 0L),
        session = Session("yt", noon - Time.MINUTE, noon), lastSeen = noon, clock = start, zone = "UTC",
    )
    /** The phone has been on for [on] more, and its clock is [ahead] of the real time. */
    fun later(on: Long, ahead: Long = 0, auto: Boolean = false, internet: Boolean = false) =
        ClockReading(noon + on + ahead, start.upMs + on, 3, "UTC", auto, auto, if (internet) noon + on else null)
    fun State.waits() = copy(clock = null, clockAhead = 0)

    test("setting the clock by hand never changes ControlMe's time, however often you do it") {
        checkAll(cfg, Arb.list(Arb.pair(passed, jump), 1..8), Arb.boolean()) { moves, internet ->
            var s = busy
            var on = 0L
            for ((ms, ahead) in moves) {
                on += ms
                val now = later(on, ahead, internet = internet)
                s = PhoneClock.follow(s, now)
                PhoneClock.time(s, now.at) shouldBe noon + on
            }
            s.waits() shouldBe busy.waits()
        }
    }

    test("turning automatic time back on doesn't trust a clock that's still wrong") {
        checkAll(cfg, jump, passed) { ahead, on ->
            val set = PhoneClock.follow(busy, later(on, ahead))
            val auto = later(on, ahead, auto = true)
            val s = PhoneClock.follow(PhoneClock.follow(set, auto), auto)
            PhoneClock.time(s, auto.at) shouldBe noon + on
            val right = later(on, auto = true)
            PhoneClock.time(PhoneClock.follow(s, right), right.at) shouldBe noon + on
        }
    }

    test("a restart with a wrong clock doesn't skip ahead or go back") {
        checkAll(cfg, jump, passed) { ahead, on ->
            val set = PhoneClock.follow(busy, later(0, ahead))
            // The clock is still wrong, or the phone fixed it while it started.
            for (wrong in listOf(ahead, 0L)) {
                val now = ClockReading(noon + on + wrong, on, 4, "UTC")
                PhoneClock.time(PhoneClock.follow(set, now), now.at) shouldBe noon + on
            }
        }
    }

    test("time while the phone is off still counts") {
        checkAll(cfg, passed, Arb.long(0L..month)) { on, off ->
            val now = ClockReading(noon + off + on, on, 4, "UTC")
            val s = PhoneClock.follow(busy, now)
            PhoneClock.time(s, now.at) shouldBe now.at
            s.waits() shouldBe busy.waits()
        }
    }

    test("when the phone fixes a wrong clock, waits stay as long as they were") {
        checkAll(cfg, jump, passed, Arb.boolean()) { wrong, on, internet ->
            // ControlMe started out with the wrong time.
            val s = PhoneClock.follow(busy.copy(clock = start.copy(autoTime = true)), later(on, wrong, auto = true, internet = internet))
            val now = PhoneClock.time(s, noon + on + wrong)
            now shouldBe if (internet) noon + on else noon + on + wrong
            s.pending.single().effectiveAt - now shouldBe 24 * Time.HOUR - on
            s.emergencyUntil!! - now shouldBe 20 * Time.HOUR - on
            s.grants.single().until - now shouldBe 10 * Time.MINUTE - on
            now - s.session!!.countedUntil shouldBe on
            s.installs["old"] shouldBe 0L
        }
    }

    test("small corrections from the phone don't pile up") {
        var s = busy.copy(clock = start.copy(autoTime = true))
        repeat(1_000) { i ->
            val now = later((i + 1) * 60_000L, (i + 1) * 500L, auto = true)
            s = PhoneClock.follow(s, now)
            s.clockAhead shouldBe 0L
        }
        s.pending shouldBe busy.pending
    }

    test("a time zone you pick by hand waits, and one the phone picks doesn't") {
        val zones = Arb.element("Pacific/Kiritimati", "Asia/Tokyo", "America/Chicago", "Pacific/Pago_Pago")
        checkAll(cfg, zones, Arb.boolean(), Arb.int(15..24 * 60)) { zone, auto, wait ->
            val from = busy.copy(rules = Rules(loosenDelayMin = wait), clock = start.copy(autoTime = auto, autoZone = auto))
            val s = PhoneClock.follow(from, later(0, auto = auto).copy(zone = zone))
            s.zone shouldBe if (auto) zone else "UTC"
            val almost = PhoneClock.follow(s, later(wait * Time.MINUTE - 1, auto = auto).copy(zone = zone))
            almost.zone shouldBe s.zone
            PhoneClock.follow(almost, later(wait * Time.MINUTE, auto = auto).copy(zone = zone)).zone shouldBe zone
        }
    }

    test("going back to your time zone ends the wait") {
        val s = PhoneClock.follow(busy, later(0).copy(zone = "Asia/Tokyo"))
        s.newZoneAt shouldBe noon + 24 * Time.HOUR
        PhoneClock.follow(s, later(1)).newZoneAt shouldBe null
    }
})
