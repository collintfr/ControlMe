package app.controlme.core

/**
 * Spots guarded screens from what's on screen. Phone makers word their Settings screens
 * differently, so all patterns live here, in one table.
 */
object GuardPatterns {
    val settingsPackages = setOf(
        "com.android.settings",
        "com.samsung.android.settings",
        "com.miui.securitycenter",
        "com.coloros.safecenter",
        "com.oneplus.security",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
    )
    val installerPackages = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
    )
    val storePackages = setOf("com.android.vending")

    /** Words on a Settings page that could turn ControlMe off. */
    val dangerWords = listOf(
        "force stop", "uninstall", "disable", "turn off",
        "accessibility", "use controlme", "device admin", "deactivate",
        "clear storage", "clear data", "battery", "usage access", "permissions",
    )

    /**
     * The [dangerWords] that are also titles of lists of apps, like the Accessibility page. A list with a new app
     * on it stays open, so you can give that app its permissions. ControlMe's own page is still guarded.
     */
    val listWords = setOf("accessibility", "device admin", "battery", "usage access", "permissions")

    /**
     * Returns the guarded page, if any. [texts] are the visible texts on the window. [appName] is "ControlMe".
     * [bannedLabels] maps the names of banned apps to their packages.
     * [newLabels] are the names of apps in their new app grace period.
     */
    fun classify(windowPkg: String, texts: List<String>, appName: String, bannedLabels: Map<String, String>, newLabels: Set<String> = emptySet()): Page? {
        val lower = texts.map { it.lowercase() }
        val mentionsUs = lower.any { appName.lowercase() in it }
        val danger = dangerWords.filter { w -> lower.any { w in it } }
        val listWithNewApp = newLabels.any { it.lowercase() in lower } && danger.all { it in listWords }
        if (windowPkg in settingsPackages && mentionsUs && danger.isNotEmpty() && !listWithNewApp) {
            return Page.ControlMeSettings
        }
        if (windowPkg in installerPackages && mentionsUs && lower.any { "uninstall" in it }) {
            return Page.ControlMeSettings
        }
        if (windowPkg in storePackages) {
            val hasInstall = lower.any { it == "install" || it == "update" || it == "open" }
            if (hasInstall) {
                for ((label, pkg) in bannedLabels) {
                    if (lower.any { it == label.lowercase() }) return Page.StoreListing(pkg)
                }
            }
        }
        return null
    }
}
