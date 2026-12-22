package app.controlme.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How ControlMe treats an app. Apps you haven't set up are [Normal]: they count toward your total and have no rules. */
@Serializable
enum class Group { Normal, Controlled, Banned, NotCounted, Essential }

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
    /** Overrides you get each week. Null means no limit. */
    val weeklyBudget: Int? = 3,
    val kinds: Set<ChallengeKind> = ChallengeKind.entries.toSet(),
    val sliderRounds: Int = 5,
    val tapRounds: Int = 3,
    val reasonWords: Int = 150,
)

/** Everything you can set. Loosening any of it waits [loosenDelayHours]. */
@Serializable
data class Rules(
    val apps: Map<String, AppRules> = emptyMap(),
    val dailyTotalMin: Int? = null,
    val totalPlan: StepDownPlan? = null,
    val appPlans: Map<String, StepDownPlan> = emptyMap(),
    val lockdown: Lockdown = Lockdown(),
    val overrides: OverrideSettings = OverrideSettings(),
    /** Break reminder for every app that counts, unless the app sets its own. */
    val breakReminderMin: Int? = null,
    val loosenDelayHours: Int = 24,
    val guardSettings: Boolean = true,
) {
    fun app(pkg: String): AppRules = apps[pkg] ?: AppRules()
}

/** One change to [Rules]. Each edit has a [key]; a new edit replaces a waiting edit with the same key. */
@Serializable
sealed interface Edit {
    val key: String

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

    @Serializable @SerialName("delay")
    data class SetLoosenDelay(val hours: Int) : Edit { override val key get() = "delay" }

    @Serializable @SerialName("guard")
    data class SetGuard(val on: Boolean) : Edit { override val key get() = "guard" }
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
)

@Serializable
data class LastApp(val pkg: String, val leftAt: Long)

/** A time when ControlMe wasn't running while the phone was in use. */
@Serializable
data class Gap(val from: Long, val to: Long)

/** What you've earned and used. Kept per step-down plan key ("total" or "app:<pkg>"). */
@Serializable
data class PlanRecord(val decidedThrough: Int, val skipped: Set<Int> = emptySet())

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
    val overridesUsed: Int = 0,
    /** package -> time until which the app may open without a breather. */
    val breatherPass: Map<String, Long> = emptyMap(),
    val remindedLockdownFor: Long? = null,
    val announcedLockdownFor: Long? = null,
    val lastSeen: Long? = null,
    val gaps: List<Gap> = emptyList(),
    val plans: Map<String, PlanRecord> = emptyMap(),
)

/** Facts about the phone that the shell supplies. Not saved. */
data class Env(
    val zone: java.time.ZoneId,
    /** ControlMe's own package. */
    val self: String,
    /** Apps that are never blocked or counted: the launcher, system UI, the dialer. */
    val alwaysAllowed: Set<String> = emptySet(),
)
