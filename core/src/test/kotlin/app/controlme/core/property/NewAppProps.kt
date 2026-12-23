package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

/** For 24 hours after you install an app for the first time, changes to its rules start right away. */
class NewAppProps : FunSpec({
    val env = Gens.env
    val NEW = "brand.new"
    fun installed(r: Rules, pkg: String, at: Long = Gens.BASE) =
        Core.step(env, State(rules = r, setupDoneAt = 0L), Event.PackageAdded(pkg, at)).state

    test("a new app's own rules change right away, and only during its first 24 hours") {
        checkAll(Gens.rules, Gens.appRules, Gens.appRules, Arb.long(0L..48 * Time.HOUR)) { r, first, second, wait ->
            val at = Gens.BASE + wait
            var s = installed(r, NEW)
            s = Core.step(env, s, Event.EditRules(Edit.SetApp(NEW, first.copy(group = Group.Controlled)), Gens.BASE)).state
            val before = s.rules
            s = Core.step(env, s, Event.EditRules(Edit.SetApp(NEW, second), at)).state
            val want = Strictness.apply(before, Edit.SetApp(NEW, second))
            val looser = Strictness.compare(before, want, Time.day(at, env.zone), s.plans) == Dir.Looser
            s.rules shouldBe if (wait < Core.NEW_APP_GRACE_MS || !looser) want else before
        }
    }

    test("a new app doesn't let you loosen anything else") {
        checkAll(Gens.rules, Gens.edit) { r, e ->
            val s = installed(r, NEW)
            val plain = Core.step(env, State(rules = r, setupDoneAt = 0L), Event.EditRules(e, Gens.BASE)).state
            val with = Core.step(env, s, Event.EditRules(e, Gens.BASE)).state
            with.rules shouldBe plain.rules
        }
    }

    test("installing an app again doesn't make it new") {
        checkAll(Gens.rules, Arb.long(Core.NEW_APP_GRACE_MS..30 * 24 * Time.HOUR), Arb.boolean()) { r, later, seenInstall ->
            var s = if (seenInstall) installed(r, NEW) else State(rules = r, setupDoneAt = 0L)
            s = Core.step(env, s, Event.PackageRemoved(NEW, Gens.BASE + later)).state
            s = Core.step(env, s, Event.PackageAdded(NEW, Gens.BASE + later + 1)).state
            Core.newAppGraceEndsAt(s, NEW, Gens.BASE + later + 1) shouldBe null
        }
    }

    test("an app you've used or set rules for isn't new") {
        checkAll(Gens.pkg, Gens.appRules) { p, a ->
            val ruled = installed(Rules(apps = mapOf(p to a)), p)
            Core.newAppGraceEndsAt(ruled, p, Gens.BASE) shouldBe null
            val used = State(usage = mapOf(Gens.BASE_DAY - 3 to mapOf(p to 1L)), setupDoneAt = 0L)
            Core.newAppGraceEndsAt(Core.step(env, used, Event.PackageAdded(p, Gens.BASE)).state, p, Gens.BASE) shouldBe null
        }
    }

    test("a list with a new app on it isn't guarded, but ControlMe's own page is") {
        val list = listOf("Accessibility", "Downloaded apps", "ControlMe", "Notes")
        fun page(texts: List<String>, new: Set<String>) = GuardPatterns.classify("com.android.settings", texts, "ControlMe", emptyMap(), new)
        page(list, emptySet()) shouldBe Page.ControlMeSettings
        page(list, setOf("Notes")) shouldBe null
        page(listOf("ControlMe", "Use ControlMe", "Notes"), setOf("Notes")) shouldBe Page.ControlMeSettings
        page(listOf("ControlMe", "Force stop", "Uninstall", "Permissions"), setOf("Notes")) shouldBe Page.ControlMeSettings
    }
})
