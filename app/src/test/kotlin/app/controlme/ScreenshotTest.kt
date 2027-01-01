package app.controlme

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import app.controlme.core.*
import app.controlme.engine.Protection
import app.controlme.ui.Route
import app.controlme.ui.cover.ChallengeScreen
import app.controlme.ui.cover.CoverScreen
import app.controlme.ui.screens.*
import app.controlme.ui.theme.ControlMeTheme
import androidx.compose.ui.graphics.Color
import app.controlme.ui.theme.Colors
import app.controlme.ui.theme.Palette
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws each screen into build/screens so it can be compared with docs/mockups.
 * These aren't pass/fail checks of looks; they catch crashes and let a person review the screens.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val ctx get() = ApplicationProvider.getApplicationContext<ControlMeApp>()
    private val out = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }

    private val apps = mapOf(
        "com.google.android.youtube" to "YouTube", "com.reddit.frontpage" to "Reddit", "com.instagram.android" to "Instagram",
        "com.android.chrome" to "Chrome", "com.google.android.apps.messaging" to "Messages", "com.google.android.apps.maps" to "Maps",
        "com.zhiliaoapp.musically" to "TikTok", "com.android.camera" to "Camera", "com.snapchat.android" to "Snapchat",
    )
    private val YT = "com.google.android.youtube"

    @Before fun seed() {
        // Draw with the mockup colors, so the pictures match docs/mockups.
        Palette.use(Colors.Mockups)
        for ((pkg, label) in apps) ctx.installFake(pkg, label)
        val e = ctx.engine
        val now = e.time()
        val day = Time.day(now, e.env.zone)
        fun at(minAgo: Int) = now - minAgo * Time.MINUTE
        val rules = Rules(
            apps = mapOf(
                YT to AppRules(Group.Controlled, dailyLimitMin = 60, breatherSec = 30, breakReminderMin = 20),
                "com.reddit.frontpage" to AppRules(Group.Controlled, breatherSec = 60, maxOpensPerDay = 6),
                "com.instagram.android" to AppRules(Group.Controlled, dailyLimitMin = 20, allowedTimes = listOf(TimeWindow(0, 23 * 60 + 59))),
                "com.zhiliaoapp.musically" to AppRules(Group.Banned),
                "com.google.android.apps.messaging" to AppRules(Group.Essential),
                "com.google.android.apps.maps" to AppRules(Group.NotCounted),
                "com.android.camera" to AppRules(Group.Essential),
            ),
            totalPlan = StepDownPlan(185, day - 15, StepAmount.Percent(10), 90, Time.dow(day + 1), 3),
            lockdown = Lockdown(enabled = true, window = TimeWindow(22 * 60, 6 * 60)),
            groups = mapOf(
                "social" to AppGroup(Copy.GROUP_SOCIAL, setOf("com.reddit.frontpage", "com.instagram.android", "com.android.chrome"),
                    AppRules(Group.Controlled, dailyLimitMin = 60, breatherSec = 10)),
                "messages" to AppGroup(Copy.GROUP_MESSAGES, setOf("com.google.android.apps.messaging"), AppRules(Group.Essential)),
            ),
        )
        val start = State(rules = rules, setupDoneAt = now - Time.HOUR, newApps = listOf("com.android.camera"))
        val evs = mutableListOf<Event>()
        fun use(pkg: String, from: Int, mins: Int) {
            evs += Event.Foreground(pkg, at(from))
            var m = from - 4
            while (m > from - mins) { evs += Event.Tick(at(m)); m -= 4 }
            evs += Event.Tick(at(from - mins))
        }
        use("com.google.android.apps.messaging", 190, 38)
        use(YT, 150, 52)
        use("com.reddit.frontpage", 95, 21)
        use("com.android.chrome", 70, 14)
        use("com.instagram.android", 50, 9)
        evs += Event.OverrideEarned(OverrideTarget.App(YT), 5, at(40))
        evs += Event.EditRules(Edit.SetApp(YT, AppRules(Group.Controlled, dailyLimitMin = 90, breatherSec = 30, breakReminderMin = 20)), at(30))
        // Work out the state with the core. Sending events and waiting would block the thread the engine needs.
        e.replaceState(evs.fold(start) { st, ev -> Core.step(e.env, st, ev).state })
    }

    private val ready = Protection.Status(accessibility = true, admin = true, notifications = true, battery = false, installUpdates = false)

    private fun save(file: String, bmp: Bitmap) = File(out, file).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun shot(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            ControlMeTheme { Box(Modifier.fillMaxSize().background(Palette.Bg)) { content() } }
        }
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        save("$name.png", bmp)
    }

    @Test fun today() = shot("01-today") { TodayScreen(ready, {}) }
    @Test fun appsList() = shot("02-apps") { AppsScreen({}, avg) }
    @Test fun appsSingle() = shot("02b-apps-single") { AppsScreen({}, avg, startView = 1) }
    /** Sets today's use directly, so these pictures look the same at any time of day. */
    private fun useToday() {
        val s = ctx.engine.state.value
        val day = Time.day(ctx.engine.time(), ctx.engine.env.zone)
        val mins = mapOf("com.google.android.apps.messaging" to 38, YT to 52, "com.reddit.frontpage" to 21, "com.android.chrome" to 14,
            "com.instagram.android" to 9, "com.google.android.apps.maps" to 12, "com.zhiliaoapp.musically" to 2, "com.android.settings" to 4)
        ctx.engine.replaceState(s.copy(usage = mapOf(day to mins.mapValues { it.value * Time.MINUTE }), session = null))
    }
    @Test fun todayGroups() = todayShot("01b-today-groups") { Tall { TodayScreen(ready, {}, startByGroup = true) } }
    @Test fun todayApps() = todayShot("01c-today-apps") { Tall { TodayScreen(ready, {}) } }
    /** Draws a widget at [w] x [h] dp, the way a launcher would. */
    private fun widget(name: String, w: Int, h: Int, medium: Boolean, locked: Boolean = false, prepare: () -> Unit = {}) {
        useToday()
        prepare()
        val s = ctx.engine.state.value
        val m = Time.minuteOfDay(ctx.engine.time(), ctx.engine.env.zone)
        // Lockdown is either on now, or hours away, at any time of day.
        val from = Math.floorMod(m + if (locked) -60 else 300, Time.DAY_MINUTES)
        ctx.engine.replaceState(s.copy(rules = s.rules.copy(lockdown = Lockdown(true, window = TimeWindow(from, (from + 120) % Time.DAY_MINUTES)))))
        val size = androidx.compose.ui.unit.DpSize(w.dp, h.dp)
        val g = if (medium) app.controlme.widget.MediumWidget() else app.controlme.widget.SmallWidget()
        val views = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Default) { g.compose(ctx, size = size) }
        val d = ctx.resources.displayMetrics.density
        // Android only fills a widget's list inside a widget host.
        val host = android.appwidget.AppWidgetHostView(compose.activity)
        compose.activity.setContentView(host)
        val v = views.apply(compose.activity, host)
        host.addView(v, android.widget.FrameLayout.LayoutParams((w * d).toInt(), (h * d).toInt()))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap((w * d).toInt(), (h * d).toInt(), Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(bmp))
        save("$name.png", bmp)
    }
    @Test fun widgetWide() = widget("40-widget-wide", 330, 70, medium = true)
    @Test fun widgetWideLocked() = widget("41-widget-wide-lockdown", 330, 70, medium = true, locked = true)
    /** A tall phone's single row: the card stays as short as the ring. */
    @Test fun widgetWideTallRow() = widget("46-widget-wide-tall-row", 330, 120, medium = true)
    @Test fun widgetWideTall() = widget("42-widget-wide-tall", 330, 170, medium = true)
    @Test fun widgetTwoByTwo() = widget("47-widget-2x2", 165, 185, medium = true)
    @Test fun widgetTwoByOne() = widget("48-widget-2x1", 165, 90, medium = true)

    /** Pictures with a black and green system theme. */
    private fun green() = Palette.use(Colors.from(androidx.compose.material3.darkColorScheme(
        surfaceContainerLowest = Color(0xFF0A0F0A), surfaceContainerLow = Color(0xFF181D18), surfaceContainerHigh = Color(0xFF262B26),
        outlineVariant = Color(0xFF414941), outline = Color(0xFF8B9389), onSurface = Color(0xFFDFE4DC), onSurfaceVariant = Color(0xFFC1C9BE),
        primary = Color(0xFF8DD88E), primaryContainer = Color(0xFF07521E), onPrimary = Color(0xFF003912),
    )))
    @Test fun greenToday() { green(); useToday(); shot("60-green-today") { TodayScreen(ready, {}) } }
    @Test fun greenGroups() { green(); shot("61-green-groups") { AppsScreen({}, avg) } }
    @Test fun greenCover() { green(); shot("62-green-block") {
        CoverScreen(Effect.Block("com.reddit.frontpage", BlockReason.GroupLimit, ctx.engine.time() + 5 * Time.HOUR, 2, true), {}, {})
    } }
    @Test fun greenWidget() { green(); widget("63-green-widget", 165, 185, medium = true) }

    /** ControlMe picks up the phone's own colors. */
    @Test fun systemColors() {
        Palette.load(ctx)
        org.junit.Assert.assertEquals(androidx.compose.material3.dynamicDarkColorScheme(ctx).primary, Palette.Accent)
        org.junit.Assert.assertNotEquals(Colors.Mockups.accent, Palette.Accent)
    }

    /** Checks that the themed icon and the notice icon draw something. */
    @Test fun themedIcon() {
        val icon = ctx.getDrawable(R.mipmap.ic_launcher) as android.graphics.drawable.AdaptiveIconDrawable
        val mono = icon.monochrome!!.apply { setTint(0xFF00FF00.toInt()); setBounds(0, 0, 108, 108) }
        val notice = androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.ic_notification)!!.apply { setTint(0xFF00FF00.toInt()); setBounds(108, 0, 216, 108) }
        val bmp = Bitmap.createBitmap(216, 108, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(bmp).let { mono.draw(it); notice.draw(it) }
        org.junit.Assert.assertEquals(0xFF00FF00.toInt(), bmp.getPixel(54 + 19, 54 - 18))
        save("17-themed-icons.png", bmp)
    }
    @Test fun widgetTiny() = widget("43-widget-small", 70, 70, medium = false)
    @Test fun widgetTinyLocked() = widget("44-widget-small-lockdown", 70, 70, medium = false, locked = true)
    @Test fun widgetSmallBig() = widget("45-widget-small-2x2", 150, 150, medium = false)

    /** 1h 12m past a limit. */
    private fun goOver() = ctx.engine.run {
        val used = Summary.today(env, state.value, time()).usedMs / Time.MINUTE
        replaceState(state.value.copy(rules = state.value.rules.copy(totalPlan = null, dailyTotalMin = (used - 72).toInt())))
    }
    @Test fun todayOver() { useToday(); goOver(); shot("01d-today-over") { TodayScreen(ready, {}) } }
    @Test fun widgetOver() = widget("49-widget-over", 165, 185, medium = true) { goOver() }
    @Test fun widgetWideOver() = widget("49b-widget-over-wide", 330, 70, medium = true) { goOver() }
    @Test fun widgetTinyOver() = widget("49c-widget-over-small", 70, 70, medium = false) { goOver() }
    @Test fun widgetBigOver() = widget("49d-widget-over-2x2", 150, 150, medium = false) { goOver() }
    @Test fun widgetEmergency() = widget("49e-widget-emergency", 165, 185, medium = true) { useEmergency(on = true) }
    @Test fun widgetTinyEmergency() = widget("49f-widget-emergency-small", 70, 70, medium = false) { useEmergency(on = true) }

    /** Website rules, with some time today. */
    private fun withSites() {
        useToday()
        ctx.installFake("com.android.chrome", "Chrome", handles = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE))
        ctx.installFake("com.example.odd", "Odd Browser", handles = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE))
        val s = ctx.engine.state.value
        val now = ctx.engine.time()
        val social = s.rules.groups.getValue("social")
        ctx.engine.replaceState(s.copy(
            rules = s.rules.copy(
                apps = s.rules.apps + mapOf(
                    "site:news.example.org" to AppRules(Group.Controlled, dailyLimitMin = 20, breatherSec = 15),
                    SiteCategory.Adult.key to AppRules(Group.Banned),
                    SiteCategory.Social.key to AppRules(Group.Controlled, dailyLimitMin = 30),
                ),
                groups = s.rules.groups + ("social" to social.copy(apps = social.apps + "site:reddit.com")),
                siteExceptions = mapOf(SiteCategory.Social to setOf("linkedin.com")),
            ),
            siteUse = mapOf(Time.day(now, ctx.engine.env.zone) to mapOf("com.android.chrome|site:reddit.com|sites:social" to 8 * Time.MINUTE,
                "com.android.chrome|site:news.example.org" to 4 * Time.MINUTE)),
            browsers = mapOf("com.android.chrome" to BrowserCheck(lastReadAt = now), "com.example.odd" to BrowserCheck(lastFailedAt = now)),
        ))
    }
    @Test fun websites() { withSites(); shot("60-websites") { Tall { WebsitesScreen {} } } }
    @Test fun website() { withSites(); shot("61-website") { Tall { WebsiteScreen("site:reddit.com", {}, {}) } } }
    @Test fun websiteOwnRules() { withSites(); shot("61b-website-own") { Tall { WebsiteScreen("site:news.example.org", {}, {}) } } }
    @Test fun websiteCategory() { withSites(); shot("62-website-category") { Tall { WebsiteScreen(SiteCategory.Social.key, {}, {}) } } }
    @Test fun websiteGroup() { withSites(); shot("63-group-with-website") { Tall { GroupScreen("social", {}, avg) } } }
    @Test fun todayWebsites() { withSites(); shot("64-today-websites") { Tall { TodayScreen(ready, {}) } } }
    private fun siteCover(name: String, c: Cover) { withSites(); shot(name) {
        Box(Modifier.padding(top = 80.dp)) { app.controlme.ui.cover.ShieldScreen(c, hasBar = true) {} }
    } }
    @Test fun websiteLimit() = siteCover("65-website-limit",
        Effect.Block("site:instagram.com", BlockReason.AppLimit, ctx.engine.time() + 3 * Time.HOUR, 2, true, rule = SiteCategory.Social.key))
    @Test fun websiteBlocked() = siteCover("66-website-blocked",
        Effect.Block("site:adult.example", BlockReason.Banned, null, 2, false, rule = SiteCategory.Adult.key))

    private fun history() {
        val s = ctx.engine.state.value
        val day = Time.day(ctx.engine.time(), ctx.engine.env.zone)
        val usage = (0..55).associate { ago ->
            val wave = listOf(0, 18, -12, 25, -20, 8, 30)[ago % 7]
            day - ago to mapOf(YT to (60 + ago + wave) * Time.MINUTE, "com.reddit.frontpage" to (30L + ago / 2) * Time.MINUTE,
                "com.instagram.android" to (if (ago < 8) 25L else 12L) * Time.MINUTE)
        }
        val limits = (0..40).associate { day - it to 135 + it / 7 * 10 }
        ctx.engine.replaceState(s.copy(usage = usage, totalLimits = limits, session = null))
    }
    @Test fun trendsDays() { history(); shot("33-trends-days") { TrendsScreen(null, {}, {}) } }
    @Test fun trendsWeeks() { history(); shot("34-trends-weeks") { TrendsScreen(null, {}, {}, startWeeks = true) } }
    @Test fun trendsApp() { history(); shot("35-trends-app") { TrendsScreen(YT, {}, {}) } }
    @Test fun trendsEmpty() { useToday(); shot("36-trends-empty") { TrendsScreen(null, {}, {}) } }

    @Test fun bottomMenu() = shot("32-bottom-menu") {
        androidx.compose.foundation.layout.Column { repeat(5) { app.controlme.ui.BottomMenu(it) {} } }
    }
    private fun todayShot(name: String, content: @Composable () -> Unit) { useToday(); shot(name, content) }
    private fun planWith(p: StepDownPlan?) {
        val s = ctx.engine.state.value
        ctx.engine.replaceState(s.copy(rules = s.rules.copy(totalPlan = p), plans = emptyMap(), pending = emptyList()))
    }
    private val basePlan get() = ctx.engine.state.value.rules.totalPlan!!
    @Test fun planMinutes() { planWith(basePlan.copy(amount = StepAmount.Minutes(15))); shot("11b-plan-minutes") { Tall { PlanScreen(null, {}, {}) } } }
    @Test fun planPace() { planWith(basePlan.copy(amount = StepAmount.Pace)); shot("11c-plan-pace") { Tall { PlanScreen(null, {}, {}) } } }
    @Test fun planNone() { planWith(null); shot("11d-plan-none") { Tall { PlanScreen(null, {}, {}) } } }

    /** Shrinks a screen by half, so a picture shows twice as much of it. */
    @Composable private fun Tall(content: @Composable () -> Unit) {
        val d = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density / 1.7f, d.fontScale)) {
            Box(Modifier.padding(end = 250.dp)) { content() }
        }
    }
    @Test fun appRules() = shot("03-app-rules") { AppRulesScreen(YT, {}, {}) }
    /** Looser changes that wait, made after the grace period. */
    private fun withWaiting() = ctx.engine.run {
        val r = state.value.rules
        val social = r.groups.getValue("social")
        val edits = listOf(
            Edit.SetApp(YT, r.app(YT).copy(dailyLimitMin = 120, breatherSec = null)),
            Edit.SetGroup("social", social.copy(apps = social.apps - "com.android.chrome", rules = social.rules.copy(dailyLimitMin = 90))),
            Edit.SetLockdown(r.lockdown.copy(window = TimeWindow(23 * 60, 6 * 60), days = setOf(1, 2, 3, 4, 7))),
            Edit.SetOverrides(r.overrides.copy(sliderRounds = 1)),
            Edit.SetLoosenDelay(60),
        )
        replaceState(edits.fold(state.value.copy(setupDoneAt = 0)) { s, e -> Core.step(env, s, Event.EditRules(e, time())).state })
    }
    @Test fun waitingApp() { withWaiting(); shot("70-waiting-app") { Tall { AppRulesScreen(YT, {}, {}) } } }
    @Test fun waitingGroup() { withWaiting(); shot("71-waiting-group") { Tall { GroupScreen("social", {}, avg) } } }
    @Test fun waitingLockdown() { withWaiting(); shot("72-waiting-lockdown") { Tall { LockdownScreen {} } } }
    @Test fun waitingSettings() { withWaiting(); shot("73-waiting-settings") { Tall { SettingsScreen(ready) {} } } }
    @Test fun waitingApps() { withWaiting(); shot("74-waiting-apps") { AppsScreen({}, avg, startView = 1) } }
    @Test fun breather() = shot("04-breather") { CoverScreen(Effect.Breather("com.reddit.frontpage", 60, 4), {}, {}) }
    @Test fun timesUp() = shot("05-times-up") {
        CoverScreen(Effect.Block("com.android.chrome", BlockReason.DailyTotal, ctx.engine.time() + 3 * Time.HOUR, 2, true), {}, {})
    }
    @Test fun shield() = shot("05b-shield") {
        app.controlme.ui.cover.ShieldScreen(Effect.Block("com.reddit.frontpage", BlockReason.AppLimit, ctx.engine.time() + 3 * Time.HOUR, 2, true)) {}
    }
    @Test fun reason() = shot("06-reason") { Box(Modifier.padding(24.dp)) { ChallengeScreen(ChallengeKind.Reason, Copy.whyNeed(OverrideTarget.App(YT), "YouTube"), {}, {}) } }
    @Test fun slider() = shot("07-slider") { Box(Modifier.padding(24.dp)) { ChallengeScreen(ChallengeKind.Slider, "YouTube", {}, {}) } }
    @Test fun tap() = shot("08-tap") { Box(Modifier.padding(24.dp)) { ChallengeScreen(ChallengeKind.TapOrder, "YouTube", {}, {}) } }
    @Test fun lockdownBlock() = shot("09-lockdown-block") {
        CoverScreen(Effect.Block("com.reddit.frontpage", BlockReason.Lockdown, ctx.engine.time() + 7 * Time.HOUR, 2, true), {}, {})
    }
    @Test fun lockdownSchedule() = shot("10-lockdown-schedule") { LockdownScreen {} }
    @Test fun plan() = shot("11-plan") { PlanScreen(null, {}, {}) }
    @Test fun settings() = shot("12-settings") { SettingsScreen(ready) {} }
    @Test fun systemApps() {
        ctx.installFake("com.example.launcher", "Nova Launcher", handles = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        ctx.installFake("com.example.clock", "Clock", system = true, handles = Intent(android.provider.AlarmClock.ACTION_SET_ALARM))
        ctx.installFake("com.example.shell", "Android Shell", system = true, handles = Intent("com.example.NOTHING"))
        shot("12b-system-apps") { SystemAppsScreen {} }
    }
    @Test fun emergencyAsk() = shot("18-emergency-ask") { CoverScreen(Cover.Emergency(), {}, {}) }
    @Test fun emergencyRefill() = shot("18b-emergency-refill") {
        CoverScreen(Cover.Earn(OverrideTarget.EmergencyRefill, Copy.EMERGENCY_WHAT), {}, {})
    }
    private fun useEmergency(on: Boolean) = ctx.engine.run {
        val s = Core.step(env, state.value, Event.EmergencyStarted(time())).state
        replaceState(if (on) s else Core.step(env, s, Event.EmergencyEnded(time())).state)
    }
    @Test fun emergencyOn() { useToday(); useEmergency(on = true); shot("19-emergency-on") { TodayScreen(ready, {}) } }
    @Test fun emergencyUsed() { useToday(); useEmergency(on = false); shot("19b-emergency-used") { TodayScreen(ready, {}) } }
    @Test fun guard() = shot("13-guard") { CoverScreen(Effect.Guard(2, true), {}, {}) }
    @Test fun banned() = shot("14-banned") {
        CoverScreen(Effect.Block("com.zhiliaoapp.musically", BlockReason.Banned, null, 2, false), {}, {})
    }
    @Test fun setup() = shot("15-setup") { SetupScreen(ready.copy(accessibility = false, admin = false), {}, {}) }

    // Setup walkthrough. Each page gets sample data, so these don't depend on the phone.
    private val avg = mapOf(
        YT to 70 * Time.MINUTE, "com.reddit.frontpage" to 45 * Time.MINUTE, "com.instagram.android" to 30 * Time.MINUTE,
        "com.android.chrome" to 25 * Time.MINUTE, "com.google.android.apps.messaging" to 20 * Time.MINUTE,
    )
    private val sample get() = ctx.engine.state.value.rules
    private fun page(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
        @Composable { androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 16.dp)) { content() } }

    @Test fun wWelcome() = shot("20-setup-welcome", page { app.controlme.ui.setup.WelcomePage() })
    @Test fun wUsage() = shot("21-setup-usage", page { app.controlme.ui.setup.UsagePage(true, 190 * Time.MINUTE) {} })
    @Test fun wGroups() = shot("22-setup-groups", page {
        app.controlme.ui.setup.GroupsPage(sample, rememberApps(), avg, onSort = {}, onOpen = {})
    })
    @Test fun wGroup() = shot("23-group") { GroupScreen("social", {}, avg) }
    private fun withFeeds() {
        val s = ctx.engine.state.value
        val day = Time.day(ctx.engine.time(), ctx.engine.env.zone)
        ctx.engine.replaceState(s.copy(
            rules = s.rules.copy(feeds = mapOf(
                Feed.SNAPCHAT to FeedRules(blocked = true),
                Feed.SHORTS to FeedRules(dailyLimitMin = 15, interval = FeedInterval(5, 60), blockedTimes = listOf(TimeWindow(22 * 60, 7 * 60))),
            )),
            feedUse = mapOf(day to mapOf("SHORTS" to 9 * Time.MINUTE)),
        ))
    }
    @Test fun parts() { withFeeds(); shot("50-parts") { PartsScreen({}, {}) } }
    @Test fun partSnapchat() { withFeeds(); shot("51-part-spotlight") { FeedScreen(Feed.SNAPCHAT) {} } }
    @Test fun partShorts() { withFeeds(); shot("52-part-shorts") { FeedScreen(Feed.SHORTS) {} } }
    @Test fun partInApp() { withFeeds(); shot("53-app-with-part") { AppRulesScreen("com.snapchat.android", {}, {}) } }
    @Test fun partMarks() { withFeeds(); shot("54-apps-marks") { AppsScreen({}, avg, startView = 1) } }
    @Test fun wParts() = shot("55-setup-parts", page {
        ScreenTitle(Copy.PARTS_TITLE, Copy.PARTS_SUB)
        PartsList(sample, rememberApps(), {}) {}
    })
    @Test fun wTotal() = shot("24-setup-total", page {
        app.controlme.ui.setup.TotalPage(sample.copy(totalPlan = null, dailyTotalMin = 120), 190) { _, _ -> }
    })
    @Test fun wLockdown() = shot("25-setup-lockdown", page { app.controlme.ui.setup.LockdownPage(sample) {} })
    @Test fun wOverrides() = shot("26-setup-overrides", page { app.controlme.ui.setup.OverridesPage(sample.overrides) {} })
    @Test fun wSpeed() = shot("27-setup-speed", page { app.controlme.ui.setup.SpeedPage(60, true, {}, {}) })
    @Test fun wDone() = shot("28-setup-done", page { app.controlme.ui.setup.DonePage(sample) })
    @Test fun wSort() = shot("30-setup-sort") {
        app.controlme.ui.setup.SortOneByOne(listOf(YT, "com.reddit.frontpage", "com.android.chrome"), sample, rememberApps(), avg) {}
    }
    @Test fun wPicker() = shot("31-group-picker") {
        androidx.compose.foundation.layout.Column(Modifier.padding(top = 24.dp).background(Palette.Surface)) {
            app.controlme.ui.setup.GroupPicker(YT, "YouTube", 70 * Time.MINUTE, sample, {}, {})
        }
    }
    @Test fun groupBlock() = shot("29-group-limit") {
        CoverScreen(Effect.Block("com.reddit.frontpage", BlockReason.GroupLimit, ctx.engine.time() + 5 * Time.HOUR, 2, true), {}, {})
    }

    /** The launcher icon, then the themed (monochrome) icon in 2 launcher tints. */
    @Test fun icons() {
        val size = 216
        val bmp = Bitmap.createBitmap(size * 3, size, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        fun layer(id: Int, x: Int, bg: Int, tint: Int?) {
            c.save(); c.clipRect(x, 0, x + size, size); c.drawColor(bg)
            val d = androidx.core.content.ContextCompat.getDrawable(ctx, id)!!.mutate()
            if (tint != null) d.setTint(tint)
            d.setBounds(x, 0, x + size, size); d.draw(c); c.restore()
        }
        layer(R.drawable.ic_launcher_fg, 0, 0xFF0E1014.toInt(), null)
        layer(R.drawable.ic_launcher_mono, size, 0xFFDCE3F5.toInt(), 0xFF2E3B5B.toInt())
        layer(R.drawable.ic_launcher_mono, size * 2, 0xFF2E3B5B.toInt(), 0xFFDCE3F5.toInt())
        save("16-icons.png", bmp)
    }
}
