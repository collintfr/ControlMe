package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

class SystemAppProps : FunSpec({
    val cfg = PropTestConfig(iterations = 300)
    val facts: Arb<AppFacts> = arbitrary {
        AppFacts(
            pkg = Arb.choice(Arb.element(Clusters.KNOWN.keys.toList()), Arb.string(3..12, Codepoint.az()).map { "com.$it" }).bind(),
            preinstalled = Arb.boolean().bind(), hasIcon = Arb.boolean().bind(), browser = Arb.boolean().bind(),
            category = Arb.enum<AppCategory>().orNull(0.6).bind(), jobs = Arb.set(Arb.enum<SystemJob>(), 0..2).bind() - SystemJob.Background,
        )
    }

    test("browsers and apps people use for fun are never system apps") {
        checkAll(cfg, facts) { a ->
            if (a.browser || a.category == AppCategory.Game || Clusters.KNOWN[a.pkg] == Clusters.SOCIAL || Feed.of(a.pkg) != null) {
                SystemApps.why(a) shouldBe null
            }
        }
    }

    test("an app you installed is a system app only if it does a job for the phone") {
        checkAll(cfg, facts) { a ->
            if (!a.preinstalled && (a.jobs - SystemJob.Clock).isEmpty()) SystemApps.why(a) shouldBe null
        }
    }

    test("a custom home screen or keyboard is always a system app") {
        checkAll(cfg, facts, Arb.element(SystemJob.Launcher, SystemJob.Keyboard)) { a, job ->
            val plain = a.copy(pkg = "com.example.mine", browser = false, category = null, jobs = a.jobs + job)
            SystemApps.why(plain).shouldNotBeNull()
        }
    }

    test("a home screen never counts as something on top of an app") {
        checkAll(cfg, Arb.list(facts, 0..20)) { apps ->
            val found = SystemApps.find(apps.map { it.copy(jobs = it.jobs + SystemJob.Launcher) })
            SystemApps.helpers(found).shouldBeEmpty()
        }
    }

    test("system apps never block, count, or start a session, whatever your rules say") {
        checkAll(cfg, Gens.rules, Gens.events, Gens.pkg) { r, evs, p ->
            val env = Gens.env.copy(alwaysAllowed = Gens.env.alwaysAllowed + p, helpers = Gens.env.helpers - p)
            val (s, fx) = Gens.run(State(rules = r), evs, env)
            fx.filterIsInstance<Effect.Breather>().map { it.pkg } shouldNotContain p
            fx.filterIsInstance<Effect.Block>().filter { it.pkg == p }.all { it.reason == BlockReason.Banned } shouldBe true
            Usage.counts(s.rules, env, p) shouldBe false
            s.usage.values.any { p in it } shouldBe false
        }
    }

    test("essential apps always open, and their time counts toward your total") {
        checkAll(cfg, Gens.rules, Gens.usage, Gens.pkg) { r0, u, p ->
            val r = r0.copy(apps = r0.apps + (p to AppRules(group = Group.Essential)))
            val s = State(rules = r, usage = u)
            Gate.check(Gens.env, s, p, Gens.BASE, newOpen = true) shouldBe Verdict.Allow
            Usage.counts(r, Gens.env, p) shouldBe true
            // It never uses up a limit its group shares.
            for (other in Gens.pkgs - p) (p in r.pool(other)) shouldBe false
        }
    }

    test("switching between Essential and Not counted is looser both ways") {
        checkAll(cfg, Gens.rules, Gens.pkg) { r, p ->
            val essential = Strictness.apply(r, Edit.SetApp(p, AppRules(Group.Essential)))
            val notCounted = Strictness.apply(r, Edit.SetApp(p, AppRules(Group.NotCounted)))
            Strictness.compare(essential, notCounted, Gens.BASE_DAY) shouldBe Dir.Looser
            Strictness.compare(notCounted, essential, Gens.BASE_DAY) shouldBe Dir.Looser
        }
    }
})
