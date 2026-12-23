package app.controlme.core

import kotlinx.serialization.Serializable

/** Something that happened. The shell sends these in; [at] is the time it happened. */
sealed interface Event {
    val at: Long

    /** An app came to the front. */
    data class Foreground(val pkg: String, override val at: Long) : Event

    /** Sent about every 30 seconds while the screen is on. */
    data class Tick(override val at: Long) : Event
    data class ScreenOff(override val at: Long) : Event
    /** A new app was installed. [launchable] is true if it has a home screen icon. */
    data class PackageAdded(val pkg: String, override val at: Long, val launchable: Boolean = true) : Event
    data class PackageRemoved(val pkg: String, override val at: Long) : Event
    /** You sorted these new apps, or chose not to. */
    data class NewAppsSorted(val pkgs: Set<String>, override val at: Long) : Event

    /** You opened a page ControlMe guards: its own Android settings, or a store page. */
    data class GuardedPage(val page: Page, override val at: Long) : Event
    data class BreatherDone(val pkg: String, override val at: Long) : Event

    /** You finished a challenge and chose [minutes]. */
    data class OverrideEarned(val target: OverrideTarget, val minutes: Int, override val at: Long) : Event
    data class EditRules(val edit: Edit, override val at: Long) : Event
    data class CancelPending(val id: Long, override val at: Long) : Event

    /** ControlMe's service started, after a restart or a crash. */
    data class ServiceStarted(override val at: Long) : Event

    /** A feed is on screen, or [feed] is null because it's gone. Sent again now and then while it stays. */
    data class FeedSeen(val feed: Feed?, override val at: Long, val story: Boolean = false, val message: Boolean = false) : Event

    /** You finished the setup walkthrough. From now on, looser changes wait (after the grace period). */
    data class SetupFinished(override val at: Long) : Event
}

@Serializable
sealed interface Page {
    @Serializable data object ControlMeSettings : Page
    @Serializable data class StoreListing(val pkg: String) : Page
}

@Serializable
sealed interface OverrideTarget {
    /** Which weekly bank an override for this comes from. */
    val bank: Bank get() = when (this) {
        is App, Lockdown, is FeedPart -> Bank.Apps
        Settings, is Pending -> Bank.Rules
    }

    @Serializable data class App(val pkg: String) : OverrideTarget
    @Serializable data object Lockdown : OverrideTarget
    @Serializable data object Settings : OverrideTarget
    @Serializable data class FeedPart(val feed: Feed) : OverrideTarget
    @Serializable data class Pending(val id: Long) : OverrideTarget
}

/** Something the shell must do. */
sealed interface Effect {
    data class Breather(val pkg: String, val seconds: Int, val opensToday: Int) : Effect
    data class Block(
        val pkg: String,
        val reason: BlockReason,
        val opensAgainAt: Long?,
        val overridesLeft: Int?,
        val canOverride: Boolean,
    ) : Effect
    data class Guard(val overridesLeft: Int?, val canOverride: Boolean) : Effect
    /** Close the feed, but leave the rest of the app open. */
    data class BlockFeed(val feed: Feed, val story: Boolean, val message: Boolean, val block: FeedBlock) : Effect
    /** Let the feed play, and ask again within [checkInMs]. */
    data class AllowFeed(val feed: Feed, val story: Boolean, val message: Boolean, val checkInMs: Long, val timer: FeedTimer?) : Effect
    data class BreakReminder(val pkg: String, val minutes: Int) : Effect
    data class LockdownSoon(val startsAt: Long) : Effect
    data class LockdownStarted(val endsAt: Long) : Effect
    /** Remove any lockdown notice that's showing, because it may name old times. */
    data object ClearLockdownNotice : Effect
    data class AskUninstall(val pkg: String) : Effect
    /** A new app to sort into a group. [waiting] is how many new apps are waiting, this one included. */
    data class NewApp(val pkg: String, val waiting: Int) : Effect
    data class Launch(val pkg: String) : Effect
    data class NoOverridesLeft(val bank: Bank) : Effect
    data object RefreshWidget : Effect
}

