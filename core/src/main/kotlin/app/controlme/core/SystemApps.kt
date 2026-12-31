package app.controlme.core

/** What Android says about an app. The shell gathers these; [SystemApps] decides what they mean. */
data class AppFacts(
    val pkg: String,
    /** It came with the phone. */
    val preinstalled: Boolean = false,
    /** It has a home screen icon. */
    val hasIcon: Boolean = true,
    /** It opens links to any website. */
    val browser: Boolean = false,
    val category: AppCategory? = null,
    /** The jobs it does for the phone now. */
    val jobs: Set<SystemJob> = emptySet(),
)

/** Why an app is a system app. The first one that fits is the reason ControlMe shows. */
enum class SystemJob {
    /** A home screen, including one you installed. */
    Launcher,
    /** A keyboard you turned on. */
    Keyboard,
    Phone,
    Emergency,
    /** Android's own Settings, permission, and install screens. */
    Settings,
    /** Sets alarms, and came with the phone. */
    Clock,
    /** An Accessibility service you turned on. */
    Accessibility,
    /** A VPN, like Tailscale or Proton VPN. */
    Vpn,
    /** Your live wallpaper. */
    Wallpaper,
    /** Came with the phone and has no icon, so you never open it yourself. */
    Background,
}

/**
 * Finds the apps your phone needs to work. ControlMe never blocks or counts them, and you can't set rules for them.
 * You don't choose them, so you can't use the list to get around your rules.
 */
object SystemApps {
    private val neverKinds = setOf(Clusters.SOCIAL, Clusters.VIDEO, Clusters.GAMES, Clusters.NEWS, Clusters.SHOPPING)
    private val neverCategories = setOf(AppCategory.Game, AppCategory.Social, AppCategory.Video, AppCategory.News)

    /** Browsers and apps people use for fun always follow your rules, whatever else they do. */
    private fun neverSystem(a: AppFacts) =
        a.browser || Clusters.KNOWN[a.pkg] in neverKinds || a.category in neverCategories || Feed.of(a.pkg) != null

    /** Why [a] is a system app, or null if it's an app you can set rules for. */
    fun why(a: AppFacts): SystemJob? = when {
        neverSystem(a) -> null
        a.preinstalled && !a.hasIcon -> (a.jobs + SystemJob.Background).min()
        else -> a.jobs.filter { it != SystemJob.Clock || a.preinstalled }.minOrNull()
    }

    fun find(apps: List<AppFacts>): Map<String, SystemJob> = buildMap { for (a in apps) why(a)?.let { put(a.pkg, it) } }

    /**
     * System apps that only show up on top of what you're doing, like a share menu. Their time counts on the app under them.
     * A home screen, a phone call, or a [screenSaver] means you've left the app.
     */
    fun helpers(found: Map<String, SystemJob>, screenSavers: Set<String> = emptySet()): Set<String> =
        found.filterValues { it == SystemJob.Background || it == SystemJob.Keyboard }.keys - screenSavers
}
