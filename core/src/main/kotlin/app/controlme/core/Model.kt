package app.controlme.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.ZoneId

/** How ControlMe treats an app. Apps you haven't set up are [Normal]: they count toward your total and have no rules. */
@Serializable
enum class Group {
    Normal, Controlled, Banned, NotCounted, Essential;

    /** False if you told ControlMe to leave these apps' time out of your daily total. */
    val tracked: Boolean get() = this != NotCounted

    /** False for apps that never use up a group's shared limit. Essential apps count toward your daily total only. */
    val sharesLimits: Boolean get() = this != NotCounted && this != Essential
}

/** A daily time window in minutes of the day. If [end] <= [start], the window crosses midnight. */
@Serializable
data class TimeWindow(val start: Int, val end: Int) {
    init {
        require(start in 0 until Time.DAY_MINUTES && end in 0 until Time.DAY_MINUTES) { "minutes out of range" }
    }

    val crossesMidnight: Boolean get() = end <= start
    val lengthMinutes: Int get() = if (end > start) end - start else Time.DAY_MINUTES - start + end

    operator fun contains(minute: Int): Boolean =
        if (end > start) minute in start until end else minute >= start || minute < end
}

/** Rules for one app. The optional rules only apply when [group] is [Group.Controlled]. */
@Serializable
data class AppRules(
    val group: Group = Group.Normal,
    val dailyLimitMin: Int? = null,
    val breatherSec: Int? = null,
    val allowedTimes: List<TimeWindow> = emptyList(),
    val maxOpensPerDay: Int? = null,
    val overrideEveryOpen: Boolean = false,
    val breakReminderMin: Int? = null,
    val countsTowardTotal: Boolean = true,
)

/** How a group's daily limit and opens per day work. */
@Serializable
enum class GroupMode {
    /** All the group's apps share one limit. */
    Shared,
    /** Each app in the group gets the full limit. */
    EachApp,
}

/**
 * A set of apps that follow the same rules, like "Social" or "Games". An app is in at most one group.
 * An app with rules of its own (any group but [Group.Normal]) ignores its group's rules. In a shared
 * group, its time still counts toward the shared limit unless it is Essential or Not counted.
 */
@Serializable
data class AppGroup(
    val name: String,
    val apps: Set<String> = emptySet(),
    /** Same fields as an app's own rules. [AppRules.group] says how the group's apps are treated. */
    val rules: AppRules = AppRules(),
    val mode: GroupMode = GroupMode.Shared,
)

@Serializable
data class Lockdown(
    val enabled: Boolean = false,
    /** ISO days of week (1 = Monday) on which the window starts. */
    val days: Set<Int> = (1..7).toSet(),
    val window: TimeWindow = TimeWindow(22 * 60, 6 * 60),
    val remindBeforeMin: Int? = 30,
)

@Serializable
sealed interface StepAmount {
    @Serializable @SerialName("percent")
    data class Percent(val pct: Int) : StepAmount

    @Serializable @SerialName("minutes")
    data class Minutes(val min: Int) : StepAmount

    /** Follows your use: the next limit is the time you stayed within on most days last week. See [StepDown.pace]. */
    @Serializable @SerialName("pace")
    data object Pace : StepAmount
}

/** Lowers a limit a little each week until it reaches [floorMin]. */
@Serializable
data class StepDownPlan(
    val startMin: Int,
    /** Epoch day the plan starts. */
    val startDay: Int,
    val amount: StepAmount,
    val floorMin: Int,
    /** ISO day of week the step happens. */
    val stepDow: Int = 1,
    /** Skip a step if you went over on at least this many days in the week before it. Null means never skip. */
    val pauseIfOverDays: Int? = null,
)

@Serializable
enum class ChallengeKind { Reason, Slider, TapOrder }

@Serializable
data class OverrideSettings(
    /** Overrides you get each week to open apps. Null means no limit. */
    val weeklyBudget: Int? = 3,
    val kinds: Set<ChallengeKind> = ChallengeKind.entries.toSet(),
    val sliderRounds: Int = 5,
    val tapRounds: Int = 3,
    val reasonWords: Int = 150,
    /** Overrides you get each week to change rules. Null means no limit. Starts out the same as [weeklyBudget]. */
    val ruleBudget: Int? = weeklyBudget,
) {
    fun budget(bank: Bank): Int? = when (bank) {
        Bank.Apps -> weeklyBudget
        Bank.Rules -> ruleBudget
    }

    fun withBudget(bank: Bank, budget: Int?) = when (bank) {
        Bank.Apps -> copy(weeklyBudget = budget)
        Bank.Rules -> copy(ruleBudget = budget)
    }
}