data class Decision(val state: State, val effects: List<Effect> = emptyList())

object Core {
    /** Re-entering the same app this soon after leaving isn't a new open. */
    const val GRACE_MS = 15_000L

    /** A breather pass lasts this long after the wait ends. */
    const val PASS_MS = 60_000L

    /** Time between events longer than this isn't counted as use (ControlMe wasn't watching). */
    const val MAX_GAP_MS = 5 * Time.MINUTE

    /** A restart this long after the last event, while an app was open, is reported as a gap. */
    const val GAP_REPORT_MS = 2 * Time.MINUTE

    const val KEEP_DAYS = 60

    /** While a feed plays, ControlMe checks it at least this often. */
    const val FEED_CHECK_MS = 10_000L

    /** After setup, changes start right away for this long, if the grace period is on. */
    const val SETUP_GRACE_MS = 24 * Time.HOUR

    /** After you install an app for the first time, changes to its rules start right away for this long. */
    const val NEW_APP_GRACE_MS = 24 * Time.HOUR

    /** How long looser changes can wait, in minutes. */
    val DELAY_CHOICES = listOf(15, 30, 60, 2 * 60, 4 * 60, 8 * 60, 12 * 60, 24 * 60)

    /** True while every change starts right away: before setup is done, and during the grace period. */
    fun changesStartNow(state: State, at: Long): Boolean {
        val done = state.setupDoneAt ?: return true
        return state.rules.grace && at < done + SETUP_GRACE_MS
    }

    /** When the grace period ends, if it's running now. */
    fun graceEndsAt(state: State, at: Long): Long? {
        val done = state.setupDoneAt ?: return null
        return if (changesStartNow(state, at)) done + SETUP_GRACE_MS else null
    }

    /** When the grace period for new app [pkg] ends, if it's running now. */
    fun newAppGraceEndsAt(state: State, pkg: String, at: Long): Long? =
        state.installs[pkg]?.let { it + NEW_APP_GRACE_MS }?.takeIf { at < it }

    /** Apps in their new app grace period. */
    fun appsInGrace(state: State, at: Long): Set<String> =
        state.installs.keys.filterTo(mutableSetOf()) { newAppGraceEndsAt(state, it, at) != null }

    /** Whether ControlMe has seen [pkg] before: it was installed or used, or you set rules for it. */
    private fun known(s: State, pkg: String): Boolean =
        pkg in s.installs || pkg in s.rules.apps || pkg in s.rules.appPlans || s.rules.groupOf(pkg) != null ||
            s.usage.values.any { pkg in it } || s.opens.values.any { pkg in it }

    /** Overrides left this week in [bank]. Null means there's no limit. */
    fun overridesLeft(state: State, env: Env, at: Long, bank: Bank): Int? {
        val budget = state.rules.overrides.budget(bank) ?: return null
        val used = when {
            state.overrideWeek != Time.weekStart(Time.day(at, env.zone)) -> 0
            bank == Bank.Apps -> state.overridesUsed
            else -> state.ruleOverridesUsed
        }
        return maxOf(0, budget - used)
    }

    fun canOverride(state: State, env: Env, at: Long, bank: Bank): Boolean =
        state.rules.overrides.kinds.isNotEmpty() && overridesLeft(state, env, at, bank) != 0

    /** The one entry point: apply [event] to [state]. */
    fun step(env: Env, state: State, event: Event): Decision {
        val at = event.at
        var s = state
        if (event is Event.ServiceStarted) s = restart(s.copy(feedSession = null), at)
        s = housekeeping(env, s, at)
        var d = handle(env, s, event)
        // When your lockdown times change, or setup ends, an old lockdown notice may be wrong.
        // Clear it, and let ControlMe remind you again for the new times.
        val lockdownChanged = state.rules.lockdown != d.state.rules.lockdown
        val setupEnded = state.setupDoneAt == null && d.state.setupDoneAt != null
        if (lockdownChanged || setupEnded) {
            d = Decision(
                d.state.copy(remindedLockdownFor = null, announcedLockdownFor = null),
                listOf(Effect.ClearLockdownNotice) + d.effects,
            )
        }
        return d.copy(state = d.state.copy(lastSeen = maxOf(at, d.state.lastSeen ?: at)))
    }

