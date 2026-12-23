package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

/** Time in a helper, like a file picker or a browser, counts on the app that opened it. */
class HelperProps : FunSpec({
    val env = Gens.env
    val opener = Arb.element(Gens.pkgs - Gens.BROWSER)
    val helper = Arb.element(Gens.BROWSER, Gens.PICKER)
    val ms = Arb.long(1L..Core.MAX_GAP_MS)
    val open = Rules()

    fun State.used(p: String) = Usage.appMs(this, Gens.BASE_DAY, p)

    test("time in a helper counts only on the app that opened it") {
        checkAll(opener, helper, ms, ms, ms) { a, h, t1, t2, t3 ->
            val t = Gens.BASE
            val (s, _) = Gens.run(State(rules = open), listOf(
                Event.Foreground(a, t), Event.Foreground(h, t + t1), Event.Foreground(a, t + t1 + t2), Event.ScreenOff(t + t1 + t2 + t3)))
            s.used(a) shouldBe t1 + t2 + t3
            s.used(h) shouldBe 0L
            // Coming back isn't a new open.
            Usage.opens(s, Gens.BASE_DAY, a) shouldBe 1
        }
    }

    test("a helper you open yourself, from the home screen, counts on itself") {
        checkAll(opener, ms, ms) { a, t1, t2 ->
            val t = Gens.BASE
            val (s, _) = Gens.run(State(rules = open), listOf(
                Event.Foreground(a, t), Event.Foreground(Gens.LAUNCHER, t + t1), Event.Foreground(Gens.BROWSER, t + t1), Event.ScreenOff(t + t1 + t2)))
            s.used(a) shouldBe t1
            s.used(Gens.BROWSER) shouldBe t2
        }
    }

    test("turning the screen off and on keeps counting on the app that opened the helper") {
        checkAll(opener, helper, ms, ms, Arb.boolean()) { a, h, t1, t2, home ->
            val t = Gens.BASE
            val off = listOf(Event.Foreground(a, t), Event.Foreground(h, t), Event.ScreenOff(t + t1))
            val on = t + t1 + Time.HOUR
            val back = if (home) listOf(Event.Foreground(Gens.LAUNCHER, on)) else emptyList()
            val (s, _) = Gens.run(State(rules = open), off + back + listOf(Event.Foreground(h, on), Event.ScreenOff(on + t2)))
            s.used(a) shouldBe if (home) t1 else t1 + t2
        }
    }

    test("a helper can't get around a ban or lockdown") {
        checkAll(Gens.rules, opener, Gens.usage, Arb.long(0L..7 * 24 * Time.HOUR)) { r, a, u, off ->
            val at = Gens.BASE + off
            val s = State(rules = r, usage = u, setupDoneAt = 0L, session = Session(a, at, at))
            val d = Core.step(env, s, Event.Foreground(Gens.BROWSER, at))
            val own = Helpers.ownBlock(env, d.state.copy(session = null), Gens.BROWSER, at)
            if (own != null) d.effects.filterIsInstance<Effect.Block>().single().let { it.pkg to it.reason } shouldBe (Gens.BROWSER to own)
        }
    }

    test("Android's own screens are never covered, whatever your rules are") {
        checkAll(Gens.rules, Gens.usage, opener, Arb.long(0L..7 * 24 * Time.HOUR)) { r, u, a, off ->
            val at = Gens.BASE + off
            for (session in listOf(null, Session(a, at, at))) {
                val s = State(rules = r, usage = u, setupDoneAt = 0L, session = session)
                val (_, fx) = Gens.run(s, listOf(Event.Foreground(Gens.PICKER, at), Event.Tick(at + Time.MINUTE)))
                fx.filterIsInstance<Effect.Block>() shouldBe emptyList()
            }
        }
    }

    test("an app over its limit can't keep going in a browser") {
        checkAll(opener, ms) { a, t1 ->
            val r = Rules(apps = mapOf(a to AppRules(Group.Controlled, dailyLimitMin = 1)))
            val s = State(rules = r, usage = mapOf(Gens.BASE_DAY to mapOf(a to Time.MINUTE - 1)), setupDoneAt = 0L)
            val (end, fx) = Gens.run(s, listOf(Event.Foreground(a, Gens.BASE), Event.Foreground(Gens.BROWSER, Gens.BASE), Event.Tick(Gens.BASE + t1)))
            fx.filterIsInstance<Effect.Block>().single().pkg shouldBe a
            end.session shouldBe null
        }
    }
})
