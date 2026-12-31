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
     * override every open, app limit, daily total, breather. None apply in an emergency.
     * [newOpen] is true when you switch to the app, false while you keep using it.
     */
    fun check(env: Env, state: State, pkg: String, at: Long, newOpen: Boolean): Verdict {
        if (pkg == env.self || pkg in env.alwaysAllowed) return Verdict.Allow
        if (Emergency.isOn(state, at)) return Verdict.Allow
        val r = state.rules.effective(pkg)
        if (r.group == Group.Essential) return Verdict.Allow
        if (r.group == Group.Banned) return Verdict.Block(BlockReason.Banned)
        if (Lockdowns.current(state.rules.lockdown, at, env.zone) != null &&
            !hasGrant(state, GrantTarget.Lockdown, at)
        ) return Verdict.Block(BlockReason.Lockdown)
        if (r.group == Group.NotCounted) return Verdict.Allow
        if (hasGrant(state, GrantTarget.App(pkg), at)) return Verdict.Allow

        val own = own(env, state, pkg, at, newOpen)
        if (own is Verdict.Block) return own
        val day = Time.day(at, env.zone)
        if (Usage.counts(state.rules, env, pkg) && isUsedUp(Limits.totalMin(state, day)) { Usage.totalMs(state, env, day) }) {
            return Verdict.Block(BlockReason.DailyTotal)
        }
        val hasPass = state.breatherPass[pkg]?.let { at <= it } == true
        return if (hasPass) Verdict.Allow else own
    }

    /** What the rules for one app or website say, leaving out lockdown, your daily total, and overrides. */
    fun own(env: Env, state: State, pkg: String, at: Long, newOpen: Boolean): Verdict {
        val r = state.rules.effective(pkg)
        if (r.group == Group.Banned) return Verdict.Block(BlockReason.Banned)
        if (r.group != Group.Controlled) return Verdict.Allow
        val day = Time.day(at, env.zone)
        if (r.allowedTimes.isNotEmpty() && r.allowedTimes.none { Time.minuteOfDay(at, env.zone) in it }) {
            return Verdict.Block(BlockReason.OutsideAllowedTimes)
        }
        if (newOpen && r.maxOpensPerDay != null && Usage.poolOpens(state, day, pkg) >= r.maxOpensPerDay) {
            return Verdict.Block(BlockReason.OpensUsedUp)
        }
        if (newOpen && r.overrideEveryOpen) return Verdict.Block(BlockReason.NeedsOverride)
        if (isUsedUp(Limits.appMin(state, day, pkg)) { Usage.poolMs(state, day, pkg) }) {
            return Verdict.Block(if (state.rules.pool(pkg).size > 1) BlockReason.GroupLimit else BlockReason.AppLimit)
        }
        val wait = r.breatherSec?.takeIf { newOpen && it > 0 }
        return if (wait != null) Verdict.Breather(wait) else Verdict.Allow
    }

    private inline fun isUsedUp(limitMin: Int?, usedMs: () -> Long) = limitMin != null && usedMs() >= limitMin * Time.MINUTE

    /** When the block lifts by itself, if it does. */
    fun opensAgainAt(env: Env, state: State, pkg: String, reason: BlockReason, at: Long): Long? {
        val zone = env.zone
        val today = Time.day(at, zone)
        return when (reason) {
            BlockReason.Banned, BlockReason.NeedsOverride -> null
            BlockReason.Lockdown -> Lockdowns.current(state.rules.lockdown, at, zone)?.endsAt
            BlockReason.OutsideAllowedTimes -> {
                val windows = state.rules.effective(pkg).allowedTimes
                (today..today + 1).flatMap { d -> windows.map { Time.at(d, it.start, zone) } }.filter { it > at }.minOrNull()
            }
            BlockReason.OpensUsedUp, BlockReason.AppLimit, BlockReason.DailyTotal, BlockReason.GroupLimit -> Time.startOfDay(today + 1, zone)
        }
    }
}