    private fun restart(s: State, at: Long): State {
        val cur = s.session ?: return s
        val last = s.lastSeen ?: return s.copy(session = null)
        val gaps = if (at - last > GAP_REPORT_MS) (s.gaps + Gap(last, at)).takeLast(20) else s.gaps
        return s.copy(session = null, lastApp = LastApp(cur.pkg, last, cur.helper), gaps = gaps)
    }

    private fun housekeeping(env: Env, s0: State, at: Long): State {
        var s = s0
        val today = Time.day(at, env.zone)
        // New week: reset overrides used.
        val week = Time.weekStart(today)
        if (s.overrideWeek != week) s = s.copy(overrideWeek = week, overridesUsed = 0, ruleOverridesUsed = 0)
        // Once, after the update that split overrides into 2 banks: start both banks full.
        if (!s.hadBankReset) s = s.copy(hadBankReset = true, overridesUsed = 0, ruleOverridesUsed = 0)
        // Waiting rule changes whose time has come.
        val due = s.pending.filter { it.effectiveAt <= at }.sortedBy { it.effectiveAt }
        if (due.isNotEmpty()) {
            s = due.fold(s) { acc, p -> applyNow(acc, p.edit) }.copy(pending = s.pending - due.toSet())
        }
        // Count time in the current app.
        s.session?.let { cur ->
            if (at > cur.countedUntil) {
                val usage = if (at - cur.countedUntil <= MAX_GAP_MS) Usage.add(s.usage, cur.pkg, cur.countedUntil, at, env.zone) else s.usage
                s = s.copy(usage = usage, session = cur.copy(countedUntil = at))
            }
        }
        s = Feeds.count(env, s, at)
        // Drop old data.
        val oldest = today - KEEP_DAYS
        if (s.usage.keys.any { it < oldest } || s.opens.keys.any { it < oldest }) {
            s = s.copy(usage = s.usage.filterKeys { it >= oldest }, opens = s.opens.filterKeys { it >= oldest })
        }
        if (s.feedUse.keys.any { it < oldest }) s = s.copy(feedUse = s.feedUse.filterKeys { it >= oldest })
        if (s.grants.any { it.until <= at }) s = s.copy(grants = s.grants.filter { it.until > at })
        if (s.breatherPass.values.any { it < at }) s = s.copy(breatherPass = s.breatherPass.filterValues { it >= at })
        s = Limits.settlePlans(s, env, today)
        // Remember today's limit, so trends can show what it was.
        val limit = Limits.totalMin(s, today)
        val limits = (if (limit == null) s.totalLimits - today else s.totalLimits + (today to limit)).filterKeys { it >= oldest }
        return if (limits == s.totalLimits) s else s.copy(totalLimits = limits)
    }

    private fun applyNow(s: State, edit: Edit): State {
        // A reset keeps what you've used, so it can't hand you fresh time or overrides.
        if (edit is Edit.ResetAll) return State(
            usage = s.usage, opens = s.opens, totalLimits = s.totalLimits, session = s.session,
            overrideWeek = s.overrideWeek, overridesUsed = s.overridesUsed, nextId = s.nextId,
            ruleOverridesUsed = s.ruleOverridesUsed, hadBankReset = s.hadBankReset, installs = s.installs,
            lastApp = s.lastApp, lastSeen = s.lastSeen, gaps = s.gaps,
            feedUse = s.feedUse, feedIntervals = s.feedIntervals, feedSession = s.feedSession,
        )
        val rules = Strictness.apply(s.rules, edit)
        val plans = when (edit) {
            is Edit.SetTotalPlan -> if (edit.plan == s.rules.totalPlan) s.plans else s.plans - Limits.TOTAL_KEY
            is Edit.SetAppPlan -> if (edit.plan == s.rules.appPlans[edit.pkg]) s.plans else s.plans - Limits.appKey(edit.pkg)
            else -> s.plans
        }
        return s.copy(rules = rules, plans = plans, newApps = s.newApps.filter { rules.groupOf(it) == null })
    }