/** Overrides come from 2 separate banks, each with its own weekly number. */
enum class Bank {
    /** Opens apps and parts of apps, and ends lockdown early. */
    Apps,
    /** Starts a waiting rule change now, and opens ControlMe's guarded settings. */
    Rules,
}

/** Everything you can set. Loosening any of it waits [loosenDelayMin], except right after setup. */
@Serializable
data class Rules(
    val apps: Map<String, AppRules> = emptyMap(),
    /** Group id -> group. */
    val groups: Map<String, AppGroup> = emptyMap(),
    val dailyTotalMin: Int? = null,
    val totalPlan: StepDownPlan? = null,
    val appPlans: Map<String, StepDownPlan> = emptyMap(),
    val lockdown: Lockdown = Lockdown(),
    val overrides: OverrideSettings = OverrideSettings(),
    /** Break reminder for every app that counts, unless the app sets its own. */
    val breakReminderMin: Int? = null,
    val loosenDelayMin: Int = 24 * 60,
    /** Changes start right away for 24 hours after you finish setup. */
    val grace: Boolean = true,
    val guardSettings: Boolean = true,
    /** Rules for parts of apps, like Spotlight in Snapchat. */
    val feeds: Map<Feed, FeedRules> = emptyMap(),
    /** Rules for all those parts together. Their time adds up against one limit. */
    val allFeeds: FeedRules = FeedRules(),
    /** Shows a floating timer while you watch a feed. */
    val feedTimer: Boolean = false,
    /** How long an emergency turns everything off. See [Emergency]. */
    val emergencyHours: Int = 24,
    /** Sites that a category's rules leave alone. Rules for sites and categories are in [apps] and [groups]. See [Sites]. */
    val siteExceptions: Map<SiteCategory, Set<String>> = emptyMap(),
) {
    /** The app's own rules. */
    fun app(pkg: String): AppRules = apps[pkg] ?: AppRules()

    fun groupOf(pkg: String): Pair<String, AppGroup>? = groups.entries.firstOrNull { pkg in it.value.apps }?.toPair()

    /**
     * The apps you can add to group [groupId], from [all]. By default these are apps in no group.
     * With [includeOtherGroups], apps in other groups are listed too. Adding one moves it.
     */
    fun addChoices(all: List<String>, groupId: String, includeOtherGroups: Boolean): List<String> = all.filter { pkg ->
        val now = groupOf(pkg)?.first
        now == null || (includeOtherGroups && now != groupId)
    }

    /**
     * Your groups for lists: under each kind of rule (Controlled, Banned, Not counted, Essential, No rules),
     * in A to Z order. Kinds with no groups are left out.
     */
    fun groupsByRule(): List<Pair<Group, List<Pair<String, AppGroup>>>> =
        groups.toList().sortedWith(compareBy({ (_, g) -> g.name.lowercase() }, { (id, _) -> id }))
            .groupBy { (_, g) -> g.rules.group }.toList().sortedBy { (kind, _) -> GROUP_ORDER.indexOf(kind) }

    /** Every app treated as [kind], on its own or through its group. */
    fun appsTreatedAs(kind: Group): Set<String> =
        (apps.keys + groups.values.flatMap { it.apps }).filterTo(mutableSetOf()) { effective(it).group == kind }

    /** The change that puts [pkg] in group [groupId], or takes it out of its group if that's null. Null if there's nothing to change. */
    fun moveApp(pkg: String, groupId: String?): Edit? {
        val (id, group) = (if (groupId == null) groupOf(pkg) else groups[groupId]?.let { groupId to it }) ?: return null
        return Edit.SetGroup(id, group.copy(apps = if (groupId == null) group.apps - pkg else group.apps + pkg))
    }

    /** True when the app has no rules of its own and is in a group, so the group's rules apply. */
    fun followsGroup(pkg: String): Boolean = app(pkg).group == Group.Normal && groupOf(pkg) != null

    /** The rules that apply to the app: its own, or else its group's. */
    fun effective(pkg: String): AppRules {
        val own = app(pkg)
        if (own.group != Group.Normal) return own
        return groupOf(pkg)?.second?.rules ?: own
    }

    /**
     * Apps whose time and opens count against the same limit as [pkg].
     * In a shared group, every app's time counts, even an app with its own rules, unless you made it Essential or Not counted.
     */
    fun pool(pkg: String): Set<String> {
        val (_, g) = groupOf(pkg) ?: return setOf(pkg)
        if (!followsGroup(pkg) || g.mode != GroupMode.Shared || g.rules.group != Group.Controlled) return setOf(pkg)
        return sharing(g)
    }

    /** The members of [g] whose time counts against a limit it shares. */
    fun sharing(g: AppGroup): Set<String> = g.apps.filterTo(mutableSetOf()) { app(it).group.sharesLimits }
}

