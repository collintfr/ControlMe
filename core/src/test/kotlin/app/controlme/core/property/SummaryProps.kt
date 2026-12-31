package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.checkAll

class SummaryProps : FunSpec({
    val at = Time.at(Gens.BASE_DAY, 12 * 60, Gens.env.zone)

    test("the group view adds up to the app view, with each app in one row") {
        checkAll(Gens.rules, Gens.usage) { r, u ->
            val apps = Summary.today(Gens.env, State(rules = r, usage = u), at).apps
            val groups = Summary.byGroup(r, apps)
            groups.sumOf { it.usedMs } shouldBe apps.sumOf { it.usedMs }
            groups.flatMap { it.apps }.sorted() shouldBe apps.map { it.pkg }.sorted()
        }
    }

    test("the default app list, which the widget uses, leaves out Not counted apps and nothing else") {
        checkAll(Gens.rules, Gens.usage) { r, u ->
            val t = Summary.today(Gens.env, State(rules = r, usage = u), at)
            t.trackedApps.map { it.pkg } shouldBe
                t.apps.map { it.pkg }.filter { r.effective(it).group != Group.NotCounted }
        }
    }

    test("you're either under your limit or over it, and the times add up") {
        checkAll(Gens.rules, Gens.usage) { r, u ->
            val t = Summary.today(Gens.env, State(rules = r, usage = u), at)
            val limit = t.limitMin?.let { it * Time.MINUTE }
            if (limit == null) { t.overMs shouldBe null; t.leftMs shouldBe null } else {
                t.usedMs shouldBe limit - t.leftMs!! + (t.overMs ?: 0L)
                // The ring is full and red at the same moment.
                (t.overMs != null) shouldBe (t.leftMs == 0L)
                (t.share == 1f || t.overMs == null) shouldBe true
            }
        }
    }

    test("a group's time against its limit matches the time ControlMe enforces") {
        checkAll(Gens.rules, Gens.usage) { r, u ->
            val s = State(rules = r, usage = u)
            // Hiding untracked apps must not change it.
            val apps = Summary.today(Gens.env, s, at).apps.filter { it.tracked }
            for (g in Summary.byGroup(r, apps)) if (g.limitMin != null) {
                val follower = g.apps.firstOrNull { r.followsGroup(it) } ?: continue
                g.limitUsedMs shouldBe Usage.poolMs(s, Gens.BASE_DAY, follower)
            }
        }
    }
})
