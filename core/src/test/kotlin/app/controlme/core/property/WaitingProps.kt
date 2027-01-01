package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.orNull
import io.kotest.property.checkAll

/** Screens show waiting changes right away, but the rules in force don't get looser early. */
class WaitingProps : FunSpec({
    val cfg = PropTestConfig(iterations = 400)
    val env = Gens.env
    val edits = Arb.list(Gens.edit, 1..5)

    fun start(r: Rules) = Core.step(env, State(rules = r.copy(loosenDelayMin = 24 * 60), setupDoneAt = 0L), Event.Tick(Gens.BASE)).state
    /** Makes each change an hour after the last, and gives [check] the state before and after it. */
    fun each(r: Rules, es: List<Edit>, check: (before: State, edit: Edit, after: State, at: Long) -> Unit): State {
        var s = start(r)
        es.filter { it !is Edit.ResetAll && it !is Edit.SetLoosenDelay }.forEachIndexed { i, e ->
            val at = Gens.BASE + (i + 1) * Time.HOUR
            val next = Core.step(env, s, Event.EditRules(e, at)).state
            check(s, e, next, at)
            s = next
        }
        return s
    }

    test("the screen shows every change as soon as you make it") {
        checkAll(cfg, Gens.rules, edits) { r, es ->
            each(r, es) { before, e, after, _ ->
                val shown = Waiting.planned(after).rules
                shown shouldBe Strictness.apply(shown, e)
                Waiting.current(shown, e) shouldBe Waiting.current(Strictness.apply(before.rules, e), e)
            }
        }
    }

    test("no change makes the rules in force looser right away") {
        checkAll(cfg, Gens.rules, edits) { r, es ->
            each(r, es) { before, _, after, _ ->
                Strictness.compare(before.rules, after.rules, Gens.BASE_DAY, before.plans) shouldNotBe Dir.Looser
            }
        }
    }

    test("no looser rule starts before it has waited, however often you change your mind") {
        val appRules = Arb.bind(Arb.int(5..200).orNull(0.2), Arb.int(1..60)) { limit, wait -> AppRules(Group.Controlled, dailyLimitMin = limit, breatherSec = wait) }
        checkAll(cfg, appRules, Arb.list(appRules, 1..5), Arb.long(0L..24 * Time.HOUR - 1)) { first, changes, later ->
            each(Rules(apps = mapOf("yt" to first)), changes.map { Edit.SetApp("yt", it) }) { before, _, after, at ->
                fun State.at(t: Long) = Waiting.planned(rules, pending.filter { it.effectiveAt <= t }).app("yt")
                val was = listOf(before.at(at), before.at(at + later))
                val now = after.at(at + later)
                ((now.dailyLimitMin ?: 999) <= was.maxOf { it.dailyLimitMin ?: 999 }) shouldBe true
                (now.breatherSec!! >= was.minOf { it.breatherSec!! }) shouldBe true
            }
        }
    }

    test("canceling every waiting change shows the rules in force again") {
        checkAll(cfg, Gens.rules, edits) { r, es ->
            val s = each(r, es) { _, _, _, _ -> }
            val end = s.pending.fold(s) { acc, p -> Core.step(env, acc, Event.CancelPending(p.id, Gens.BASE + 9 * Time.HOUR)).state }
            end.rules shouldBe s.rules
            Waiting.planned(end).rules shouldBe s.rules
        }
    }
})
