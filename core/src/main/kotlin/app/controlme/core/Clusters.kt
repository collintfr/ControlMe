package app.controlme.core

/** The category an app's developer chose, from Android's app info. The shell maps Android's numbers to these. */
enum class AppCategory { Game, Audio, Video, Image, Social, News, Maps, Productivity, Accessibility }

/**
 * What an app can do, read from Android by the shell. Each one is a clue about which group the app belongs in.
 */
enum class AppSignal {
    /** Plays music or audio in the background for other apps and cars to control. */
    PlaysMedia,
    /** Gives directions in Android Auto. */
    CarNavigation,
    /** Places phone calls or is a dialer. */
    Calls,
    /** Sends text messages. */
    Texts,
    /** Pays with tap-to-pay. */
    TapToPay,
    /** Opens map links. */
    OpensMapLinks,
    /** Opens email links. */
    OpensEmailLinks,
    /** Takes photos for other apps. */
    TakesPhotos,
    /** Opens photos. Many apps do, so this is a weak clue. */
    OpensPhotos,
    /** Opens videos. Many apps do, so this is a weak clue. */
    OpensVideos,
    /** Opens any web link, like a browser. */
    Browser,
    /** Reads or writes health data. */
    HealthData,
    /** Built with a game engine. */
    GameEngine,
    /** Sets alarms. */
    Alarm,
    /** Adds calendar events. */
    Calendar,
    /** Came with the phone. */
    SystemApp,
}

