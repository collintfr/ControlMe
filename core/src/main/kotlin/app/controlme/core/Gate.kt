package app.controlme.core

import kotlinx.serialization.Serializable

@Serializable
enum class BlockReason { Banned, Lockdown, OutsideAllowedTimes, OpensUsedUp, NeedsOverride, AppLimit, DailyTotal, GroupLimit }

sealed interface Verdict {
    data object Allow : Verdict
    data class Breather(val seconds: Int) : Verdict
    data class Block(val reason: BlockReason) : Verdict
}

/** Decides what happens when you open or keep using an app. */
object Gate {
    fun hasGrant(state: State, target: GrantTarget, at: Long) = state.grants.any { it.target == target && at < it.until }

    /**
     * Rules apply in this order: banned, lockdown, allowed times, opens per day,
     * override every open, app limit, daily total, breather.
     * [newOpen] is true when you switch to the app, false while you keep using it.
     */
    fun check(env: Env, state: State, pkg: String, at: Long, newOpen: Boolean): Verdict {
        if (pkg == env.self || pkg in env.alwaysAllowed) return Verdict.Allow
        val r = state.rules.effective(pkg)
        if (r.group == Group.Essential) return Verdict.Allow
        if (r.group == Group.Banned) return Verdict.Block(BlockReason.Banned)
        if (Lockdowns.current(state.rules.lockdown, at, env.zone) != null &&
            !hasGrant(state, GrantTarget.Lockdown, at)
        ) return Verdict.Block(BlockReason.Lockdown)
        if (r.group == Group.NotCounted) return Verdict.Allow
        if (hasGrant(state, GrantTarget.App(pkg), at)) return Verdict.Allow

        val day = Time.day(at, env.zone)
        if (r.group == Group.Controlled) {
            if (r.allowedTimes.isNotEmpty() && r.allowedTimes.none { Time.minuteOfDay(at, env.zone) in it }) {
                return Verdict.Block(BlockReason.OutsideAllowedTimes)
            }
            val maxOpens = r.maxOpensPerDay
            if (newOpen && maxOpens != null && Usage.poolOpens(state, day, pkg) >= maxOpens) {
                return Verdict.Block(BlockReason.OpensUsedUp)
            }
            if (newOpen && r.overrideEveryOpen) return Verdict.Block(BlockReason.NeedsOverride)
        }
        Limits.appMin(state, day, pkg)?.let { lim ->
            if (Usage.poolMs(state, day, pkg) >= lim * Time.MINUTE) {
                return Verdict.Block(if (state.rules.pool(pkg).size > 1) BlockReason.GroupLimit else BlockReason.AppLimit)
            }
        }
        if (Usage.counts(state.rules, env, pkg)) {
            Limits.totalMin(state, day)?.let { lim ->
                if (Usage.totalMs(state, env, day) >= lim * Time.MINUTE) return Verdict.Block(BlockReason.DailyTotal)
            }
        }
        val wait = r.breatherSec
        if (newOpen && r.group == Group.Controlled && wait != null && wait > 0 &&
            (state.breatherPass[pkg] ?: Long.MIN_VALUE) < at
        ) return Verdict.Breather(wait)
        return Verdict.Allow
    }

    /** When the block lifts by itself, if it does. */
    fun opensAgainAt(env: Env, state: State, pkg: String, reason: BlockReason, at: Long): Long? {
        val zone = env.zone
        val tomorrow = Time.startOfDay(Time.day(at, zone) + 1, zone)
        return when (reason) {
            BlockReason.Banned -> null
            BlockReason.Lockdown -> Lockdowns.current(state.rules.lockdown, at, zone)?.endsAt
            BlockReason.OutsideAllowedTimes -> {
                val windows = state.rules.effective(pkg).allowedTimes
                val today = Time.day(at, zone)
                (today..today + 1).flatMap { d -> windows.map { Time.at(d, it.start, zone) } }.filter { it > at }.minOrNull()
            }
            BlockReason.NeedsOverride -> null
            BlockReason.OpensUsedUp, BlockReason.AppLimit, BlockReason.DailyTotal, BlockReason.GroupLimit -> tomorrow
        }
    }
}
