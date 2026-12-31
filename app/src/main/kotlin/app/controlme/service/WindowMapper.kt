package app.controlme.service

import android.view.accessibility.AccessibilityEvent

/** Turns what Accessibility reports into "this app is in front". Kept small so tests can cover it. */
object WindowMapper {
    /** Windows that sit on top of apps without replacing them: the notification shade, keyboards, toasts. */
    val overlays = setOf("com.android.systemui")

    /** An app's window. [active] is true for the one you're using. */
    data class AppWindow(val pkg: String, val active: Boolean)

    /** ControlMe's own screens. Its other windows, like the shield and the feed timer, sit on top of the app you're using. */
    private const val OWN_SCREENS = "app.controlme.ui."

    /** [self] is ControlMe's own package. */
    fun foreground(eventType: Int, pkg: String?, className: String?, keyboards: Set<String>, self: String): String? {
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return null
        if (pkg.isNullOrEmpty()) return null
        // Showing a cover isn't leaving the app under it. If it were, the cover would go away and come back forever.
        if (pkg == self && className?.startsWith(OWN_SCREENS) != true) return null
        // On some phones the recent apps screen is part of system UI. It does replace the app.
        if (pkg in overlays && className?.contains("Recents") == true) return pkg
        if (pkg in overlays || pkg in keyboards) return null
        if (className != null && (className.startsWith("android.widget.Toast") || className == "android.inputmethodservice.SoftInputWindow")) return null
        return pkg
    }

    /** The app in front, from the app windows on screen, top one first. Null if there's no telling. */
    fun front(windows: List<AppWindow>, keyboards: Set<String>): String? {
        val apps = windows.filter { it.pkg !in keyboards }
        // System UI only counts when it's alone, like the recent apps screen on some phones.
        val real = apps.filter { it.pkg !in overlays }.ifEmpty { apps }
        return (real.firstOrNull { it.active } ?: real.firstOrNull())?.pkg
    }
}