/** An app on your phone that you can open from the home screen. */
data class InstalledApp(
    val pkg: String,
    val label: String,
    val category: AppCategory? = null,
    val signals: Set<AppSignal> = emptySet(),
)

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
    val BROWSERS = Kind("browsers", Copy.GROUP_BROWSERS, AppRules(group = Group.Controlled, breatherSec = 10), null)
    val TOOLS = Kind("tools", Copy.GROUP_TOOLS, essential, null)

    /** In the order the walkthrough shows them. */
    val KINDS = listOf(
        SOCIAL, VIDEO, GAMES, NEWS, SHOPPING, FOOD,
        MESSAGES, MAPS, TRANSIT, RIDES, MONEY,
        MUSIC, PHOTOS, HEALTH, EMAIL, MEETINGS, TASKS, BROWSERS, TOOLS,
    )

    /** Well-known apps, by group. Many apps don't set a category, so this list comes first. Each app is listed once. */
    val KNOWN_LISTS: List<Pair<Kind, List<String>>> = listOf(
        SOCIAL to listOf("com.instagram.android", "com.facebook.katana", "com.facebook.lite", "com.twitter.android",
            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.snapchat.android", "com.reddit.frontpage",
            "com.pinterest", "com.linkedin.android", "com.tumblr", "com.bereal.ft", "com.instagram.barcelona",
            "xyz.blueskyweb.app", "org.joinmastodon.android", "com.discord", "com.tinder", "com.bumble.app", "co.hinge.app"),
        VIDEO to listOf("com.google.android.youtube", "com.google.android.videos", "com.google.android.apps.youtube.unplugged", "com.netflix.mediaclient", "com.disney.disneyplus", "com.hulu.plus",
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
            "com.microsoft.office.word", "com.microsoft.office.excel", "md.obsidian", "com.google.android.apps.docs.editors.slides",
            "com.microsoft.office.onenote", "com.evernote", "com.microsoft.todos", "com.adobe.reader"),
        BROWSERS to listOf("com.android.chrome", "org.mozilla.firefox", "com.brave.browser", "com.sec.android.app.sbrowser",
            "com.microsoft.emmx", "com.duckduckgo.mobile.android", "com.opera.browser", "com.vivaldi.browser",
            "com.google.android.googlequicksearchbox", "com.openai.chatgpt", "com.anthropic.claude",
            "com.google.android.apps.bard", "ai.perplexity.app.android", "com.microsoft.copilot"),
        TOOLS to listOf("com.google.android.deskclock", "com.sec.android.app.clockpackage", "com.android.deskclock",
            "com.google.android.calculator", "com.sec.android.app.popupcalculator", "com.android.calculator2",
            "com.google.android.contacts", "com.samsung.android.app.contacts", "com.android.contacts",
            "com.google.android.apps.nbu.files", "com.sec.android.app.myfiles", "com.android.documentsui",
            "com.google.android.apps.authenticator2", "com.azure.authenticator", "com.x8bit.bitwarden",
            "com.onepassword.android", "com.google.android.apps.recorder", "com.sec.android.app.voicenote",
            "com.weather.Weather", "com.samsung.android.weather", "com.google.android.apps.translate"),
    )

    val KNOWN: Map<String, Kind> = KNOWN_LISTS.flatMap { (kind, pkgs) -> pkgs.map { it to kind } }.toMap()

    // How ControlMe guesses a group for an app it doesn't know.
    // Each clue adds points to one group. The app goes to the group with the most points,
    // but only if it has at least MIN_SCORE and beats every other group. Otherwise it stays out of every group.

    const val MIN_SCORE = 2

    private val SIGNALS: Map<AppSignal, Pair<Kind, Int>> = mapOf(
        AppSignal.PlaysMedia to (MUSIC to 3),
        AppSignal.CarNavigation to (MAPS to 3),
        AppSignal.Calls to (MESSAGES to 3),
        AppSignal.Texts to (MESSAGES to 3),
        AppSignal.TapToPay to (MONEY to 4),
        AppSignal.OpensMapLinks to (MAPS to 2),
        AppSignal.OpensEmailLinks to (EMAIL to 3),
        AppSignal.TakesPhotos to (PHOTOS to 3),
        AppSignal.OpensPhotos to (PHOTOS to 1),
        AppSignal.OpensVideos to (VIDEO to 1),
        AppSignal.Browser to (BROWSERS to 4),
        AppSignal.HealthData to (HEALTH to 3),
        AppSignal.GameEngine to (GAMES to 4),
        AppSignal.Alarm to (TOOLS to 3),
        AppSignal.Calendar to (TASKS to 2),
        AppSignal.SystemApp to (TOOLS to 1),
    )

    /** The developer's category. Developers often pick a loose one, so it counts less than what the app can do. */
    private val CATEGORIES: Map<AppCategory, Pair<Kind, Int>> = mapOf(
        AppCategory.Game to (GAMES to 2),
        AppCategory.Audio to (MUSIC to 2),
        AppCategory.Video to (VIDEO to 2),
        AppCategory.Social to (SOCIAL to 2),
        AppCategory.News to (NEWS to 2),
        AppCategory.Maps to (MAPS to 2),
        AppCategory.Image to (PHOTOS to 1),
        AppCategory.Productivity to (TASKS to 1),
    )

    /** Words in an app's name or package name. Each group counts once for the name and once for the package. */
    val WORDS: Map<Kind, Set<String>> = mapOf(
        SOCIAL to setOf("social", "dating", "forum", "community", "friends"),
        VIDEO to setOf("tv", "video", "videos", "movie", "movies", "stream", "streaming", "anime", "films", "shorts"),
        GAMES to setOf("game", "games", "gaming", "puzzle", "solitaire", "casino", "poker", "chess", "arcade", "rpg",
            "slots", "sudoku", "mahjong", "crossword", "trivia"),
        NEWS to setOf("news", "reader", "reading", "books", "ebooks", "kindle", "magazine", "magazines", "comics", "manga", "rss"),
        SHOPPING to setOf("shop", "shopping", "store", "deals", "coupons", "marketplace", "mall", "outlet", "retail"),
        FOOD to setOf("food", "eats", "delivery", "pizza", "restaurant", "restaurants", "recipes", "grocery", "groceries", "coffee"),
        MESSAGES to setOf("messages", "messenger", "messaging", "sms", "chat", "dialer", "phone", "calls", "voip"),
        MAPS to setOf("maps", "map", "navigation", "navigator", "gps", "compass"),
        TRANSIT to setOf("transit", "metro", "subway", "bus", "buses", "train", "trains", "rail", "railway", "tram",
            "transport", "transportation", "commute"),
        RIDES to setOf("taxi", "cab", "cabs", "rides", "ride", "scooter", "scooters", "bikeshare", "carshare"),
        MONEY to setOf("bank", "banking", "pay", "payments", "wallet", "finance", "money", "credit", "invest",
            "investing", "crypto", "trading", "budget", "cash"),
        MUSIC to setOf("music", "radio", "podcast", "podcasts", "audio", "audiobooks", "fm", "songs"),
        PHOTOS to setOf("camera", "photo", "photos", "gallery", "pictures"),
        HEALTH to setOf("health", "fitness", "fit", "workout", "workouts", "running", "yoga", "meditation", "meditate",
            "sleep", "steps", "diet", "calories"),
        EMAIL to setOf("mail", "email", "inbox"),
        MEETINGS to setOf("meet", "meeting", "meetings", "conference", "webinar"),
        TASKS to setOf("calendar", "notes", "note", "docs", "office", "todo", "tasks", "planner", "drive", "pdf",
            "sheets", "spreadsheet"),
        BROWSERS to setOf("browser", "internet", "web", "search", "ai", "assistant", "gpt", "chatgpt"),
        TOOLS to setOf("clock", "alarm", "calculator", "files", "contacts", "weather", "flashlight", "recorder",
            "authenticator", "password", "passwords", "vpn", "translate", "scanner"),
    )

    private fun words(text: String): Set<String> =
        text.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()

    /** Points for each group, from every clue ControlMe has about [app]. */
    fun scores(app: InstalledApp): Map<Kind, Int> {
        val out = mutableMapOf<Kind, Int>()
        fun add(k: Kind, n: Int) { out[k] = (out[k] ?: 0) + n }
        app.signals.forEach { sig -> SIGNALS[sig]?.let { (k, n) -> add(k, n) } }
        app.category?.let { c -> CATEGORIES[c]?.let { (k, n) -> add(k, n) } }
        // Skip the first part of the package name, like "com" or "org".
        val pkgWords = words(app.pkg.substringAfter('.'))
        val nameWords = words(app.label)
        for ((k, ws) in WORDS) {
            if (nameWords.any { it in ws }) add(k, 2)
            if (pkgWords.any { it in ws }) add(k, 2)
        }
        return out
    }

    /** The suggested group for one app, or null to leave it out of every group. Known apps always win. */
    fun kindOf(app: InstalledApp): Kind? {
        KNOWN[app.pkg]?.let { return it }
        val ranked = scores(app).entries.sortedByDescending { it.value }
        val best = ranked.firstOrNull() ?: return null
        val second = ranked.getOrNull(1)?.value ?: 0
        return if (best.value >= MIN_SCORE && best.value > second) best.key else null
    }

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
