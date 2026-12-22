package app.controlme.core

import java.util.SplittableRandom

/** Override challenges. All pure: randomness comes from a seed the shell passes in. */
object Challenges {
    // ---- Slider: stop the slider on a number from 1 to 100 ----

    data class Slider(val seed: Long, val rounds: Int, val done: Int = 0, val attempt: Int = 0) {
        val target: Int get() = SplittableRandom(seed * 31 + attempt).nextInt(1, 101)
        val finished: Boolean get() = done >= rounds

        /** You let go at [value]. A hit moves to the next round; a miss gives a new number. */
        fun release(value: Int): Slider =
            if (finished) this
            else if (value == target) copy(done = done + 1, attempt = attempt + 1)
            else copy(attempt = attempt + 1)
    }

    // ---- Tap order: tap 1 to 25 in order ----

    const val TILES = 25

    data class TapOrder(val seed: Long, val rounds: Int, val round: Int = 0, val next: Int = 1) {
        val finished: Boolean get() = round >= rounds

        /** Numbers 1..25 in grid order. The layout changes each round. */
        val layout: List<Int>
            get() {
                val rnd = SplittableRandom(seed * 17 + round)
                val xs = (1..TILES).toMutableList()
                for (i in xs.indices.reversed()) {
                    val j = rnd.nextInt(i + 1)
                    xs[i] = xs[j].also { xs[j] = xs[i] }
                }
                return xs
            }

        /** A right tap moves on. A wrong tap starts this round over. */
        fun tap(n: Int): TapOrder = when {
            finished -> this
            n != next -> copy(next = 1)
            n == TILES -> copy(round = round + 1, next = 1)
            else -> copy(next = next + 1)
        }
    }

    // ---- Reason: write at least N words ----

    enum class ReasonProblem { TooShort, Pasted, Repetitive }

    data class ReasonCheck(val words: Int, val counted: Int, val needed: Int, val problem: ReasonProblem?) {
        val ok: Boolean get() = problem == null
    }

    /** Each word counts at most this many times. */
    const val MAX_REPEATS = 5

    /** At least this share of words must be different from each other. */
    const val MIN_UNIQUE_SHARE = 0.4

    private val wordRegex = Regex("[\\p{L}\\p{N}']+")

    fun words(text: String): List<String> = wordRegex.findAll(text.lowercase()).map { it.value.trim('\'') }.filter { it.isNotEmpty() }.toList()

    /** Counts words, ignoring repeats past [MAX_REPEATS] and words longer than 25 letters. */
    fun checkReason(text: String, pasted: Boolean, needed: Int = 150): ReasonCheck {
        val ws = words(text)
        val seen = HashMap<String, Int>()
        var counted = 0
        for (w in ws) {
            if (w.length > 25) continue
            val c = (seen[w] ?: 0) + 1
            seen[w] = c
            if (c <= MAX_REPEATS) counted++
        }
        val problem = when {
            pasted -> ReasonProblem.Pasted
            counted < needed -> ReasonProblem.TooShort
            seen.size < ws.size * MIN_UNIQUE_SHARE -> ReasonProblem.Repetitive
            else -> null
        }
        return ReasonCheck(ws.size, counted, needed, problem)
    }
}