    private fun blockEffect(env: Env, s: State, pkg: String, reason: BlockReason, at: Long) = Effect.Block(
        pkg = pkg,
        reason = reason,
        opensAgainAt = Gate.opensAgainAt(env, s, pkg, reason, at),
        overridesLeft = overridesLeft(s, env, at, Bank.Apps),
        canOverride = reason != BlockReason.Banned && canOverride(s, env, at, Bank.Apps),
    )

    private fun handle(env: Env, s: State, e: Event): Decision = when (e) {
        is Event.Foreground -> foreground(env, s, e.pkg, e.at)
        is Event.Tick -> tick(env, s, e.at)
        is Event.ScreenOff -> Decision(
            s.copy(session = null, feedSession = null, lastApp = s.session?.let { LastApp(it.pkg, e.at, it.helper) } ?: s.lastApp),
            listOf(Effect.RefreshWidget),
        )
        is Event.PackageAdded -> {
            val banned = s.rules.effective(e.pkg).group == Group.Banned
            val toSort = e.launchable && s.setupDoneAt != null && s.rules.groupOf(e.pkg) == null &&
                e.pkg != env.self && e.pkg !in env.alwaysAllowed && e.pkg !in s.newApps && !banned
            val seen = if (known(s, e.pkg)) s else s.copy(installs = s.installs + (e.pkg to e.at))
            when {
                banned -> Decision(s, listOf(Effect.AskUninstall(e.pkg)))
                toSort -> Decision(seen.copy(newApps = s.newApps + e.pkg), listOf(Effect.NewApp(e.pkg, s.newApps.size + 1)))
                else -> Decision(seen)
            }
        }
        is Event.PackageRemoved -> Decision(
            s.copy(newApps = s.newApps - e.pkg, installs = if (e.pkg in s.installs) s.installs else s.installs + (e.pkg to 0L)),
        )
        is Event.NewAppsSorted -> Decision(s.copy(newApps = s.newApps.filterNot { it in e.pkgs }))
        is Event.GuardedPage -> when (val p = e.page) {
            Page.ControlMeSettings ->
                if (s.rules.guardSettings && !Gate.hasGrant(s, GrantTarget.Settings, e.at)) {
                    Decision(s, listOf(Effect.Guard(overridesLeft(s, env, e.at, Bank.Rules), canOverride(s, env, e.at, Bank.Rules))))
                } else Decision(s)
            is Page.StoreListing ->
                if (s.rules.effective(p.pkg).group == Group.Banned) Decision(s, listOf(blockEffect(env, s, p.pkg, BlockReason.Banned, e.at)))
                else Decision(s)
        }
        is Event.BreatherDone -> Decision(
            s.copy(breatherPass = s.breatherPass + (e.pkg to e.at + PASS_MS)),
            listOf(Effect.Launch(e.pkg)),
        )
        is Event.OverrideEarned -> override(env, s, e)
        is Event.EditRules -> edit(env, s, e)
        is Event.CancelPending -> Decision(s.copy(pending = s.pending.filterNot { it.id == e.id }), listOf(Effect.RefreshWidget))
        is Event.ServiceStarted -> Decision(s)
        is Event.FeedSeen -> feedSeen(env, s, e)
        is Event.SetupFinished -> Decision(if (s.setupDoneAt == null) s.copy(setupDoneAt = e.at) else s, listOf(Effect.RefreshWidget))
    }

