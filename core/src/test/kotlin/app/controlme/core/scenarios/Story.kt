package app.controlme.core.scenarios

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import java.time.LocalDate
import java.time.ZoneId

/**
 * A tiny language for user stories. A story moves a fake clock forward and sends the same
 * events the Android shell sends, then checks what ControlMe decided.
 */
class Story(val zone: ZoneId = ZoneId.of("America/Chicago")) {
    val env = Env(zone, SELF, setOf(LAUNCHER, PICKER, KEYBOARD), helpers = setOf(PICKER, KEYBOARD, FIREFOX))
    /** Stories start after setup, so looser changes wait. Call [freshInstall] to start before setup. */
    var state = State(setupDoneAt = 0L)
    var now: Long = Time.at(WEEK0, 8 * 60, zone)
        private set

    /** Effects from the last action. */
    var effects: List<Effect> = emptyList()
        private set

    fun rules(r: Rules) { state = state.copy(rules = r) }
    fun freshInstall() { state = State() }
    fun finishSetup() { effects = send(Event.SetupFinished(now)) }

    /** Moves the clock to a time like "Mon 19:00" in week [week] (week 0 starts Monday, Jan 5, 2026). */
    fun at(time: String, week: Int = 0) {
        val (d, hm) = time.split(" ")
        val (h, m) = hm.split(":").map { it.toInt() }
        val day = WEEK0 + week * 7 + DAYS.indexOf(d)
        val t = Time.at(day, h * 60 + m, zone)
        require(t >= now) { "a story can't go back in time" }
        now = t
    }

    val today: Int get() = Time.day(now, zone)

    /** How far someone has moved the phone's clock, and the time zone they picked. */
    private var moved = 0L
    private var phoneZone = zone.id

    /** Someone sets the phone's clock ahead, or back if [minutes] is below 0. Real time, like [now], stays the same. */
    fun moveClock(minutes: Int) { moved += minutes * Time.MINUTE }
    /** Someone picks a time zone by hand. */
    fun pickZone(id: String) { phoneZone = id; effects = send(Event.Tick(now)) }

    private fun send(e: Event): List<Effect> {
        val d = PhoneClock.step(env, state, ClockReading(now + moved, now, 0, phoneZone)) { at -> e.also { at shouldBe now } }
        state = d.state
        return d.effects
    }

    fun open(pkg: String) { effects = send(Event.Foreground(pkg, now)) }
    fun home() = open(LAUNCHER)
    /** Opens a feed inside the app that's open. */
    fun openFeed(feed: Feed, story: Boolean = false, message: Boolean = false) { effects = send(Event.FeedSeen(feed, now, story, message)) }
    fun leaveFeed() { effects = send(Event.FeedSeen(null, now)) }

    /** Watches a feed for [minutes], with the checks the phone would make. Stops early if ControlMe closes it. */
    fun watch(feed: Feed, minutes: Int, story: Boolean = false, message: Boolean = false) {
        val end = now + minutes * Time.MINUTE
        openFeed(feed, story, message)
        while (now < end) {
            val next = effects.filterIsInstance<Effect.AllowFeed>().singleOrNull() ?: return
            now = minOf(end, now + maxOf(1000L, next.checkInMs))
            openFeed(feed, story, message)
        }
    }
    val feedBlock get() = effects.filterIsInstance<Effect.BlockFeed>().singleOrNull()?.block
    fun screenOff() { effects = send(Event.ScreenOff(now)) }
    fun installed(pkg: String) { effects = send(Event.PackageAdded(pkg, now)) }
    fun page(p: Page) { effects = send(Event.GuardedPage(p, now)) }
    fun breatherDone(pkg: String) { effects = send(Event.BreatherDone(pkg, now)) }
    fun earn(target: OverrideTarget, minutes: Int) { effects = send(Event.OverrideEarned(target, minutes, now)) }
    /** Opens a website in the browser that's open. [on] are the lists it's on. */
    fun visit(host: String, vararg on: SiteCategory) { effects = send(Event.SiteSeen(state.session!!.onScreen, host, on.toSet(), now)) }
    fun startEmergency(open: String? = null) { effects = send(Event.EmergencyStarted(now, open)) }
    fun endEmergency() { effects = send(Event.EmergencyEnded(now)) }
    fun edit(e: Edit) { effects = send(Event.EditRules(e, now)) }

    /** Keeps the screen on for [minutes], with a tick every 30 seconds like the real service. */
    fun use(minutes: Int) {
        val fx = mutableListOf<Effect>()
        val end = now + minutes * Time.MINUTE
        while (now < end) {
            now = minOf(end, now + 30_000L)
            fx += send(Event.Tick(now))
        }
        effects = fx
    }

    /** The phone looks at the screen and finds [pkg] in front, without any event about it. */
    fun look(pkg: String) { effects = send(Event.Tick(now, pkg)) }

    /** Lets time pass with the screen off. */
    fun wait(minutes: Int) { now += minutes * Time.MINUTE }
    fun waitSeconds(seconds: Int) { now += seconds * 1000L }

    // ---- Checks ----
    val blocks get() = effects.filterIsInstance<Effect.Block>()

    fun expectOpen(pkg: String) {
        blocks.map { it.pkg } shouldNotContain pkg
        effects.filterIsInstance<Effect.Breather>() shouldBe emptyList()
        state.session?.pkg shouldBe pkg
    }

    fun expectBlocked(pkg: String, reason: BlockReason): Effect.Block {
        val b = blocks.singleOrNull { it.pkg == pkg }
        (b?.reason) shouldBe reason
        return b!!
    }

    fun expectBreather(pkg: String, seconds: Int) {
        effects.filterIsInstance<Effect.Breather>().map { it.pkg to it.seconds } shouldContain (pkg to seconds)
    }

    fun today() = Summary.today(env, state, now)

    companion object {
        const val SELF = "io.github.collintfr.controlme"
        const val LAUNCHER = "launcher"
        val WEEK0 = LocalDate.of(2026, 1, 5).toEpochDay().toInt()
        val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    }
}

/** Declares a story as a test. */
fun FunSpec.story(name: String, body: Story.() -> Unit) = test(name) { Story().body() }

// App names used in stories.
const val YOUTUBE = "com.google.android.youtube"
const val REDDIT = "com.reddit.frontpage"
const val INSTAGRAM = "com.instagram.android"
const val TIKTOK = "com.zhiliaoapp.musically"
const val MESSAGES = "com.google.android.apps.messaging"
const val SNAPCHAT = "com.snapchat.android"
const val MAPS = "com.google.android.apps.maps"
const val CHROME = "com.android.chrome"
/** Android's file picker. It's also named "Files", but it isn't Files by Google. */
const val PICKER = "com.google.android.documentsui"
const val KEYBOARD = "com.example.keyboard"
const val READER = "com.example.rss"
const val FIREFOX = "org.mozilla.firefox"
const val PLANNER = "com.example.planner"
const val NOTES = "com.example.notes"
const val GAME_A = "com.example.games.puzzle"
const val GAME_B = "com.example.games.racing"
