package app.controlme.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Looser changes wait, but screens show them right away. This works out what your rules will be once every waiting
 * change starts, and how a new change fits in with the ones already waiting. [State.rules] always holds the rules in force.
 */
object Waiting {
    /** [rules] once [pending] starts. Leaves out a reset, because that starts setup again instead of changing a rule. */
    fun planned(rules: Rules, pending: List<PendingChange>): Rules =
        pending.filter { it.edit !is Edit.ResetAll }.sortedBy { it.effectiveAt }.fold(rules) { r, p -> Strictness.apply(r, p.edit) }

    /** [s] with the rules you'll have. Only for showing and changing rules. Never use it to decide what to block. */
    fun planned(s: State): State = planned(s.rules, s.pending).let { s.copy(rules = it, plans = records(s, it)) }

    /** The step-down records that still fit [rules]. A new plan starts without one. */
    private fun records(s: State, rules: Rules): Map<String, PlanRecord> = s.plans.filterKeys { k ->
        if (k == Limits.TOTAL_KEY) rules.totalPlan == s.rules.totalPlan
        else (rules.appPlans.keys + s.rules.appPlans.keys).none { Limits.appKey(it) == k && rules.appPlans[it] != s.rules.appPlans[it] }
    }

    /** What [rules] say now about the thing [e] changes, as an edit with the same key. */
    fun current(rules: Rules, e: Edit): Edit = when (e) {
        is Edit.ResetAll -> e
        is Edit.SetApp -> e.copy(rules = rules.app(e.pkg))
        is Edit.SetDailyTotal -> Edit.SetDailyTotal(rules.dailyTotalMin)
        is Edit.SetTotalPlan -> Edit.SetTotalPlan(rules.totalPlan)
        is Edit.SetAppPlan -> e.copy(plan = rules.appPlans[e.pkg])
        is Edit.SetLockdown -> Edit.SetLockdown(rules.lockdown)
        is Edit.SetOverrides -> Edit.SetOverrides(rules.overrides)
        is Edit.SetBreakReminder -> Edit.SetBreakReminder(rules.breakReminderMin)
        is Edit.SetGroup -> e.copy(group = rules.groups[e.id])
        is Edit.SetLoosenDelay -> Edit.SetLoosenDelay(rules.loosenDelayMin)
        is Edit.SetGrace -> Edit.SetGrace(rules.grace)
        is Edit.SetGuard -> Edit.SetGuard(rules.guardSettings)
        is Edit.SetFeed -> e.copy(rules = Feeds.rules(rules, e.feed))
        is Edit.SetFeedTimer -> Edit.SetFeedTimer(rules.feedTimer)
        is Edit.SetSiteExceptions -> e.copy(sites = rules.siteExceptions[e.category].orEmpty())
        is Edit.SetEmergencyHours -> Edit.SetEmergencyHours(rules.emergencyHours)
    }

    /**
     * Makes the same change to [now] that turns [shown] into [want]. You change a rule on a screen that also shows
     * waiting changes, so this finds the part you changed just now. That part may be stricter, and then it can start.
     */
    fun sameChange(now: Edit, shown: Edit, want: Edit): Edit {
        if (now == shown) return want
        fun json(e: Edit) = CoreJson.encodeToJsonElement(Edit.serializer(), e)
        return runCatching { CoreJson.decodeFromJsonElement(Edit.serializer(), merge(json(now), json(shown), json(want))!!) }.getOrDefault(want)
    }

    private fun merge(now: JsonElement?, shown: JsonElement?, want: JsonElement?): JsonElement? = when {
        shown == want -> now
        now is JsonObject && shown is JsonObject && want is JsonObject && setOf(now["type"], shown["type"], want["type"]).size == 1 ->
            JsonObject((now.keys + shown.keys + want.keys).mapNotNull { k -> merge(now[k], shown[k], want[k])?.let { k to it } }.toMap())
        // A list that's missing is empty.
        (now ?: shown ?: want) is JsonArray -> {
            fun list(e: JsonElement?) = (e as? JsonArray).orEmpty()
            JsonArray((list(now) - (list(shown) - list(want).toSet()).toSet() + (list(want) - list(shown).toSet())).distinct())
        }
        else -> want
    }

    /** Applies or queues [edit]. [instant] means every change starts now. [apply] puts an edit in force. */
    fun add(s: State, edit: Edit, at: Long, today: Int, instant: Boolean, ignore: Set<String>, apply: (State, Edit) -> State): State {
        val others = s.pending.filterNot { it.edit.key == edit.key }
        fun looser(e: Edit) = Strictness.compare(s.rules, Strictness.apply(s.rules, e), today, s.plans, ignore) == Dir.Looser
        val late = PendingChange(s.nextId, edit, at + s.rules.loosenDelayMin * Time.MINUTE)
        // A reset also undoes setup, which turns every change instant, so it always counts as looser.
        if (instant || (edit !is Edit.ResetAll && !looser(edit))) {
            val done = apply(s, edit)
            return done.copy(pending = settle(done.rules, others, edit))
        }
        if (edit is Edit.ResetAll) return s.copy(pending = others + late, nextId = s.nextId + 1)

        // Start the stricter part of the change now. The rest waits.
        val shown = planned(s.rules, s.pending)
        val was = current(s.rules, edit)
        val part = sameChange(was, current(shown, edit), edit)
        val next = if (part != was && !looser(part)) apply(s, part) else s
        val want = Strictness.apply(shown, edit)
        if (planned(next.rules, others) == want) return next.copy(pending = others)
        // If this doesn't loosen what would have started anyway, don't start the wait over.
        val onTime = s.pending.firstOrNull { it.edit.key == edit.key }?.let { old ->
            val then = planned(s.rules, s.pending.filter { it.effectiveAt <= old.effectiveAt })
            val dir = Strictness.compare(then, Strictness.apply(then, edit), today, records(s, then))
            old.copy(edit = edit).takeIf { dir != Dir.Looser && planned(next.rules, others + it) == want }
        }
        return next.copy(pending = others + (onTime ?: late), nextId = if (onTime == null) s.nextId + 1 else s.nextId)
    }

    /** An app you just put in a group stays there, even if a waiting change to another group names it. */
    private fun settle(rules: Rules, pending: List<PendingChange>, edit: Edit): List<PendingChange> {
        val moved = (edit as? Edit.SetGroup)?.group?.apps.orEmpty()
        return pending.mapNotNull { p ->
            val e = p.edit as? Edit.SetGroup ?: return@mapNotNull p
            val g = e.group?.takeIf { it.apps.any(moved::contains) } ?: return@mapNotNull p
            p.copy(edit = e.copy(group = g.copy(apps = g.apps - moved))).takeIf { Strictness.apply(rules, it.edit) != rules }
        }
    }
}