    private fun feedSeen(env: Env, s: State, e: Event.FeedSeen): Decision {
        val feed = e.feed ?: return Decision(s.copy(feedSession = null))
        val block = Feeds.check(env, s, feed, e.story, e.message, e.at)
        if (block != null) return Decision(s.copy(feedSession = null), listOf(Effect.BlockFeed(feed, e.story, e.message, block)))
        val left = Feeds.leftMs(env, s, feed, e.story, e.message, e.at)
        return Decision(
            s.copy(feedSession = FeedSession(feed, e.story, e.message, e.at)),
            listOf(Effect.AllowFeed(feed, e.story, e.message, minOf(left ?: FEED_CHECK_MS, FEED_CHECK_MS), Feeds.timer(env, s, feed, e.story, e.message, e.at))),
        )
    }

    private fun foreground(env: Env, s0: State, pkg: String, at: Long): Decision {
        // Opening another app ends the feed, even if the notice that it's gone hasn't come yet.
        val s = if (s0.feedSession != null && pkg !in s0.feedSession.feed.packages) s0.copy(feedSession = null) else s0
        val cur = s.session
        if (cur != null && pkg == (cur.helper ?: cur.pkg)) return tick(env, s, at)
        // Back from a helper, like a file picker. This isn't a new open.
        if (cur?.pkg == pkg) return tick(env, s.copy(session = cur.copy(helper = null)), at)
        if (Helpers.canHelp(env, s, pkg, at)) {
            // The app in front opened a helper. Going home first ends the session, so then this doesn't apply.
            if (cur != null) return tick(env, s.copy(session = cur.copy(helper = pkg)), at)
            // The screen was off, and the helper is still open.
            s.lastApp?.takeIf { it.helper == pkg }?.let {
                return tick(env, s.copy(session = Session(it.pkg, at, at, helper = pkg)), at)
            }
        }
        val lastApp = cur?.let { LastApp(it.pkg, at) } ?: s.lastApp?.copy(helper = null)
        val returning = s.lastApp?.let { it.pkg == pkg && at - it.leftAt <= GRACE_MS } == true
        val newOpen = !returning
        val left = s.copy(session = null, lastApp = lastApp)
        return when (val v = Gate.check(env, s, pkg, at, newOpen)) {
            Verdict.Allow -> {
                val tracked = pkg != env.self && pkg !in env.alwaysAllowed
                val day = Time.day(at, env.zone)
                val opens = if (newOpen && tracked) {
                    val m = s.opens[day].orEmpty()
                    s.opens + (day to m + (pkg to (m[pkg] ?: 0) + 1))
                } else s.opens
                Decision(
                    left.copy(
                        session = if (tracked) Session(pkg, at, at) else null,
                        opens = opens,
                        breatherPass = if (newOpen) s.breatherPass - pkg else s.breatherPass,
                    ),
                    listOf(Effect.RefreshWidget),
                )
            }
            is Verdict.Breather -> Decision(
                left,
                listOf(Effect.Breather(pkg, v.seconds, Usage.opens(s, Time.day(at, env.zone), pkg))),
            )
            is Verdict.Block -> Decision(left, listOf(blockEffect(env, s, pkg, v.reason, at)))
        }
    }

    /** Whether to close what's on screen now. A helper follows the rules of the app that opened it. */
    private fun blockNow(env: Env, s: State, cur: Session, at: Long): Effect.Block? {
        val helper = cur.helper
        if (helper != null) {
            Helpers.ownBlock(env, s, helper, at)?.let { return blockEffect(env, s, helper, it, at) }
            // Never cover Android's own screens. ControlMe checks again when you go back to the app.
            if (helper in env.alwaysAllowed) return null
        }
        val v = Gate.check(env, s, cur.pkg, at, newOpen = false)
        return if (v is Verdict.Block) blockEffect(env, s, cur.pkg, v.reason, at) else null
    }

