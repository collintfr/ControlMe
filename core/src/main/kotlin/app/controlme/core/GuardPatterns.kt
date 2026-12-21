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
     * Returns the guarded page, if any. [texts] are the visible texts on the window. [appName] is "ControlMe".
     * [bannedLabels] maps the names of banned apps to their packages.
     */
    fun classify(windowPkg: String, texts: List<String>, appName: String, bannedLabels: Map<String, String>): Page? {
        val lower = texts.map { it.lowercase() }
        val mentionsUs = lower.any { appName.lowercase() in it }
        if (windowPkg in settingsPackages && mentionsUs && lower.any { t -> dangerWords.any { it in t } }) {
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
