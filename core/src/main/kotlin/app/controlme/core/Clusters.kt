package app.controlme.core

/** The category an app's developer chose, from Android's app info. The shell maps Android's numbers to these. */
enum class AppCategory { Game, Audio, Video, Image, Social, News, Maps, Productivity, Accessibility }

/** An app on your phone that you can open from the home screen. */
data class InstalledApp(val pkg: String, val label: String, val category: AppCategory? = null)

/** Sorts your apps into suggested groups for the setup walkthrough. You can change everything after. */
object Clusters {
    /** A suggested group, with the rules it starts with. */
    data class Kind(val id: String, val name: String, val rules: AppRules, val defaultLimitMin: Int?)

    private fun limited(min: Int) = AppRules(group = Group.Controlled, dailyLimitMin = min, breatherSec = 10)

    private val essential = AppRules(group = Group.Essential)
    private val notCounted = AppRules(group = Group.NotCounted)

    val SOCIAL = Kind("social", Copy.GROUP_SOCIAL, limited(60), 60)
    val VIDEO = Kind("video", Copy.GROUP_VIDEO, limited(60), 60)
    val GAMES = Kind("games", Copy.GROUP_GAMES, limited(30), 30)
    val NEWS = Kind("news", Copy.GROUP_NEWS, limited(30), 30)
    val SHOPPING = Kind("shopping", Copy.GROUP_SHOPPING, limited(20), 20)
    val FOOD = Kind("food", Copy.GROUP_FOOD, AppRules(), null)
    val MESSAGES = Kind("messages", Copy.GROUP_MESSAGES, essential, null)
    val MAPS = Kind("maps", Copy.GROUP_MAPS, essential, null)
    val TRANSIT = Kind("transit", Copy.GROUP_TRANSIT, essential, null)
    val RIDES = Kind("rides", Copy.GROUP_RIDES, essential, null)
    val MONEY = Kind("money", Copy.GROUP_MONEY, essential, null)
    val MUSIC = Kind("music", Copy.GROUP_MUSIC, notCounted, null)
    val PHOTOS = Kind("photos", Copy.GROUP_PHOTOS, notCounted, null)
    val HEALTH = Kind("health", Copy.GROUP_HEALTH, notCounted, null)
    val EMAIL = Kind("email", Copy.GROUP_EMAIL, AppRules(), null)
    val MEETINGS = Kind("meetings", Copy.GROUP_MEETINGS, AppRules(), null)
    val TASKS = Kind("tasks", Copy.GROUP_TASKS, AppRules(), null)

    /** In the order the walkthrough shows them. */
    val KINDS = listOf(
        SOCIAL, VIDEO, GAMES, NEWS, SHOPPING, FOOD,
        MESSAGES, MAPS, TRANSIT, RIDES, MONEY,
        MUSIC, PHOTOS, HEALTH, EMAIL, MEETINGS, TASKS,
    )

