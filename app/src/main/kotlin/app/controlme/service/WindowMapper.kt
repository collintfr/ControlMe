package app.controlme.service

import android.view.accessibility.AccessibilityEvent

/** Turns Accessibility window events into "this app is now in front". Kept small so tests can cover it. */
object WindowMapper {
    /** Windows that sit on top of apps without replacing them: the notification shade, keyboards, toasts. */
    val overlays = setOf("com.android.systemui")

    fun foreground(eventType: Int, pkg: String?, className: String?, keyboards: Set<String>): String? {
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return null
        if (pkg.isNullOrEmpty()) return null
        // On some phones the recent apps screen is part of system UI. It does replace the app.
        if (pkg in overlays && className?.contains("Recents") == true) return pkg
        if (pkg in overlays || pkg in keyboards) return null
        if (className != null && (className.startsWith("android.widget.Toast") || className == "android.inputmethodservice.SoftInputWindow")) return null
        return pkg
    }
}
