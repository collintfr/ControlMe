package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

class GroupProps : FunSpec({
    val cfg = PropTestConfig(iterations = 300)
    val env = Gens.env
    val today = Gens.BASE_DAY
    val noon = Gens.BASE + 12 * Time.HOUR

    /** Rules with one Controlled group and nothing else that could block. */
    fun oneGroup(apps: Set<String>, limit: Int, mode: GroupMode) = Rules(
        groups = mapOf("g" to AppGroup("G", apps, AppRules(group = Group.Controlled, dailyLimitMin = limit), mode)),
    )

    test("an app is never in more than one group") {
        checkAll(cfg, Gens.rules, Arb.list(Gens.edit, 0..6)) { r, edits ->
            val out = edits.fold(r) { acc, e -> Strictness.apply(acc, e) }
            for (p in Gens.pkgs) out.groups.values.count { p in it.apps } shouldBeLessThanOrEqual 1
        }
    }

    test("new apps to sort are never in a group, never repeat, and are never always-allowed apps") {
        checkAll(cfg, Gens.rules, Gens.events) { r, evs ->
            var s = Core.step(env, State(rules = r), Event.SetupFinished(Gens.BASE)).state
            for (e in evs) {
                s = Core.step(env, s, e).state
                s.newApps.toSet().size shouldBe s.newApps.size
                for (p in s.newApps) {
                    s.rules.groupOf(p) shouldBe null
                    (p in env.alwaysAllowed || p == env.self) shouldBe false
                }
            }
        }
    }

    test("before setup is done, new apps aren't queued") {
        checkAll(cfg, Gens.pkg, Gens.rules) { p, r ->
            Core.step(env, State(rules = r), Event.PackageAdded(p, noon)).state.newApps shouldBe emptyList()
        }
    }

    test("add apps lists apps in no group, plus apps in other groups only when you ask") {
        checkAll(cfg, Gens.rules, Arb.boolean()) { r, others ->
            val id = r.groups.keys.firstOrNull() ?: "new"
            val shown = r.addChoices(Gens.pkgs, id, others).toSet()
            for (p in Gens.pkgs) {
                val now = r.groupOf(p)?.first
                (p in shown) shouldBe when {
                    now == null -> true
                    now == id -> false
                    else -> others
                }
            }
        }
    }

    test("in a shared group, once the apps together reach the limit, every app in it is blocked") {
        checkAll(cfg, Arb.list(Gens.pkg, 2..5), Arb.int(1..120), Gens.usage) { members, limit, u ->
            val apps = members.toSet()
            val s = State(rules = oneGroup(apps, limit, GroupMode.Shared), usage = u)
            val used = apps.sumOf { u[today]?.get(it) ?: 0L }
            for (p in apps) {
                val v = Gate.check(env, s, p, noon, false)
                if (used >= limit * Time.MINUTE) {
                    v shouldBe Verdict.Block(if (apps.size > 1) BlockReason.GroupLimit else BlockReason.AppLimit)
                } else v shouldBe Verdict.Allow
            }
        }
    }

    test("in an each-app group, one app's use never blocks another app") {
        checkAll(cfg, Arb.list(Gens.pkg, 2..5), Arb.int(1..120), Gens.usage) { members, limit, u ->
            val apps = members.toSet()
            val s = State(rules = oneGroup(apps, limit, GroupMode.EachApp), usage = u)
            for (p in apps) {
                val blocked = Gate.check(env, s, p, noon, false) != Verdict.Allow
                blocked shouldBe ((u[today]?.get(p) ?: 0L) >= limit * Time.MINUTE)
            }
        }
    }

    test("an app's own rules win over its group's rules") {
        checkAll(cfg, Gens.rules, Gens.pkg, Gens.appRules) { r0, p, own ->
            val r = r0.copy(apps = r0.apps + (p to own))
            r.effective(p) shouldBe if (own.group == Group.Normal) (r.groupOf(p)?.second?.rules ?: own) else own
        }
    }

    test("adding an app that's in no group to a group with a shared limit is never looser") {
        checkAll(cfg, Gens.rules, Gens.pkg, Arb.int(0..300)) { r0, p, limit ->
            val r = r0.copy(apps = r0.apps - p, groups = r0.groups.mapValues { (_, g) -> g.copy(apps = g.apps - p) })
            val (id, g) = r.groups.entries.firstOrNull { it.value.rules.group == Group.Controlled }?.toPair() ?: return@checkAll
            val bigger = g.copy(apps = g.apps + p, mode = GroupMode.Shared, rules = g.rules.copy(dailyLimitMin = limit, countsTowardTotal = true))
            val before = Strictness.apply(r, Edit.SetGroup(id, g.copy(mode = GroupMode.Shared, rules = bigger.rules)))
            Strictness.compare(before, Strictness.apply(before, Edit.SetGroup(id, bigger)), today) shouldNotBe Dir.Looser
        }
    }

    test("switching a group from each-app to shared is never looser") {
        checkAll(cfg, Gens.rules, Gens.groupId) { r, id ->
            val g = r.groups[id] ?: return@checkAll
            val each = Strictness.apply(r, Edit.SetGroup(id, g.copy(mode = GroupMode.EachApp)))
            Strictness.compare(each, Strictness.apply(each, Edit.SetGroup(id, g.copy(mode = GroupMode.Shared))), today) shouldNotBe Dir.Looser
        }
    }

    test("before setup is done, every change starts right away") {
        checkAll(cfg, Gens.rules, Arb.list(Gens.edit, 1..6)) { r, edits ->
            var s = State(rules = r)
            edits.forEachIndexed { i, e -> s = Core.step(env, s, Event.EditRules(e, noon + i * Time.MINUTE)).state }
            s.pending shouldBe emptyList()
            s.rules shouldBe edits.fold(r) { acc, e -> Strictness.apply(acc, e) }
        }
    }

    test("during the grace period changes start right away; without it, looser ones wait") {
        checkAll(cfg, Gens.rules, Gens.edit, Arb.long(0L until Core.SETUP_GRACE_MS)) { r, e, after ->
            val done = noon
            for (grace in listOf(true, false)) {
                val s0 = Core.step(env, State(rules = r.copy(grace = grace)), Event.SetupFinished(done)).state
                val s = Core.step(env, s0, Event.EditRules(e, done + after)).state
                val looser = Strictness.compare(s0.rules, Strictness.apply(s0.rules, e), Time.day(done + after, env.zone), Limits.settlePlans(s0, env, Time.day(done + after, env.zone)).plans) == Dir.Looser
                (s.pending.isNotEmpty()) shouldBe (!grace && looser)
            }
        }
    }

    test("after the grace period, looser changes wait") {
        checkAll(cfg, Gens.rules, Gens.edit, Arb.long(Core.SETUP_GRACE_MS..3 * Core.SETUP_GRACE_MS)) { r, e, after ->
            val s0 = Core.step(env, State(rules = r), Event.SetupFinished(noon)).state
            val t = noon + after
            val looser = Strictness.compare(s0.rules, Strictness.apply(s0.rules, e), Time.day(t, env.zone), Limits.settlePlans(s0, env, Time.day(t, env.zone)).plans) == Dir.Looser
            Core.step(env, s0, Event.EditRules(e, t)).state.pending.isNotEmpty() shouldBe looser
        }
    }

    test("finishing setup again doesn't restart the grace period") {
        checkAll(cfg, Gens.rules, Arb.long(1L..10 * Core.SETUP_GRACE_MS)) { r, later ->
            val s = Core.step(env, State(rules = r), Event.SetupFinished(noon)).state
            Core.step(env, s, Event.SetupFinished(noon + later)).state.setupDoneAt shouldBe noon
        }
    }

    test("the wait for looser changes stays between 15m and 24h") {
        checkAll(cfg, Gens.rules, Arb.int(-100..5000)) { r, m ->
            Strictness.apply(r, Edit.SetLoosenDelay(m)).loosenDelayMin shouldBe m.coerceIn(15, 24 * 60)
        }
    }
})