/** One change to [Rules]. Each edit has a [key]; a new edit replaces a waiting edit with the same key. */
@Serializable
sealed interface Edit {
    val key: String

    /** Clears every rule and starts setup again. Today's use and the overrides you've used this week stay. */
    @Serializable @SerialName("reset")
    data object ResetAll : Edit { override val key get() = "reset" }

    @Serializable @SerialName("app")
    data class SetApp(val pkg: String, val rules: AppRules) : Edit { override val key get() = "app:$pkg" }

    @Serializable @SerialName("total")
    data class SetDailyTotal(val minutes: Int?) : Edit { override val key get() = "total" }

    @Serializable @SerialName("totalPlan")
    data class SetTotalPlan(val plan: StepDownPlan?) : Edit { override val key get() = "totalPlan" }

    @Serializable @SerialName("appPlan")
    data class SetAppPlan(val pkg: String, val plan: StepDownPlan?) : Edit { override val key get() = "appPlan:$pkg" }

    @Serializable @SerialName("lockdown")
    data class SetLockdown(val lockdown: Lockdown) : Edit { override val key get() = "lockdown" }

    @Serializable @SerialName("overrides")
    data class SetOverrides(val settings: OverrideSettings) : Edit { override val key get() = "overrides" }

    @Serializable @SerialName("breakReminder")
    data class SetBreakReminder(val minutes: Int?) : Edit { override val key get() = "breakReminder" }

    /** Adds or changes a group, or removes it when [group] is null. Apps in [group] leave any other group. */
    @Serializable @SerialName("group")
    data class SetGroup(val id: String, val group: AppGroup?) : Edit { override val key get() = "group:$id" }

    @Serializable @SerialName("delay")
    data class SetLoosenDelay(val minutes: Int = 24 * 60) : Edit { override val key get() = "delay" }

    @Serializable @SerialName("grace")
    data class SetGrace(val on: Boolean) : Edit { override val key get() = "grace" }

    @Serializable @SerialName("guard")
    data class SetGuard(val on: Boolean) : Edit { override val key get() = "guard" }

    /** Changes the rules for one feed, or for all feeds together when [feed] is null. */
    @Serializable @SerialName("feed")
    data class SetFeed(val feed: Feed?, val rules: FeedRules) : Edit { override val key get() = "feed:${Feeds.key(feed)}" }

    @Serializable @SerialName("feedTimer")
    data class SetFeedTimer(val on: Boolean) : Edit { override val key get() = "feedTimer" }

    /** Sites that [category]'s rules leave alone. */
    @Serializable @SerialName("siteExceptions")
    data class SetSiteExceptions(val category: SiteCategory, val sites: Set<String>) : Edit { override val key get() = "siteExceptions:${category.name}" }

    @Serializable @SerialName("emergencyHours")
    data class SetEmergencyHours(val hours: Int) : Edit { override val key get() = "emergencyHours" }
}

@Serializable
data class PendingChange(val id: Long, val edit: Edit, val effectiveAt: Long)

@Serializable
sealed interface GrantTarget {
    @Serializable @SerialName("app")
    data class App(val pkg: String) : GrantTarget

    @Serializable @SerialName("lockdown")
    data object Lockdown : GrantTarget

    @Serializable @SerialName("settings")
    data object Settings : GrantTarget

    @Serializable @SerialName("feed")
    data class FeedPart(val feed: Feed) : GrantTarget
}

@Serializable
data class Grant(val target: GrantTarget, val until: Long)

/** The app on screen right now. Usage is counted up to [countedUntil]. */
@Serializable
data class Session(
    val pkg: String,
    val startedAt: Long,
    val countedUntil: Long,
    val lastReminderAt: Long? = null,
    /** The app on screen, if [pkg] opened it to finish a job, like a file picker. Its time counts on [pkg]. */
    val helper: String? = null,
) {
    /** The app you see: the helper, if one is open. */
    val onScreen: String get() = helper ?: pkg
}

@Serializable
data class LastApp(
    val pkg: String,
    val leftAt: Long,
    /** Set if the screen turned off while [pkg] had this helper open, so ControlMe can pick up where you left off. */
    val helper: String? = null,
)

