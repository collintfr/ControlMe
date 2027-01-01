package app.controlme.core.scenarios

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** The user stories from docs/scenarios.md. Keep the two in sync. */
class Scenarios : FunSpec({

    story("1. Evening YouTube: you hit your 1h limit, beat the slider, pick 20 minutes, and get blocked again") {
        rules(Rules(apps = mapOf(YOUTUBE to AppRules(Group.Controlled, dailyLimitMin = 60))))
        at("Mon 19:00")
        open(YOUTUBE); expectOpen(YOUTUBE)
        use(59); blocks.shouldBeEmpty()
        use(1)
        val b = expectBlocked(YOUTUBE, BlockReason.AppLimit)
        b.canOverride shouldBe true
        b.overridesLeft shouldBe 3
        Copy.clock(b.opensAgainAt!!, zone) shouldBe "12:00 AM"

        var slider = Challenges.Slider(seed = 42, rounds = state.rules.overrides.sliderRounds)
        slider = slider.release(if (slider.target == 1) 2 else slider.target - 1) // a miss
        slider.done shouldBe 0
        while (!slider.finished) slider = slider.release(slider.target)
        earn(OverrideTarget.App(YOUTUBE), minutes = 20)
        effects shouldContain Effect.Launch(YOUTUBE)

        open(YOUTUBE); expectOpen(YOUTUBE)
        use(19); blocks.shouldBeEmpty()
        use(1)
        expectBlocked(YOUTUBE, BlockReason.AppLimit).overridesLeft shouldBe 2
    }

    story("2. Midnight scroll: lockdown blocks Reddit, Messages still works, and you end lockdown early with a reason") {
        rules(
            Rules(
                apps = mapOf(MESSAGES to AppRules(Group.Essential)),
                lockdown = Lockdown(enabled = true, window = TimeWindow(22 * 60, 6 * 60), remindBeforeMin = 30),
            ),
        )
        at("Mon 21:20")
        open(CHROME); use(10)
        effects.filterIsInstance<Effect.LockdownSoon>().size shouldBe 1
        use(30)
        effects.filterIsInstance<Effect.LockdownStarted>().size shouldBe 1
        expectBlocked(CHROME, BlockReason.Lockdown)

        at("Mon 23:00")
        open(REDDIT)
        Copy.clock(expectBlocked(REDDIT, BlockReason.Lockdown).opensAgainAt!!, zone) shouldBe "6:00 AM"
        open(MESSAGES); expectOpen(MESSAGES)

        Challenges.checkReason(REASON, pasted = false).ok shouldBe true
        earn(OverrideTarget.Lockdown, minutes = 30)
        open(REDDIT); expectOpen(REDDIT)
        use(29); blocks.shouldBeEmpty()
        use(1); expectBlocked(REDDIT, BlockReason.Lockdown)
    }

    story("3. Weak moment: raising a limit at 9 PM waits until 9 PM the next day, and App info shows the guard") {
        rules(Rules(apps = mapOf(YOUTUBE to AppRules(Group.Controlled, dailyLimitMin = 60))))
        at("Mon 21:00")
        edit(Edit.SetApp(YOUTUBE, AppRules(Group.Controlled, dailyLimitMin = 90)))
        state.rules.app(YOUTUBE).dailyLimitMin shouldBe 60
        val waiting = state.pending.single()
        Copy.clock(waiting.effectiveAt, zone) shouldBe "9:00 PM"

        page(Page.ControlMeSettings)
        effects.single().shouldBeInstanceOf<Effect.Guard>().overridesLeft shouldBe 3

        at("Tue 20:59"); home()
        state.rules.app(YOUTUBE).dailyLimitMin shouldBe 60
        at("Tue 21:00"); home()
        state.rules.app(YOUTUBE).dailyLimitMin shouldBe 90

        // Making it stricter starts right away.
        edit(Edit.SetApp(YOUTUBE, AppRules(Group.Controlled, dailyLimitMin = 30)))
        state.rules.app(YOUTUBE).dailyLimitMin shouldBe 30
        state.pending.shouldBeEmpty()
    }

    story("4. Installed TikTok: ControlMe asks you to uninstall it and blocks it every time") {
        rules(Rules(apps = mapOf(TIKTOK to AppRules(Group.Banned))))
        at("Tue 12:00")
        installed(TIKTOK)
        effects shouldBe listOf(Effect.AskUninstall(TIKTOK))
        open(TIKTOK)
        val b = expectBlocked(TIKTOK, BlockReason.Banned)
        b.canOverride shouldBe false
        b.opensAgainAt shouldBe null

        val page = GuardPatterns.classify("com.android.vending", listOf("TikTok", "Install"), "ControlMe", mapOf("TikTok" to TIKTOK))
        page shouldBe Page.StoreListing(TIKTOK)
        page(page!!)
        expectBlocked(TIKTOK, BlockReason.Banned)
    }

    story("5. Step-down month: going over on 3 days in week 2 pauses that week's step") {
        rules(
            Rules(
                totalPlan = StepDownPlan(
                    startMin = 185, startDay = Story.WEEK0, amount = StepAmount.Percent(10),
                    floorMin = 90, stepDow = 1, pauseIfOverDays = 3,
                ),
            ),
        )
        fun normalDay(day: String, week: Int) { at("$day 09:00", week); open(CHROME); use(60); screenOff() }
        for (d in Story.DAYS) normalDay(d, 0)

        at("Mon 08:00", 1); home()
        today().limitMin shouldBe 167
        for (d in listOf("Mon", "Tue", "Wed")) {
            at("$d 09:00", 1); open(CHROME); use(167)
            expectBlocked(CHROME, BlockReason.DailyTotal)
            earn(OverrideTarget.App(CHROME), 30); open(CHROME); use(30); screenOff()
        }
        for (d in listOf("Thu", "Fri", "Sat", "Sun")) normalDay(d, 1)

        at("Mon 08:00", 2); home()
        today().limitMin shouldBe 167 // paused
        for (d in Story.DAYS) normalDay(d, 2)

        at("Mon 08:00", 3); home()
        today().limitMin shouldBe 150
        today().nextStep shouldBe (Story.WEEK0 + 28 to 135)
    }

    story("6. Daily total reached: apps that count are blocked; Maps and Messages still work") {
        rules(
            Rules(
                dailyTotalMin = 150,
                apps = mapOf(MAPS to AppRules(Group.NotCounted), MESSAGES to AppRules(Group.Essential)),
            ),
        )
        at("Mon 18:00")
        open(MAPS); use(20)
        open(YOUTUBE); use(150)
        expectBlocked(YOUTUBE, BlockReason.DailyTotal)
        open(MAPS); expectOpen(MAPS)
        open(MESSAGES); expectOpen(MESSAGES)
        open(REDDIT); expectBlocked(REDDIT, BlockReason.DailyTotal)
        today().usedMs shouldBe 150 * Time.MINUTE
        Copy.blockBody(BlockReason.DailyTotal, Time.startOfDay(today + 1, zone), zone) shouldBe
            "Apps that count toward your total are paused until 12:00 AM. Essential and Not counted apps still open."
    }

    story("7. Breather and opens: wait 60 seconds each time; the 7th open of the day is blocked") {
        rules(Rules(apps = mapOf(REDDIT to AppRules(Group.Controlled, breatherSec = 60, maxOpensPerDay = 6))))
        at("Wed 10:00")
        repeat(6) { i ->
            open(REDDIT); expectBreather(REDDIT, 60)
            open(Story.SELF) // the breather screen
            wait(1)
            breatherDone(REDDIT); effects shouldContain Effect.Launch(REDDIT)
            open(REDDIT); expectOpen(REDDIT)
            use(2)
            if (i == 0) {
                // Coming right back isn't a new open.
                home(); waitSeconds(60); open(REDDIT); expectOpen(REDDIT)
                state.opens[today]!![REDDIT] shouldBe 1
                // After a minute, it is. Leaving during the wait doesn't get you out of it.
                home(); waitSeconds(61)
                repeat(3) { open(REDDIT); expectBreather(REDDIT, 60); waitSeconds(2); home(); waitSeconds(1) }
            }
            home(); wait(30)
        }
        open(REDDIT)
        expectBlocked(REDDIT, BlockReason.OpensUsedUp)
    }

    story("8. Break reminder: after 20 minutes on Instagram you get a nudge") {
        rules(Rules(apps = mapOf(INSTAGRAM to AppRules(Group.Controlled, breakReminderMin = 20))))
        at("Thu 13:00")
        open(INSTAGRAM)
        use(19); effects.filterIsInstance<Effect.BreakReminder>().shouldBeEmpty()
        use(1); effects.filterIsInstance<Effect.BreakReminder>() shouldBe listOf(Effect.BreakReminder(INSTAGRAM, 20))
        use(20); effects.filterIsInstance<Effect.BreakReminder>() shouldBe listOf(Effect.BreakReminder(INSTAGRAM, 40))
        Copy.breakReminder("Instagram", 20) shouldBe "You've been on Instagram for 20m. Time for a break?"
    }

    story("9. Updates: a newer release is offered, and a private repo shows 'can't check' without breaking") {
        val body = javaClass.getResource("/release-sample.json")!!.readText()
        val d = Updates.decide("0.1.0", Fetch.Ok(body)).shouldBeInstanceOf<UpdateDecision.Available>()
        d.version shouldBe "0.1.1"
        d.shaUrl shouldBe "https://github.com/collintfr/controlme/releases/download/v0.1.1/controlme-0.1.1.apk.sha256"
        Updates.decide("0.1.1", Fetch.Ok(body)) shouldBe UpdateDecision.UpToDate
        Updates.decide("0.1.0", Fetch.NotFound) shouldBe UpdateDecision.CantCheck
        Copy.CANT_CHECK shouldBe "Can't check for updates right now. Try again later."
    }

    story("10. First setup: rules start right away, then the grace period ends and looser changes wait 1h") {
        freshInstall()
        at("Mon 09:00")
        val groups = Clusters.suggest(listOf(INSTAGRAM, REDDIT, MESSAGES, MAPS).map { InstalledApp(it, it) })
        groups.keys shouldBe setOf("social", "messages", "maps")
        for ((id, g) in groups) edit(Edit.SetGroup(id, g))
        edit(Edit.SetLoosenDelay(60))
        state.pending.shouldBeEmpty()
        state.rules.effective(MESSAGES).group shouldBe Group.Essential
        finishSetup()

        // Grace period: the first 24 hours after setup, even looser changes start right away.
        at("Mon 20:00")
        val social = state.rules.groups.getValue("social")
        edit(Edit.SetGroup("social", social.copy(rules = social.rules.copy(dailyLimitMin = 90))))
        state.rules.groups.getValue("social").rules.dailyLimitMin shouldBe 90

        // After the grace period, looser changes wait the 1h you chose.
        at("Tue 09:30")
        edit(Edit.SetGroup("social", social.copy(rules = social.rules.copy(dailyLimitMin = 120))))
        state.rules.groups.getValue("social").rules.dailyLimitMin shouldBe 90
        Copy.clock(state.pending.single().effectiveAt, zone) shouldBe "10:30 AM"
    }

    story("11. Shared Social limit: 40 minutes on Instagram leaves 20 for Reddit") {
        rules(
            Rules(
                groups = mapOf(
                    "social" to AppGroup("Social", setOf(INSTAGRAM, REDDIT), AppRules(Group.Controlled, dailyLimitMin = 60), GroupMode.Shared),
                ),
            ),
        )
        at("Wed 18:00")
        open(INSTAGRAM); expectOpen(INSTAGRAM); use(40)
        open(REDDIT); expectOpen(REDDIT); use(19); blocks.shouldBeEmpty()
        use(1)
        val b = expectBlocked(REDDIT, BlockReason.GroupLimit)
        Copy.blockTitle(b.reason, "Reddit", 60, "Social") shouldBe "You've used your 1h on Social."
        open(INSTAGRAM); expectBlocked(INSTAGRAM, BlockReason.GroupLimit)
        open(CHROME); expectOpen(CHROME)
    }

    story("12. Each app gets its own limit: two games, 30 minutes each") {
        rules(
            Rules(
                groups = mapOf(
                    "games" to AppGroup("Games", setOf(GAME_A, GAME_B), AppRules(Group.Controlled, dailyLimitMin = 30), GroupMode.EachApp),
                ),
            ),
        )
        at("Thu 17:00")
        open(GAME_A); use(30)
        expectBlocked(GAME_A, BlockReason.AppLimit)
        open(GAME_B); expectOpen(GAME_B); use(29); blocks.shouldBeEmpty()
    }

    story("13. Start over: a reset is instant during the grace period, and waits like any looser change after it") {
        freshInstall()
        at("Mon 09:00")
        edit(Edit.SetGroup("social", AppGroup("Social", setOf(INSTAGRAM), AppRules(Group.Controlled, dailyLimitMin = 30))))
        edit(Edit.SetLoosenDelay(60))
        finishSetup()

        // Still in the grace period: the reset starts right away, and setup opens again.
        at("Mon 12:00")
        edit(Edit.ResetAll)
        state.setupDoneAt shouldBe null
        state.rules shouldBe Rules()

        // Set up again, then use Instagram for 20 minutes the next day.
        edit(Edit.SetGroup("social", AppGroup("Social", setOf(INSTAGRAM), AppRules(Group.Controlled, dailyLimitMin = 30))))
        edit(Edit.SetLoosenDelay(60))
        finishSetup()
        at("Tue 13:00")
        open(INSTAGRAM); use(20); home()

        // After the grace period, the reset waits 1h.
        edit(Edit.ResetAll)
        state.setupDoneAt shouldNotBe null
        Copy.clock(state.pending.single().effectiveAt, zone) shouldBe "2:20 PM"

        // When it starts, your rules are gone and setup opens, but today's 20 minutes stay counted.
        wait(61); home()
        state.setupDoneAt shouldBe null
        state.rules shouldBe Rules()
        today().usedMs shouldBe 20 * Time.MINUTE
    }

    story("14. New app: ControlMe offers to sort an app you install after setup") {
        rules(Rules(groups = mapOf("games" to AppGroup("Games", setOf(GAME_A), AppRules(Group.Controlled, dailyLimitMin = 30)))))
        finishSetup()
        at("Fri 19:00")
        installed(GAME_B)
        state.newApps shouldBe listOf(GAME_B)
        effects.filterIsInstance<Effect.NewApp>().single().pkg shouldBe GAME_B

        // You put it in Games. That's stricter, so it starts right away, and the app leaves the list.
        val games = state.rules.groups.getValue("games")
        edit(Edit.SetGroup("games", games.copy(apps = games.apps + GAME_B)))
        state.newApps shouldBe emptyList()
        state.rules.effective(GAME_B).dailyLimitMin shouldBe 30
    }

    story("15. Match my pace: the limit follows your lighter days down") {
        rules(Rules(totalPlan = StepDownPlan(startMin = 180, startDay = Story.WEEK0, amount = StepAmount.Pace, floorMin = 60, stepDow = 1)))
        fun day(day: String, week: Int, minutes: Int) { at("$day 09:00", week); open(CHROME); use(minutes); screenOff() }
        for (d in listOf("Mon", "Tue", "Wed", "Thu", "Fri")) day(d, 0, 150)
        for (d in listOf("Sat", "Sun")) day(d, 0, 175)

        at("Mon 08:00", 1); home()
        today().limitMin shouldBe 150
        for (d in Story.DAYS) day(d, 1, 149)

        // You used almost all of it every day, so you get the smallest step.
        at("Mon 08:00", 2); home()
        today().limitMin shouldBe 145
        for (d in Story.DAYS) day(d, 2, 30)

        // A very light week can only cut the limit by 20%.
        at("Mon 08:00", 3); home()
        today().limitMin shouldBe 116
    }

    story("16. Trends: you see that this week was lighter, and which app changed") {
        rules(Rules(dailyTotalMin = 180))
        fun day(day: String, week: Int, video: Int) {
            at("$day 09:00", week); open(YOUTUBE); use(video); open(REDDIT); use(30); screenOff()
        }
        day("Sun", 0, 5) // ControlMe's first day doesn't count, because it may be partial.
        for (d in Story.DAYS) day(d, 1, 90)
        edit(Edit.SetDailyTotal(150))
        for (d in Story.DAYS) day(d, 2, 60)

        at("Mon 08:00", 3); home()
        Trends.compare(state, env, today) shouldBe Compared(nowMs = 90 * Time.MINUTE, beforeMs = 120 * Time.MINUTE)
        Trends.appChanges(state, env, today) shouldBe listOf(AppChange(YOUTUBE, 60 * Time.MINUTE, 90 * Time.MINUTE))
        // The chart keeps the limit each day had.
        Trends.byDay(state, env, today, 14).map { it.limitMin }.let { it.first() to it.last() } shouldBe (180 to 150)
    }

    story("17. Parts of apps: Spotlight is closed, but Snapchat still works") {
        rules(Rules(feeds = mapOf(Feed.SNAPCHAT to FeedRules(blocked = true))))
        at("Mon 18:00"); open(SNAPCHAT); expectOpen(SNAPCHAT); use(5)
        openFeed(Feed.SNAPCHAT)
        feedBlock?.reason shouldBe FeedBlockReason.Blocked
        // Snapchat itself is still open, and Stories play because you didn't include them.
        state.session?.pkg shouldBe SNAPCHAT
        openFeed(Feed.SNAPCHAT, story = true); feedBlock shouldBe null

        // Taking the block off waits, so an override opens Spotlight for now.
        edit(Edit.SetFeed(Feed.SNAPCHAT, FeedRules()))
        openFeed(Feed.SNAPCHAT); feedBlock?.reason shouldBe FeedBlockReason.Blocked
        earn(OverrideTarget.FeedPart(Feed.SNAPCHAT), 10)
        watch(Feed.SNAPCHAT, 30)
        now shouldBe Time.at(today, 18 * 60 + 15, zone)
        feedBlock?.reason shouldBe FeedBlockReason.Blocked
    }

    story("18. One limit for every feed: Shorts and Reels share 20 minutes") {
        rules(Rules(allFeeds = FeedRules(dailyLimitMin = 20, allowMessages = true)))
        at("Mon 12:00"); open(YOUTUBE); watch(Feed.SHORTS, 12); feedBlock shouldBe null
        open(INSTAGRAM); watch(Feed.REELS, 30)
        now shouldBe Time.at(today, 12 * 60 + 20, zone)
        feedBlock?.reason shouldBe FeedBlockReason.DailyLimit
        // A Reel your friend sends you still plays, and you can still use Instagram.
        openFeed(Feed.REELS, message = true); feedBlock shouldBe null
        state.session?.pkg shouldBe INSTAGRAM
        leaveFeed(); screenOff()
        at("Tue 09:00"); open(INSTAGRAM); openFeed(Feed.REELS); feedBlock shouldBe null
    }

    story("19. Time per interval: 5 minutes of Shorts in every hour") {
        rules(Rules(feeds = mapOf(Feed.SHORTS to FeedRules(interval = FeedInterval(5, 60), blockedTimes = listOf(TimeWindow(22 * 60, 7 * 60))))))
        at("Mon 20:00"); open(YOUTUBE); watch(Feed.SHORTS, 10)
        feedBlock?.reason shouldBe FeedBlockReason.Interval
        feedBlock?.opensAgainAt shouldBe Time.at(today, 21 * 60, zone)
        at("Mon 21:00"); openFeed(Feed.SHORTS); feedBlock shouldBe null; leaveFeed(); screenOff()
        at("Mon 22:00"); open(YOUTUBE); openFeed(Feed.SHORTS)
        feedBlock?.reason shouldBe FeedBlockReason.BlockedTime
        feedBlock?.opensAgainAt shouldBe Time.at(today + 1, 7 * 60, zone)
    }
    story("20. Links from a reader: Firefox time counts on the reader") {
        rules(Rules(apps = mapOf(
            READER to AppRules(Group.Controlled, dailyLimitMin = 30),
            FIREFOX to AppRules(Group.Controlled, dailyLimitMin = 15),
        )))
        at("Mon 08:00"); open(READER); use(10)
        open(FIREFOX); use(10); open(READER); use(5)
        Usage.appMs(state, today, READER) shouldBe 25 * Time.MINUTE
        Usage.appMs(state, today, FIREFOX) shouldBe 0L
        Usage.opens(state, today, READER) shouldBe 1

        // You can't use Firefox to get past the reader's limit.
        open(FIREFOX); use(5); expectBlocked(READER, BlockReason.AppLimit)

        // Opened from the home screen, Firefox follows its own limit.
        home(); open(FIREFOX); expectOpen(FIREFOX); use(15); expectBlocked(FIREFOX, BlockReason.AppLimit)
    }

    story("21. File picker: it opens even when your daily total is used up") {
        rules(Rules(dailyTotalMin = 30, apps = mapOf(NOTES to AppRules(Group.Essential))))
        at("Mon 10:00"); open(YOUTUBE); use(30); expectBlocked(YOUTUBE, BlockReason.DailyTotal)
        home(); open(NOTES); use(1)
        open(PICKER); blocks shouldBe emptyList(); use(2); blocks shouldBe emptyList()
        open(NOTES); expectOpen(NOTES)
        Usage.appMs(state, today, NOTES) shouldBe 3 * Time.MINUTE
    }

    story("22. Two banks: using up your app overrides leaves your rule overrides") {
        rules(Rules(
            apps = mapOf(YOUTUBE to AppRules(Group.Controlled, dailyLimitMin = 0)),
            overrides = OverrideSettings(weeklyBudget = 1, ruleBudget = 2),
        ))
        at("Mon 19:00"); earn(OverrideTarget.App(YOUTUBE), 10)
        today().overridesLeft shouldBe 0
        today().ruleOverridesLeft shouldBe 2
        at("Mon 19:15"); open(YOUTUBE)
        expectBlocked(YOUTUBE, BlockReason.AppLimit).canOverride shouldBe false

        edit(Edit.SetApp(YOUTUBE, AppRules(Group.Controlled, dailyLimitMin = 30)))
        earn(OverrideTarget.Pending(state.pending.single().id), 1)
        state.rules.app(YOUTUBE).dailyLimitMin shouldBe 30
        today().ruleOverridesLeft shouldBe 1

        at("Mon 08:00", week = 1); home()
        (today().overridesLeft to today().ruleOverridesLeft) shouldBe (1 to 2)
    }

    story("23. New app grace: you fix a new app's rules without an override") {
        rules(Rules(apps = mapOf(YOUTUBE to AppRules(Group.Controlled, dailyLimitMin = 60))))
        at("Fri 19:00"); installed(NOTES)
        edit(Edit.SetApp(NOTES, AppRules(Group.Controlled, dailyLimitMin = 10)))
        at("Sat 18:00"); edit(Edit.SetApp(NOTES, AppRules(Group.Essential)))
        state.rules.effective(NOTES).group shouldBe Group.Essential
        state.pending shouldBe emptyList()

        // YouTube isn't new, so raising its limit still waits.
        edit(Edit.SetApp(YOUTUBE, AppRules(Group.Controlled, dailyLimitMin = 90)))
        state.rules.app(YOUTUBE).dailyLimitMin shouldBe 60

        // After 24 hours, Notes is like any other app.
        edit(Edit.SetApp(NOTES, AppRules(Group.Controlled, dailyLimitMin = 10)))
        at("Sat 19:00"); edit(Edit.SetApp(NOTES, AppRules(Group.Essential)))
        state.rules.effective(NOTES).group shouldBe Group.Controlled
    }

    story("24. Swiping a block away: the block comes back while the app is in front") {
        rules(Rules(apps = mapOf(YOUTUBE to AppRules(Group.Controlled, dailyLimitMin = 30))))
        at("Mon 19:00"); open(YOUTUBE); use(30); expectBlocked(YOUTUBE, BlockReason.AppLimit)
        repeat(5) { waitSeconds(1); look(YOUTUBE); expectBlocked(YOUTUBE, BlockReason.AppLimit) }
        Usage.appMs(state, today, YOUTUBE) shouldBe 30 * Time.MINUTE
        look(Story.LAUNCHER); blocks.shouldBeEmpty()
    }

    story("25. Typing past a limit: the keyboard doesn't stop the clock") {
        rules(Rules(apps = mapOf(REDDIT to AppRules(Group.Controlled, dailyLimitMin = 30))))
        at("Mon 19:00"); open(REDDIT); use(25)
        open(KEYBOARD); look(REDDIT); expectOpen(REDDIT); use(5)
        expectBlocked(REDDIT, BlockReason.AppLimit)
    }

    story("26. An essential planner: it always opens, and its time counts") {
        rules(Rules(
            dailyTotalMin = 60, breakReminderMin = 20,
            apps = mapOf(PLANNER to AppRules(Group.Essential), MAPS to AppRules(Group.NotCounted)),
        ))
        at("Mon 09:00"); open(PLANNER); use(40)
        effects.filterIsInstance<Effect.BreakReminder>().shouldBeEmpty()
        open(MAPS); use(30)
        today().usedMs shouldBe 40 * Time.MINUTE
        open(YOUTUBE); use(20); expectBlocked(YOUTUBE, BlockReason.DailyTotal)
        open(PLANNER); expectOpen(PLANNER); use(10); expectOpen(PLANNER)
        today().usedMs shouldBe 70 * Time.MINUTE
        Copy.over(today().overMs!!) shouldBe "10m over"
    }

    story("27. A home screen you installed: it works without any setup") {
        // ControlMe asks what each app does, not what you call it.
        val nova = AppFacts("com.example.launcher", jobs = setOf(SystemJob.Launcher))
        val tailscale = AppFacts("com.tailscale.ipn", jobs = setOf(SystemJob.Vpn))
        val firefox = AppFacts(FIREFOX, browser = true, jobs = setOf(SystemJob.Vpn))
        SystemApps.find(listOf(nova, tailscale, firefox, AppFacts(YOUTUBE, preinstalled = true))) shouldBe
            mapOf(nova.pkg to SystemJob.Launcher, tailscale.pkg to SystemJob.Vpn)

        rules(Rules(dailyTotalMin = 0, lockdown = Lockdown(enabled = true, window = TimeWindow(8 * 60, 20 * 60))))
        at("Mon 09:00"); home(); blocks.shouldBeEmpty(); use(30); blocks.shouldBeEmpty()
        today().usedMs shouldBe 0L
        open(YOUTUBE); expectBlocked(YOUTUBE, BlockReason.Lockdown)
    }

    story("28. An emergency: everything opens for a day, and it costs an override to get back") {
        rules(Rules(
            dailyTotalMin = 60, apps = mapOf(YOUTUBE to AppRules(Group.Controlled, dailyLimitMin = 30, breatherSec = 10)),
            lockdown = Lockdown(enabled = true),
        ))
        at("Mon 15:00"); open(YOUTUBE); breatherDone(YOUTUBE); open(YOUTUBE); use(30); expectBlocked(YOUTUBE, BlockReason.AppLimit)
        startEmergency(open = YOUTUBE)
        effects shouldContain Effect.Launch(YOUTUBE)
        open(YOUTUBE); expectOpen(YOUTUBE); use(60); expectOpen(YOUTUBE)
        page(Page.ControlMeSettings); effects.filterIsInstance<Effect.Guard>().size shouldBe 1
        at("Mon 23:00"); open(REDDIT); expectOpen(REDDIT); home()
        today().run {
            usedMs shouldBe 30 * Time.MINUTE
            apps.first { it.pkg == YOUTUBE }.emergencyMs shouldBe 60 * Time.MINUTE
            emergencyReady shouldBe false
        }

        // You can't start another one until you earn it back.
        at("Tue 15:31"); startEmergency()
        today().emergencyUntil shouldBe null
        earn(OverrideTarget.EmergencyRefill, 1)
        today().emergencyReady shouldBe true
        today().overridesLeft shouldBe 2
        startEmergency(); Copy.emergencyUntil(today().emergencyUntil!!, now, zone) shouldBe "Emergency until 3:31 PM on Wednesday"
        endEmergency(); today().emergencyUntil shouldBe null
    }

    story("29. Reddit's app and website share one limit") {
        rules(Rules(
            dailyTotalMin = 120,
            groups = mapOf("r" to AppGroup("Reddit", setOf(REDDIT, "site:reddit.com"), AppRules(Group.Controlled, dailyLimitMin = 30))),
        ))
        at("Mon 19:00"); open(REDDIT); use(20)
        home(); open(CHROME); visit("example.org"); expectOpen(CHROME); use(5)
        visit("old.reddit.com"); use(10)
        expectBlocked("site:reddit.com", BlockReason.GroupLimit)
        // Chrome stays open, and another website works.
        visit("example.org"); effects shouldBe listOf(Effect.AllowSite)
        // The app is blocked too, and your total counted every minute once.
        today().usedMs shouldBe 35 * Time.MINUTE
        home(); open(REDDIT); expectBlocked(REDDIT, BlockReason.GroupLimit)
    }

    story("30. A blocked category, with one website you allow") {
        rules(Rules(apps = mapOf(SiteCategory.Social.key to AppRules(Group.Banned))))
        at("Mon 09:00"); open(CHROME); visit("www.instagram.com", SiteCategory.Social)
        expectBlocked("site:instagram.com", BlockReason.Banned)
        visit("www.linkedin.com", SiteCategory.Social); expectBlocked("site:linkedin.com", BlockReason.Banned)

        // Allowing LinkedIn is looser, so it waits a day.
        edit(Edit.SetSiteExceptions(SiteCategory.Social, setOf("linkedin.com")))
        visit("www.linkedin.com", SiteCategory.Social); expectBlocked("site:linkedin.com", BlockReason.Banned)
        at("Tue 09:01"); open(CHROME); visit("www.linkedin.com", SiteCategory.Social); effects shouldBe listOf(Effect.AllowSite)
        visit("www.instagram.com", SiteCategory.Social); expectBlocked("site:instagram.com", BlockReason.Banned)
    }

    story("31. Changing the phone's clock") {
        rules(Rules(apps = mapOf(YOUTUBE to AppRules(Group.Controlled, dailyLimitMin = 30), REDDIT to AppRules(Group.Banned))))
        at("Mon 09:00"); edit(Edit.SetApp(REDDIT, AppRules()))
        at("Mon 12:00"); open(YOUTUBE); use(20)
        // An hour back: time still counts.
        moveClock(-60); use(10); expectBlocked(YOUTUBE, BlockReason.AppLimit)
        // 2 days ahead: no new day, and the change still waits.
        moveClock(2 * 24 * 60)
        open(YOUTUBE); expectBlocked(YOUTUBE, BlockReason.AppLimit)
        open(REDDIT); expectBlocked(REDDIT, BlockReason.Banned)
        // A zone where it's already Tuesday has to wait too.
        pickZone("Asia/Tokyo")
        open(YOUTUBE); expectBlocked(YOUTUBE, BlockReason.AppLimit)
        pickZone(zone.id)
        // A real new day.
        at("Tue 08:59"); open(YOUTUBE); expectOpen(YOUTUBE)
        open(REDDIT); expectBlocked(REDDIT, BlockReason.Banned)
        at("Tue 09:01"); open(REDDIT); expectOpen(REDDIT)
    }

    story("32. Changing the clock during sleep lockdown, or to get overrides back") {
        rules(Rules(
            lockdown = Lockdown(enabled = true, window = TimeWindow(22 * 60, 6 * 60)),
            apps = mapOf(YOUTUBE to AppRules(Group.Controlled, dailyLimitMin = 1)), overrides = OverrideSettings(weeklyBudget = 1),
        ))
        at("Mon 12:00"); open(YOUTUBE); use(1); earn(OverrideTarget.App(YOUTUBE), 5)
        Core.overridesLeft(state, env, now, Bank.Apps) shouldBe 0
        moveClock(7 * 24 * 60); use(10)
        earn(OverrideTarget.App(YOUTUBE), 5)
        effects.filterIsInstance<Effect.NoOverridesLeft>().size shouldBe 1
        at("Mon 23:00"); moveClock(10 * 60)
        open(YOUTUBE); expectBlocked(YOUTUBE, BlockReason.Lockdown)
    }

    story("33. Changing a rule twice while it waits") {
        fun limits(min: Int, wait: Int?) = AppRules(Group.Controlled, dailyLimitMin = min, breatherSec = wait)
        fun shown() = Waiting.planned(state).rules.app(YOUTUBE)
        rules(Rules(apps = mapOf(YOUTUBE to limits(60, null))))
        at("Mon 09:00"); edit(Edit.SetApp(YOUTUBE, limits(120, null)))
        shown() shouldBe limits(120, null)
        state.rules.app(YOUTUBE) shouldBe limits(60, null)
        at("Mon 12:00"); edit(Edit.SetApp(YOUTUBE, limits(120, 30)))
        shown() shouldBe limits(120, 30)
        state.rules.app(YOUTUBE) shouldBe limits(60, 30)
        val before = state
        at("Tue 09:00"); open(YOUTUBE); state.rules.app(YOUTUBE) shouldBe limits(120, 30)
        // The other ending: you cancel instead.
        state = before
        state = Core.step(env, before, Event.CancelPending(before.pending.single().id, now - 1)).state
        shown() shouldBe limits(60, 30)
    }
})


private val REASON = """
    I need to look up the train schedule because my phone calendar says the last train home leaves
    at midnight and I want to be sure it is still running tonight. My friend sent the link in a
    Reddit thread, and I can't find it anywhere else. Earlier today the transit agency posted that
    some late trains might be canceled for track work. If my train is canceled I need to book a
    ride now, before prices go up and before the drivers stop working in this area. I will open
    the thread, read the update, copy the times into my notes, and close the app right after.
    I am not going to scroll the front page. I set this lockdown to protect my sleep, and I still
    agree with that goal. This is a safety problem about getting home, not boredom. Tomorrow I
    will save important links somewhere outside Reddit, so this doesn't happen again. Thank you,
    past me, for making this hard; it made me stop and think first.
""".trimIndent()