    /** Well-known apps, by group. Many apps don't set a category, so this list comes first. Each app is listed once. */
    val KNOWN_LISTS: List<Pair<Kind, List<String>>> = listOf(
        SOCIAL to listOf("com.instagram.android", "com.facebook.katana", "com.facebook.lite", "com.twitter.android",
            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.snapchat.android", "com.reddit.frontpage",
            "com.pinterest", "com.linkedin.android", "com.tumblr", "com.bereal.ft", "com.instagram.barcelona",
            "xyz.blueskyweb.app", "org.joinmastodon.android", "com.discord", "com.tinder", "com.bumble.app", "co.hinge.app"),
        VIDEO to listOf("com.google.android.youtube", "com.netflix.mediaclient", "com.disney.disneyplus", "com.hulu.plus",
            "com.amazon.avod.thirdpartyclient", "tv.twitch.android.app", "com.wbd.stream", "com.hbo.hbonow",
            "com.plexapp.android", "com.crunchyroll.crunchyroid", "com.google.android.apps.youtube.kids",
            "com.peacocktv.peacockandroid", "com.cbs.app", "com.vimeo.android.videoapp"),
        NEWS to listOf("com.google.android.apps.magazines", "flipboard.app", "com.nytimes.android", "com.cnn.mobile.android.phone",
            "com.medium.reader", "bbc.mobile.news.ww", "com.substack.app", "com.quora.android"),
        SHOPPING to listOf("com.amazon.mShop.android.shopping", "com.ebay.mobile", "com.etsy.android", "com.einnovation.temu",
            "com.contextlogic.wish", "com.zzkko", "com.walmart.android", "com.target.ui", "com.alibaba.aliexpresshd"),
        FOOD to listOf("com.dd.doordash", "com.ubercab.eats", "com.grubhub.android", "com.instacart.client",
            "com.deliveroo.orderapp", "com.global.foodpanda.android", "com.starbucks.mobilecard", "com.mcdonalds.app"),
        MESSAGES to listOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
            "com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.facebook.orca",
            "com.google.android.dialer", "com.samsung.android.dialer", "com.android.dialer", "com.google.android.apps.tachyon"),
        MAPS to listOf("com.google.android.apps.maps", "com.waze", "com.here.app.maps", "net.osmand", "app.organicmaps"),
        TRANSIT to listOf("com.citymapper.app.release", "com.thetransitapp.droid", "com.tranzmate", "de.hafas.android.db",
            "com.thetrainline", "com.eg.android.AlipayGphone.transit"),
        RIDES to listOf("com.ubercab", "me.lyft.android", "ee.mtakso.client", "com.grabtaxi.passenger", "com.bird", "com.limebike"),
        MONEY to listOf("com.paypal.android.p2pmobile", "com.venmo", "com.squareup.cash", "com.chase.sig.android",
            "com.infonow.bofa", "com.wf.wellsfargomobile", "com.revolut.revolut", "co.uk.getmondo",
            "com.google.android.apps.walletnfcrel", "com.samsung.android.spay"),
        MUSIC to listOf("com.spotify.music", "com.google.android.apps.youtube.music", "com.pandora.android",
            "com.soundcloud.android", "com.amazon.mp3", "com.apple.android.music", "au.com.shiftyjelly.pocketcasts",
            "com.audible.application", "fm.castbox.audiobook.radio.podcast"),
        PHOTOS to listOf("com.google.android.apps.photos", "com.google.android.GoogleCamera", "com.android.camera",
            "com.android.camera2", "com.sec.android.app.camera", "com.sec.android.gallery3d", "com.adobe.lrmobile"),
        HEALTH to listOf("com.strava", "com.fitbit.FitbitMobile", "com.google.android.apps.fitness",
            "com.sec.android.app.shealth", "com.myfitnesspal.android", "com.nike.plusgps", "com.calm.android",
            "com.getsomeheadspace.android"),
        EMAIL to listOf("com.google.android.gm", "com.microsoft.office.outlook", "ch.protonmail.android",
            "com.yahoo.mobile.client.android.mail", "com.samsung.android.email.provider", "com.fastmail.app"),
        MEETINGS to listOf("com.Slack", "com.microsoft.teams", "us.zoom.videomeetings", "com.cisco.webex.meetings"),
        TASKS to listOf("com.google.android.apps.docs", "com.google.android.apps.docs.editors.docs",
            "com.google.android.apps.docs.editors.sheets", "com.google.android.calendar", "com.samsung.android.calendar",
            "notion.id", "com.todoist", "com.ticktick.task", "com.google.android.keep", "com.dropbox.android",
            "com.microsoft.office.word", "com.microsoft.office.excel", "md.obsidian"),
    )

    val KNOWN: Map<String, Kind> = KNOWN_LISTS.flatMap { (kind, pkgs) -> pkgs.map { it to kind } }.toMap()

    private fun fromCategory(c: AppCategory?): Kind? = when (c) {
        AppCategory.Game -> GAMES
        AppCategory.Audio -> MUSIC
        AppCategory.Video -> VIDEO
        AppCategory.Social -> SOCIAL
        AppCategory.News -> NEWS
        AppCategory.Maps -> MAPS
        AppCategory.Image -> PHOTOS
        AppCategory.Productivity -> TASKS
        AppCategory.Accessibility, null -> null
    }

    /** The suggested group for one app, or null to leave it out of every group. */
    fun kindOf(app: InstalledApp): Kind? =
        KNOWN[app.pkg] ?: fromCategory(app.category) ?: if (Regex("(^|[.])games?([.]|$)").containsMatchIn(app.pkg)) GAMES else null

    /** A limit a bit under what you use now: 80% of your daily average, rounded down to 5 minutes, at least 15m. */
    fun suggestedLimit(avgMsPerDay: Long?, fallback: Int): Int {
        if (avgMsPerDay == null || avgMsPerDay <= 0) return fallback
        val min = (avgMsPerDay / Time.MINUTE * 8 / 10).toInt()
        return maxOf(15, min / 5 * 5)
    }

    /**
     * Suggested groups for your apps. Groups with no apps are left out.
     * [avgMsPerDay] is your average daily use per app, if you allowed usage access. It sets the starting limits.
     */
    fun suggest(apps: List<InstalledApp>, avgMsPerDay: Map<String, Long> = emptyMap()): Map<String, AppGroup> {
        val byKind = apps.distinctBy { it.pkg }.groupBy { kindOf(it) }
        return buildMap {
            for (kind in KINDS) {
                val members = byKind[kind].orEmpty().map { it.pkg }.toSet()
                if (members.isEmpty()) continue
                val rules = kind.defaultLimitMin?.let { d ->
                    val avg = if (avgMsPerDay.isEmpty()) null else members.sumOf { avgMsPerDay[it] ?: 0L }
                    kind.rules.copy(dailyLimitMin = suggestedLimit(avg, d))
                } ?: kind.rules
                put(kind.id, AppGroup(kind.name, members, rules, GroupMode.Shared))
            }
        }
    }

    /** Average daily use of a group's apps. */
    fun groupAvgMs(group: AppGroup, avgMsPerDay: Map<String, Long>): Long = group.apps.sumOf { avgMsPerDay[it] ?: 0L }

    /** A new id for a group you add, not used by [existing]. */
    fun newId(existing: Set<String>): String = generateSequence(1) { it + 1 }.map { "custom$it" }.first { it !in existing }
}
