package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.orNull
import io.kotest.property.checkAll

/** App overrides and rule overrides come from separate banks. */
class BankProps : FunSpec({
    val env = Gens.env

    test("an override only uses its own bank") {
        checkAll(Gens.rules, Gens.target, Arb.int(0..5), Arb.int(0..5)) { r, t, apps, rules ->
            val s = State(rules = r, setupDoneAt = 0L, hadBankReset = true, overrideWeek = Time.weekStart(Gens.BASE_DAY),
                overridesUsed = apps, ruleOverridesUsed = rules)
            val after = Core.step(env, s, Event.OverrideEarned(t, 10, Gens.BASE)).state
            if (t.bank == Bank.Apps) after.ruleOverridesUsed shouldBe rules else after.overridesUsed shouldBe apps
        }
    }

    test("an empty bank doesn't stop overrides from the other bank") {
        checkAll(Gens.rules, Gens.pkg) { r, p ->
            val none = State(rules = r.copy(overrides = r.overrides.copy(weeklyBudget = 0, ruleBudget = 1)), setupDoneAt = 0L)
            Core.step(env, none, Event.OverrideEarned(OverrideTarget.App(p), 10, Gens.BASE)).state.grants shouldBe emptyList()
            Core.step(env, none, Event.OverrideEarned(OverrideTarget.Settings, 10, Gens.BASE)).state.grants.size shouldBe 1
        }
    }

    test("the update fills both banks once, and only once") {
        checkAll(Gens.rules, Arb.int(1..9), Arb.int(1..9)) { r, apps, rules ->
            val old = State(rules = r, setupDoneAt = 0L, overrideWeek = Time.weekStart(Gens.BASE_DAY), overridesUsed = apps, ruleOverridesUsed = rules)
            val updated = Core.step(env, old, Event.ServiceStarted(Gens.BASE)).state
            (updated.overridesUsed to updated.ruleOverridesUsed) shouldBe (0 to 0)
            val used = updated.copy(overridesUsed = apps, ruleOverridesUsed = rules)
            val reset = Core.step(env, used.copy(setupDoneAt = null), Event.EditRules(Edit.ResetAll, Gens.BASE + 1)).state
            for (s in listOf(used, reset)) {
                val next = Core.step(env, s, Event.ServiceStarted(Gens.BASE + 2)).state
                (next.overridesUsed to next.ruleOverridesUsed) shouldBe (apps to rules)
            }
        }
    }

    test("settings saved before the banks split give the rule bank the same number") {
        checkAll(Arb.int(0..14).orNull(0.2)) { n ->
            val old = if (n == 3) "{}" else """{"rules":{"overrides":{"weeklyBudget":$n}}}"""
            stateFromJson(old).rules.overrides.ruleBudget shouldBe n
        }
    }
})