class ClusterProps : FunSpec({
    val cfg = PropTestConfig(iterations = 300)
    val known = Clusters.KNOWN.keys.toList()
    val app: Arb<InstalledApp> = arbitrary {
        val pkg = Arb.choice(Arb.element(known), Arb.string(3..12, Codepoint.az()).map { "com.$it" }, Arb.element("com.x.games.y", "game.z")).bind()
        val words = Clusters.WORDS.values.flatten().toList()
        val label = Arb.list(Arb.choice(Arb.element(words), Arb.string(3..8, Codepoint.az())), 1..3).bind().joinToString(" ")
        InstalledApp(pkg, label, Arb.enum<AppCategory>().orNull(0.5).bind(), Arb.set(Arb.enum<AppSignal>(), 0..3).bind())
    }

    test("every app lands in at most one suggested group, and each group has apps") {
        checkAll(cfg, Arb.list(app, 0..30)) { apps ->
            val groups = Clusters.suggest(apps)
            for (a in apps) groups.values.count { a.pkg in it.apps } shouldBeLessThanOrEqual 1
            groups.values.forEach { it.apps.isEmpty() shouldBe false }
        }
    }

    test("the apps treated as a kind are exactly the ones whose rules say so") {
        checkAll(cfg, Gens.rules, Arb.enum<Group>()) { r, kind ->
            val known = r.apps.keys + r.groups.values.flatMap { it.apps }
            r.appsTreatedAs(kind) shouldBe known.filter { r.effective(it).group == kind }.toSet()
        }
    }

    test("moving an app puts it in that group, and moving it to no group takes it out") {
        checkAll(cfg, Gens.rules, Gens.pkg) { r, pkg ->
            fun Rules.after(to: String?) = moveApp(pkg, to)?.let { Strictness.apply(this, it) } ?: this
            for (id in r.groups.keys) r.after(id).groupOf(pkg)?.first shouldBe id
            r.after(null).groupOf(pkg) shouldBe null
        }
    }

    test("an app goes where kindOf says") {
        checkAll(cfg, Arb.list(app, 0..30)) { apps ->
            val groups = Clusters.suggest(apps)
            for (a in apps.distinctBy { it.pkg }) groups.entries.firstOrNull { a.pkg in it.value.apps }?.key shouldBe Clusters.kindOf(a)?.id
        }
    }

    test("a guess has enough points and beats every other group, or there is no guess") {
        checkAll(cfg, app) { a ->
            val k = Clusters.kindOf(a)
            if (a.pkg in Clusters.KNOWN) return@checkAll
            val sc = Clusters.scores(a)
            if (k == null) {
                val top = sc.values.sortedDescending()
                (top.isEmpty() || top[0] < Clusters.MIN_SCORE || (top.size > 1 && top[0] == top[1])) shouldBe true
            } else {
                sc.getValue(k) shouldBeGreaterThanOrEqual Clusters.MIN_SCORE
                sc.filterKeys { it != k }.values.all { it < sc.getValue(k) } shouldBe true
            }
        }
    }

    test("more clues for the guessed group never change the guess") {
        checkAll(cfg, app, Arb.enum<AppSignal>()) { a, sig ->
            val k = Clusters.kindOf(a) ?: return@checkAll
            if (a.pkg in Clusters.KNOWN) return@checkAll
            val more = a.copy(signals = a.signals + sig)
            if (Clusters.scores(more).filterKeys { it != k } == Clusters.scores(a).filterKeys { it != k }) {
                Clusters.kindOf(more) shouldBe k
            }
        }
    }

    test("each well-known app is listed in only one group") {
        val all = Clusters.KNOWN_LISTS.flatMap { it.second }
        all.groupingBy { it }.eachCount().filterValues { it > 1 }.keys shouldBe emptySet()
    }

    test("every suggested group has a different id and name") {
        Clusters.KINDS.map { it.id }.toSet().size shouldBe Clusters.KINDS.size
        Clusters.KINDS.map { it.name }.toSet().size shouldBe Clusters.KINDS.size
    }

    test("well-known apps always go to their own group") {
        checkAll(cfg, Arb.element(known), Arb.enum<AppCategory>().orNull()) { pkg, cat ->
            Clusters.kindOf(InstalledApp(pkg, pkg, cat)) shouldBe Clusters.KNOWN[pkg]
        }
    }

    test("a suggested limit is at least 15m, a multiple of 5, and not above what you use now") {
        checkAll(cfg, Arb.long(1L..12 * Time.HOUR), Arb.int(15..120)) { avg, fallback ->
            val m = Clusters.suggestedLimit(avg, fallback)
            m shouldBeGreaterThanOrEqual 15
            m % 5 shouldBe 0
            if (avg >= 15 * Time.MINUTE) (m * Time.MINUTE <= avg) shouldBe true
        }
    }
})
