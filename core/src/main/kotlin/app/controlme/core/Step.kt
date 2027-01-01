package app.controlme.core

import kotlinx.serialization.Serializable

/** Something that happened. The shell sends these in; [at] is the time it happened. */
sealed interface Event {
    val at: Long

    /** An app came to the front. */
    data class Foreground(val pkg: String, override val at: Long) : Event

    /**
     * Sent about every 30 seconds while the screen is on, and more often while a block is up.
     * [front] is the app that's really on screen, if the shell could tell. If ControlMe lost track of the app,
     * for example because you swiped a block away, this puts it right.
     */
    data class Tick(override val at: Long, val front: String? = null) : Event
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

    /**
     * [browser] shows a website, or [host] is null because it shows something else, like a new tab.
     * [categories] are the lists the site is on. Sent again now and then while it stays.
     */
    data class SiteSeen(val browser: String, val host: String?, val categories: Set<SiteCategory>, override val at: Long) : Event
    /** ControlMe looked for [browser]'s address bar for a while and didn't find it. */
    data class BrowserUnreadable(val browser: String, override val at: Long) : Event

    /** You started an emergency. [open] is the blocked app to go back to, if you started it from a block. */
    data class EmergencyStarted(override val at: Long, val open: String? = null) : Event
    data class EmergencyEnded(override val at: Long) : Event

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
        is App, Lockdown, is FeedPart, EmergencyRefill -> Bank.Apps
        Settings, is Pending -> Bank.Rules
    }

    /** False if it's done once and for all, so there's no time to choose. */
    val timed: Boolean get() = this !is Pending && this != EmergencyRefill

    @Serializable data class App(val pkg: String) : OverrideTarget
    @Serializable data object Lockdown : OverrideTarget
    @Serializable data object Settings : OverrideTarget
    @Serializable data class FeedPart(val feed: Feed) : OverrideTarget
    @Serializable data class Pending(val id: Long) : OverrideTarget
    /** Gets your emergency back after you've used it. */
    @Serializable data object EmergencyRefill : OverrideTarget
}

/** What the cover screen can show. */
@Serializable
sealed interface Cover {
    /** Start a challenge straight away, for example to end lockdown early or start a waiting change now. */
    @Serializable data class Earn(val target: OverrideTarget, val what: String) : Cover
    /** Ask if you're sure about starting an emergency. [open] is the blocked app to go back to. */
    @Serializable data class Emergency(val open: String? = null) : Cover
}

/** Something the shell must do. */
sealed interface Effect {
    @Serializable data class Breather(val pkg: String, val seconds: Int, val opensToday: Int) : Effect, Cover
    @Serializable data class Block(
        val pkg: String,
        val reason: BlockReason,
        val opensAgainAt: Long?,
        val overridesLeft: Int?,
        val canOverride: Boolean,
        /** Whose rule blocks it. For a website, it can be a category's rule. */
        val rule: String = pkg,
    ) : Effect, Cover
    @Serializable data class Guard(val overridesLeft: Int?, val canOverride: Boolean) : Effect, Cover
    /** Close the feed, but leave the rest of the app open. */
    data class BlockFeed(val feed: Feed, val story: Boolean, val message: Boolean, val block: FeedBlock) : Effect
    /** Let the feed play, and ask again within [checkInMs]. */
    data class AllowFeed(val feed: Feed, val story: Boolean, val message: Boolean, val checkInMs: Long, val timer: FeedTimer?) : Effect
    /** Nothing blocks what the browser shows, so take any website cover down. */
    data object AllowSite : Effect
    data class CantReadBrowser(val browser: String) : Effect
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
    /**
     * Going back to the app or website you were just in isn't a new open for this long after you leave.
     * It doesn't wait, and it doesn't use up an open. Leaving during a wait doesn't count as being in the app.
     */
    const val GRACE_MS = Time.MINUTE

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
    fun changesStartNow(state: State, at: Long): Boolean = state.setupDoneAt == null || graceEndsAt(state, at) != null

    /** When the grace period ends, if it's running now. */
    fun graceEndsAt(state: State, at: Long): Long? =
        state.setupDoneAt?.let { it + SETUP_GRACE_MS }?.takeIf { state.rules.grace && at < it }

    /** When the grace period for new app [pkg] ends, if it's running now. */
    fun newAppGraceEndsAt(state: State, pkg: String, at: Long): Long? =
        state.installs[pkg]?.let { it + NEW_APP_GRACE_MS }?.takeIf { at < it }

    /** Apps in their new app grace period. */
    fun appsInGrace(state: State, at: Long): Set<String> =
        state.installs.keys.filterTo(mutableSetOf()) { newAppGraceEndsAt(state, it, at) != null }