    private fun tick(env: Env, s0: State, at: Long): Decision {
        var s = s0
        val fx = mutableListOf<Effect>()
        val lock = s.rules.lockdown
        Lockdowns.current(lock, at, env.zone)?.let { w ->
            if (s.announcedLockdownFor != w.startsAt) {
                fx += Effect.LockdownStarted(w.endsAt)
                s = s.copy(announcedLockdownFor = w.startsAt)
            }
        }
        val remind = lock.remindBeforeMin
        if (remind != null) {
            Lockdowns.next(lock, at, env.zone)?.let { w ->
                if (w.startsAt - at <= remind * Time.MINUTE && s.remindedLockdownFor != w.startsAt) {
                    fx += Effect.LockdownSoon(w.startsAt)
                    s = s.copy(remindedLockdownFor = w.startsAt)
                }
            }
        }
        s.session?.let { cur ->
            when (val block = blockNow(env, s, cur, at)) {
                is Effect.Block -> {
                    fx += block
                    s = s.copy(session = null, lastApp = null)
                }
                null -> {
                    val r = s.rules.effective(cur.pkg)
                    val every = (if (r.group == Group.Controlled) r.breakReminderMin else null)
                        ?: if (Usage.counts(s.rules, env, cur.pkg)) s.rules.breakReminderMin else null
                    if (every != null && every > 0 && at - (cur.lastReminderAt ?: cur.startedAt) >= every * Time.MINUTE) {
                        fx += Effect.BreakReminder(cur.pkg, ((at - cur.startedAt) / Time.MINUTE).toInt())
                        s = s.copy(session = cur.copy(lastReminderAt = at))
                    }
                }
            }
        }
        fx += Effect.RefreshWidget
        return Decision(s, fx)
    }

    private fun override(env: Env, s0: State, e: Event.OverrideEarned): Decision {
        val bank = e.target.bank
        if (overridesLeft(s0, env, e.at, bank) == 0) return Decision(s0, listOf(Effect.NoOverridesLeft(bank)))
        val s = when (bank) {
            Bank.Apps -> s0.copy(overridesUsed = s0.overridesUsed + 1)
            Bank.Rules -> s0.copy(ruleOverridesUsed = s0.ruleOverridesUsed + 1)
        }
        val until = e.at + e.minutes.coerceIn(1, 24 * 60) * Time.MINUTE
        return when (val t = e.target) {
            is OverrideTarget.App -> Decision(
                s.copy(grants = s.grants + Grant(GrantTarget.App(t.pkg), until)),
                listOf(Effect.Launch(t.pkg), Effect.RefreshWidget),
            )
            OverrideTarget.Lockdown -> {
                val end = Lockdowns.current(s.rules.lockdown, e.at, env.zone)?.endsAt ?: e.at
                Decision(s.copy(grants = s.grants + Grant(GrantTarget.Lockdown, minOf(until, end))), listOf(Effect.RefreshWidget))
            }
            OverrideTarget.Settings -> Decision(s.copy(grants = s.grants + Grant(GrantTarget.Settings, until)))
            is OverrideTarget.FeedPart -> Decision(s.copy(grants = s.grants + Grant(GrantTarget.FeedPart(t.feed), until)))
            is OverrideTarget.Pending -> {
                val p = s.pending.firstOrNull { it.id == t.id } ?: return Decision(s0)
                Decision(applyNow(s, p.edit).copy(pending = s.pending - p), listOf(Effect.RefreshWidget))
            }
        }
    }

    private fun edit(env: Env, s: State, e: Event.EditRules): Decision {
        val today = Time.day(e.at, env.zone)
        val next = Strictness.apply(s.rules, e.edit)
        val others = s.pending.filterNot { it.edit.key == e.edit.key }
        // A reset also undoes setup, which turns every change instant, so it always counts as looser.
        val dir = if (e.edit is Edit.ResetAll) Dir.Looser else Strictness.compare(s.rules, next, today, s.plans, ignore = appsInGrace(s, e.at))
        val delay = s.rules.loosenDelayMin * Time.MINUTE
        val out = if (dir != Dir.Looser || delay <= 0 || changesStartNow(s, e.at)) {
            applyNow(s, e.edit).copy(pending = others)
        } else {
            s.copy(pending = others + PendingChange(s.nextId, e.edit, e.at + delay), nextId = s.nextId + 1)
        }
        return Decision(out, listOf(Effect.RefreshWidget))
    }
}
