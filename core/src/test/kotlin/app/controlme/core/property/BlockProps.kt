package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.property.PropTestConfig
import io.kotest.property.checkAll

/** You can't get around a block by swiping it away or by opening something on top of the app. */
class BlockProps : FunSpec({
    val cfg = PropTestConfig(iterations = 300)
    val env = Gens.env

    test("whatever happened before, a blocked app in front is blocked on the next tick") {
        checkAll(cfg, Gens.rules, Gens.events, Gens.pkg) { r, evs, p ->
            // A browser's time can belong to the app that opened it, so it follows that app's rules.
            if (p in env.helpers) return@checkAll
            val (s, _) = Gens.run(State(rules = r, setupDoneAt = 0L), evs)
            val at = (evs.lastOrNull()?.at ?: Gens.BASE) + 1000
            val now = Core.step(env, s, Event.Tick(at, p))
            if (Gate.check(env, now.state, p, at, newOpen = false) !is Verdict.Block) return@checkAll
            // The reason can differ, because some rules only apply when you open an app.
            now.effects.filterIsInstance<Effect.Block>().map { it.pkg } shouldContain p
            // You swiped the block away. It comes back, every time.
            val again = Core.step(env, now.state, Event.Tick(at + 1000, p))
            again.effects.filterIsInstance<Effect.Block>().map { it.pkg } shouldContain p
        }
    }

    test("a keyboard never ends the session or stops the clock") {
        checkAll(cfg, Gens.rules, Gens.pkg) { r0, p ->
            val r = r0.copy(lockdown = Lockdown(), breakReminderMin = null)
            val open = Core.step(env, State(rules = r, setupDoneAt = 0L), Event.Tick(Gens.BASE, p)).state
            if (open.session?.pkg != p) return@checkAll
            val typing = Core.step(env, open, Event.Foreground(Gens.KEYBOARD, Gens.BASE + 1000)).state
            typing.session?.pkg shouldBe p
            val later = Core.step(env, typing, Event.Tick(Gens.BASE + 61_000, p)).state
            Usage.appMs(later, Gens.BASE_DAY, p) shouldBe 61_000L
        }
    }

    test("a tick tells you no more than once about the same thing") {
        checkAll(cfg, Gens.rules, Gens.events, Gens.pkg) { r, evs, p ->
            val (s, _) = Gens.run(State(rules = r, setupDoneAt = 0L), evs)
            val fx = Core.step(env, s, Event.Tick((evs.lastOrNull()?.at ?: Gens.BASE) + 1000, p)).effects
            fx.toSet().size shouldBe fx.size
        }
    }
})