/** A time when ControlMe wasn't running while the phone was in use. */
@Serializable
data class Gap(val from: Long, val to: Long)

/** What happened on a plan's step days so far. Kept per step-down plan key ("total" or "app:<pkg>"). */
@Serializable
data class PlanRecord(
    val decidedThrough: Int,
    val skipped: Set<Int> = emptySet(),
    /** Step day -> the limit set that day. Only [StepAmount.Pace] plans use it. */
    val paced: Map<Int, Int> = emptyMap(),
)

@Serializable
data class State(
    val rules: Rules = Rules(),
    val pending: List<PendingChange> = emptyList(),
    val nextId: Long = 1,
    /** epoch day -> package -> milliseconds used. */
    val usage: Map<Int, Map<String, Long>> = emptyMap(),
    /** epoch day -> package -> times opened. */
    val opens: Map<Int, Map<String, Int>> = emptyMap(),
    val session: Session? = null,
    val lastApp: LastApp? = null,
    val grants: List<Grant> = emptyList(),
    val overrideWeek: Int = 0,
    /** App overrides used this week. */
    val overridesUsed: Int = 0,
    /** Rule overrides used this week. */
    val ruleOverridesUsed: Int = 0,
    /** True once you've had the one-time reset that came with separate override banks. */
    val hadBankReset: Boolean = false,
    /** True once you've had the one-time update that gives everyone their emergency back. */
    val hadEmergencyReset: Boolean = false,
    /** package -> time until which the app may open without a breather. */
    val breatherPass: Map<String, Long> = emptyMap(),
    val remindedLockdownFor: Long? = null,
    val announcedLockdownFor: Long? = null,
    val lastSeen: Long? = null,
    val gaps: List<Gap> = emptyList(),
    val plans: Map<String, PlanRecord> = emptyMap(),
    /** epoch day -> your daily total limit that day, in minutes. Trends show it, because limits change. */
    val totalLimits: Map<Int, Int> = emptyMap(),
    /** When you finished the setup walkthrough. Until then, every change starts right away. */
    val setupDoneAt: Long? = null,
    /** Apps installed after setup that aren't in a group yet, oldest first. ControlMe offers to sort them. */
    val newApps: List<String> = emptyList(),
    /**
     * package -> when you first installed it. 0 means it was here before ControlMe started keeping track.
     * Entries stay after you uninstall an app, so installing it again doesn't make it new.
     */
    val installs: Map<String, Long> = emptyMap(),
    /** epoch day -> feed -> milliseconds watched. Stories have their own keys. */
    val feedUse: Map<Int, Map<String, Long>> = emptyMap(),
    /** Feed, or "all" -> the interval running now. */
    val feedIntervals: Map<String, IntervalUse> = emptyMap(),
    val feedSession: FeedSession? = null,
    /** When the emergency running now ends. */
    val emergencyUntil: Long? = null,
    /** False once you've used your emergency, until you spend an override to get it back. */
    val emergencyReady: Boolean = true,
    /** epoch day -> package -> milliseconds used during an emergency. This time isn't in [usage]. */
    val emergencyUsage: Map<Int, Map<String, Long>> = emptyMap(),
    /** epoch day -> app and site keys -> milliseconds. See [Sites.together]. This time is in [usage] too, on the app. */
    val siteUse: Map<Int, Map<String, Long>> = emptyMap(),
    val site: SiteSession? = null,
    val lastSite: LastSite? = null,
    val browsers: Map<String, BrowserCheck> = emptyMap(),
    /** The last reading of the phone's clock. See [PhoneClock]. */
    val clock: ClockReading? = null,
    /** How far the phone's clock is ahead of ControlMe's time. */
    val clockAhead: Long = 0,
    /** The time zone ControlMe uses, and when it switches to the one the phone has now. */
    val zone: String? = null,
    val newZoneAt: Long? = null,
)

/** Facts about the phone that the shell supplies. Not saved. */
data class Env(
    val zone: ZoneId,
    /** ControlMe's own package. */
    val self: String,
    /** Apps that are never blocked or counted: the launcher, system UI, the dialer. See [SystemApps]. */
    val alwaysAllowed: Set<String> = emptySet(),
    /** Apps whose time counts on the app that opened them: browsers, Android Settings, and file pickers. See [Helpers]. */
    val helpers: Set<String> = emptySet(),
)

/** The order kinds of rules appear in lists. */
val GROUP_ORDER = listOf(Group.Controlled, Group.Banned, Group.NotCounted, Group.Essential, Group.Normal)
