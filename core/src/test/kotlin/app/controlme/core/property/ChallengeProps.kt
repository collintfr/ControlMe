package app.controlme.core.property

import app.controlme.core.Challenges
import app.controlme.core.Challenges.ReasonProblem
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

class ChallengeProps : FunSpec({
    test("slider numbers are always 1 to 100") {
        checkAll(Arb.long(), Arb.int(0..1000)) { seed, attempt ->
            Challenges.Slider(seed, 5, attempt = attempt).target shouldBeIn 1..100
        }
    }

    test("hitting the number always finishes a round; missing never does") {
        checkAll(Arb.long(), Arb.int(1..10), Arb.int(1..100)) { seed, rounds, v ->
            val s = Challenges.Slider(seed, rounds)
            val hit = s.release(s.target)
            hit.done shouldBe 1
            if (v != s.target) s.release(v).done shouldBe 0
            if (v != s.target) s.release(v).target.let { } // a miss gives a new number (may repeat by chance)
        }
    }

    test("stopping on every number in order finishes the slider") {
        checkAll(Arb.long(), Arb.int(1..10)) { seed, rounds ->
            var s = Challenges.Slider(seed, rounds)
            while (!s.finished) s = s.release(s.target)
            s.done shouldBe rounds
        }
    }

    test("each tap layout holds 1 to 25 once") {
        checkAll(Arb.long(), Arb.int(0..10)) { seed, round ->
            Challenges.TapOrder(seed, 11, round = round).layout.sorted() shouldBe (1..25).toList()
        }
    }

    test("tapping 1 to 25 in order each round finishes") {
        checkAll(Arb.long(), Arb.int(1..5)) { seed, rounds ->
            var t = Challenges.TapOrder(seed, rounds)
            repeat(rounds) { for (n in 1..25) t = t.tap(n) }
            t.finished shouldBe true
        }
    }

    test("any wrong tap starts the round over") {
        checkAll(Arb.long(), Arb.int(0..24), Arb.int(1..25)) { seed, good, wrong ->
            var t = Challenges.TapOrder(seed, 3)
            for (n in 1..good) t = t.tap(n)
            if (wrong != t.next) {
                val after = t.tap(wrong)
                after.next shouldBe 1
                after.round shouldBe t.round
            }
        }
    }

    val word = Arb.string(1..10, Codepoint.az())

    test("a reason with fewer words than needed never passes") {
        checkAll(Arb.list(word, 0..149)) { ws ->
            Challenges.checkReason(ws.joinToString(" "), pasted = false, needed = 150).ok shouldBe false
        }
    }

    test("pasted text never passes") {
        checkAll(Arb.list(word, 0..400)) { ws ->
            Challenges.checkReason(ws.joinToString(" "), pasted = true).problem shouldBe ReasonProblem.Pasted
        }
    }

    test("counted words are never more than the words written") {
        checkAll(Arb.string(0..2000)) { text ->
            val c = Challenges.checkReason(text, pasted = false)
            c.counted shouldBeLessThanOrEqual c.words
        }
    }

    test("one word over and over never passes") {
        checkAll(word, Arb.int(150..600)) { w, n ->
            Challenges.checkReason(List(n) { w }.joinToString(" "), pasted = false).ok shouldBe false
        }
    }

    test("150 different words pass") {
        checkAll(Arb.set(Arb.string(3..12, Codepoint.az()), 150..200)) { ws ->
            Challenges.checkReason(ws.joinToString(" "), pasted = false).problem shouldNotBe ReasonProblem.TooShort
        }
    }
})

private infix fun Int.shouldBeIn(r: IntRange) = (this in r) shouldBe true