    /** Whether ControlMe has seen [pkg] before: it was installed or used, or you set rules for it. */
    private fun known(s: State, pkg: String): Boolean =
        pkg in s.installs || pkg in s.rules.apps || pkg in s.rules.appPlans || s.rules.groupOf(pkg) != null ||
            s.usage.values.any { pkg in it } || s.emergencyUsage.values.any { pkg in it } || s.opens.values.any { pkg in it }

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
        var d = handle(env, s, event).let { it.copy(state = Sites.settle(it.state, at)) }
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
        val last = s.lastSeen ?: return s.copy(session = null, site = null)
        val gaps = if (at - last > GAP_REPORT_MS) (s.gaps + Gap(last, at)).takeLast(20) else s.gaps
        return Sites.settle(s.copy(session = null, lastApp = LastApp(cur.pkg, last, cur.helper), gaps = gaps), last)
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
        val (due, waiting) = s.pending.partition { it.effectiveAt <= at }
        s = due.sortedBy { it.effectiveAt }.fold(s) { acc, p -> applyNow(acc, p.edit) }.copy(pending = waiting)
        // Once, after an update: everyone gets their emergency back.
        if (!s.hadEmergencyReset) s = s.copy(hadEmergencyReset = true, emergencyReady = true)
        s = Emergency.expire(Feeds.count(env, Usage.countSession(Sites.count(s, at, env), at, env.zone), at), at)
        s = Limits.settlePlans(dropOld(s, today, at), env, today)
        // Remember today's limit, so trends can show what it was.
        val limit = Limits.totalMin(s, today)
        return s.copy(totalLimits = if (limit == null) s.totalLimits - today else s.totalLimits + (today to limit))
    }

    private fun dropOld(s: State, today: Int, at: Long): State {
        fun <V> Map<Int, V>.recent() = filterKeys { it >= today - KEEP_DAYS }
        return s.copy(
            usage = s.usage.recent(),
            opens = s.opens.recent(),
            emergencyUsage = s.emergencyUsage.recent(),
            feedUse = s.feedUse.recent(),
            siteUse = s.siteUse.recent(),
            totalLimits = s.totalLimits.recent(),
            grants = s.grants.filter { it.until > at },
            breatherPass = s.breatherPass.filterValues { it >= at },
        )
    }

    private fun applyNow(s: State, edit: Edit): State {
        // A reset keeps what you've used, so it can't hand you fresh time, overrides, or a new emergency.
        if (edit is Edit.ResetAll) return State(
            usage = s.usage, opens = s.opens, totalLimits = s.totalLimits, session = s.session,
            overrideWeek = s.overrideWeek, overridesUsed = s.overridesUsed, nextId = s.nextId,
            ruleOverridesUsed = s.ruleOverridesUsed, hadBankReset = s.hadBankReset, hadEmergencyReset = s.hadEmergencyReset, installs = s.installs,
            lastApp = s.lastApp, lastSeen = s.lastSeen, gaps = s.gaps,
            feedUse = s.feedUse, feedIntervals = s.feedIntervals, feedSession = s.feedSession,
            siteUse = s.siteUse, site = s.site, lastSite = s.lastSite, browsers = s.browsers,
            emergencyUntil = s.emergencyUntil, emergencyReady = s.emergencyReady, emergencyUsage = s.emergencyUsage,
            clock = s.clock, clockAhead = s.clockAhead, zone = s.zone, newZoneAt = s.newZoneAt,
        )
        val rules = Strictness.apply(s.rules, edit)
        val plans = when (edit) {
            is Edit.SetTotalPlan -> if (edit.plan == s.rules.totalPlan) s.plans else s.plans - Limits.TOTAL_KEY
            is Edit.SetAppPlan -> if (edit.plan == s.rules.appPlans[edit.pkg]) s.plans else s.plans - Limits.appKey(edit.pkg)
            else -> s.plans
        }
        return s.copy(rules = rules, plans = plans, newApps = s.newApps.filter { rules.groupOf(it) == null })
    }

    internal fun blockEffect(env: Env, s: State, pkg: String, reason: BlockReason, at: Long) = Effect.Block(
        pkg = pkg,
        reason = reason,
        opensAgainAt = Gate.opensAgainAt(env, s, pkg, reason, at),
        overridesLeft = overridesLeft(s, env, at, Bank.Apps),
        canOverride = reason != BlockReason.Banned && canOverride(s, env, at, Bank.Apps),
    )

    private fun handle(env: Env, s: State, e: Event): Decision = when (e) {
        is Event.Foreground -> foreground(env, s, e.pkg, e.at)
        is Event.Tick -> if (e.front == null || e.front == s.session?.onScreen) tick(env, s, e.at) else {
            // ControlMe lost track of the app in front. Catch up first, so a blocked app is blocked again.
            val caughtUp = foreground(env, s, e.front, e.at)
            val rest = tick(env, caughtUp.state, e.at)
            Decision(rest.state, (caughtUp.effects + rest.effects).distinct())
        }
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
                banned -> Decision(s, if (Emergency.isOn(s, e.at)) emptyList() else listOf(Effect.AskUninstall(e.pkg)))
                toSort -> Decision(seen.copy(newApps = s.newApps + e.pkg), listOf(Effect.NewApp(e.pkg, s.newApps.size + 1)))
                else -> Decision(seen)
            }
        }
        is Event.PackageRemoved -> Decision(
            s.copy(newApps = s.newApps - e.pkg, installs = if (e.pkg in s.installs) s.installs else s.installs + (e.pkg to 0L)),
        )
        is Event.NewAppsSorted -> Decision(s.copy(newApps = s.newApps.filterNot { it in e.pkgs }))
        is Event.GuardedPage -> Decision(s, listOfNotNull(guard(env, s, e.page, e.at)))
        is Event.BreatherDone -> Decision(
            s.copy(breatherPass = s.breatherPass + (e.pkg to e.at + PASS_MS)),
            listOf(Effect.Launch(e.pkg)),
        )
        is Event.OverrideEarned -> override(env, s, e)
        is Event.EditRules -> edit(env, s, e)
        is Event.CancelPending -> Decision(s.copy(pending = s.pending.filterNot { it.id == e.id }), listOf(Effect.RefreshWidget))
        is Event.ServiceStarted -> Decision(s)
        is Event.FeedSeen -> feedSeen(env, s, e)
        is Event.SiteSeen -> Sites.seen(env, s, e)
        is Event.BrowserUnreadable -> Sites.unreadable(env, s, e.browser, e.at)
        is Event.EmergencyStarted -> if (!Emergency.canStart(s, e.at)) Decision(s) else {
            Decision(Emergency.start(s, e.at), listOfNotNull(Effect.ClearLockdownNotice, e.open?.let(Effect::Launch), Effect.RefreshWidget))
        }
        is Event.EmergencyEnded -> Decision(Emergency.end(s, e.at), listOf(Effect.RefreshWidget))
        is Event.SetupFinished -> Decision(if (s.setupDoneAt == null) s.copy(setupDoneAt = e.at) else s, listOf(Effect.RefreshWidget))
    }

    private fun guard(env: Env, s: State, page: Page, at: Long): Effect? = when (page) {
        Page.ControlMeSettings -> Effect.Guard(overridesLeft(s, env, at, Bank.Rules), canOverride(s, env, at, Bank.Rules))
            .takeIf { s.rules.guardSettings && !Gate.hasGrant(s, GrantTarget.Settings, at) }
        is Page.StoreListing -> blockEffect(env, s, page.pkg, BlockReason.Banned, at)
            .takeIf { s.rules.effective(page.pkg).group == Group.Banned && !Emergency.isOn(s, at) }
    }

    private fun feedSeen(env: Env, s: State, e: Event.FeedSeen): Decision {
        val feed = e.feed ?: return Decision(s.copy(feedSession = null))
        val block = Feeds.check(env, s, feed, e.story, e.message, e.at)
        if (block != null) return Decision(s.copy(feedSession = null), listOf(Effect.BlockFeed(feed, e.story, e.message, block)))
        val checkIn = minOf(Feeds.leftMs(env, s, feed, e.story, e.message, e.at) ?: FEED_CHECK_MS, FEED_CHECK_MS)
        val timer = Feeds.timer(env, s, feed, e.story, e.message, e.at)
        return Decision(
            s.copy(feedSession = FeedSession(feed, e.story, e.message, e.at)),
            listOf(Effect.AllowFeed(feed, e.story, e.message, checkIn, timer)),
        )
    }

    private fun foreground(env: Env, s0: State, pkg: String, at: Long): Decision {
        // Opening another app ends the feed, even if the notice that it's gone hasn't come yet.
        val s = if (s0.feedSession != null && pkg !in s0.feedSession.feed.packages) s0.copy(feedSession = null) else s0
        val cur = s.session
        if (cur != null && pkg == cur.onScreen) return tick(env, s, at)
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
        val newOpen = s.lastApp?.let { it.pkg == pkg && at - it.leftAt <= GRACE_MS } != true
        val day = Time.day(at, env.zone)
        val left = s.copy(session = null, lastApp = lastApp)
        return when (val v = Gate.check(env, s, pkg, at, newOpen)) {
            Verdict.Allow -> {
                val tracked = pkg != env.self && pkg !in env.alwaysAllowed
                Decision(
                    left.copy(
                        session = if (tracked) Session(pkg, at, at) else null,
                        opens = if (newOpen && tracked && !Emergency.isOn(s, at)) Usage.addOpen(s, day, pkg) else s.opens,
                        breatherPass = if (newOpen) s.breatherPass - pkg else s.breatherPass,
                    ),
                    listOf(Effect.RefreshWidget),
                )
            }
            is Verdict.Breather -> Decision(left, listOf(Effect.Breather(pkg, v.seconds, Usage.opens(s, day, pkg))))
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
        return (Gate.check(env, s, cur.pkg, at, newOpen = false) as? Verdict.Block)?.let { blockEffect(env, s, cur.pkg, it.reason, at) }
    }

    private fun tick(env: Env, s0: State, at: Long): Decision {
        // Nothing blocks or reminds you in an emergency.
        if (Emergency.isOn(s0, at)) return Decision(s0, listOf(Effect.RefreshWidget))
        var s = s0
        val fx = mutableListOf<Effect>()
        val lock = s.rules.lockdown
        Lockdowns.current(lock, at, env.zone)?.let { w ->
            if (s.announcedLockdownFor != w.startsAt) {
                fx += Effect.LockdownStarted(w.endsAt)
                s = s.copy(announcedLockdownFor = w.startsAt)
            }
        }
        Lockdowns.next(lock, at, env.zone)?.let { w ->
            val remind = lock.remindBeforeMin
            if (remind != null && w.startsAt - at <= remind * Time.MINUTE && s.remindedLockdownFor != w.startsAt) {
                fx += Effect.LockdownSoon(w.startsAt)
                s = s.copy(remindedLockdownFor = w.startsAt)
            }
        }
        s.session?.let { cur ->
            val block = blockNow(env, s, cur, at)
            val every = breakEvery(env, s.rules, cur.pkg)
            if (block != null) {
                fx += block
                s = s.copy(session = null, lastApp = null)
            } else if (every != null && at - (cur.lastReminderAt ?: cur.startedAt) >= every * Time.MINUTE) {
                fx += Effect.BreakReminder(cur.pkg, ((at - cur.startedAt) / Time.MINUTE).toInt())
                s = s.copy(session = cur.copy(lastReminderAt = at))
            }
        }
        if (s.session != null) Sites.tick(env, s, at).let { s = it.state; fx += it.effects }
        fx += Effect.RefreshWidget
        return Decision(s, fx)
    }

    /** Minutes between break reminders for [pkg]: its own rule, or else the one for every app that counts. Essential apps get none. */
    private fun breakEvery(env: Env, rules: Rules, pkg: String): Int? {
        val r = rules.effective(pkg)
        val own = r.takeIf { it.group == Group.Controlled }?.breakReminderMin
        val remind = r.group != Group.Essential && Usage.counts(rules, env, pkg)
        return (own ?: rules.breakReminderMin.takeIf { remind })?.takeIf { it > 0 }
    }

    private fun override(env: Env, s0: State, e: Event.OverrideEarned): Decision {
        val bank = e.target.bank
        // You already have your emergency, so don't use up an override.
        if (e.target == OverrideTarget.EmergencyRefill && s0.emergencyReady) return Decision(s0)
        if (overridesLeft(s0, env, e.at, bank) == 0) return Decision(s0, listOf(Effect.NoOverridesLeft(bank)))
        val s = when (bank) {
            Bank.Apps -> s0.copy(overridesUsed = s0.overridesUsed + 1)
            Bank.Rules -> s0.copy(ruleOverridesUsed = s0.ruleOverridesUsed + 1)
        }
        val until = e.at + e.minutes.coerceIn(1, 24 * 60) * Time.MINUTE
        fun grant(target: GrantTarget, vararg effects: Effect, end: Long = until) =
            Decision(s.copy(grants = s.grants + Grant(target, end)), effects.toList())
        return when (val t = e.target) {
            is OverrideTarget.App -> grant(GrantTarget.App(t.pkg), Effect.Launch(t.pkg), Effect.RefreshWidget)
            OverrideTarget.Lockdown -> {
                val lockdownEnd = Lockdowns.current(s.rules.lockdown, e.at, env.zone)?.endsAt ?: e.at
                grant(GrantTarget.Lockdown, Effect.RefreshWidget, end = minOf(until, lockdownEnd))
            }
            OverrideTarget.Settings -> grant(GrantTarget.Settings)
            OverrideTarget.EmergencyRefill -> Decision(s.copy(emergencyReady = true), listOf(Effect.RefreshWidget))
            is OverrideTarget.FeedPart -> grant(GrantTarget.FeedPart(t.feed))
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
