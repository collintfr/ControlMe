package app.controlme.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import app.controlme.core.Env
import app.controlme.core.GuardPatterns
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

data class AppInfo(val pkg: String, val label: String)

/** Reads app names and icons from Android, and works out which apps are always allowed. */
class AppCatalog(private val context: Context) {
    private val pm: PackageManager = context.packageManager
    private val labels = ConcurrentHashMap<String, String>()

    fun launchable(): List<AppInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .map { AppInfo(it, label(it)) }
            .sortedBy { it.label.lowercase() }
    }

    fun label(pkg: String): String = labels.getOrPut(pkg) {
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    }

    fun icon(pkg: String): Drawable? = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()

    fun installed(pkg: String): Boolean = runCatching { pm.getApplicationInfo(pkg, 0); true }.getOrDefault(false)

    fun forget(pkg: String) { labels.remove(pkg) }

    /** Apps that are never blocked or counted: launchers, system UI, the phone app, keyboards, and Android itself. */
    fun alwaysAllowed(): Set<String> {
        val home = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }
        val dialer = runCatching { context.getSystemService(TelecomManager::class.java).defaultDialerPackage }.getOrNull()
        val imes = runCatching {
            context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }
        }.getOrDefault(emptyList())
        return (home + imes + listOfNotNull(dialer) + SYSTEM + GuardPatterns.settingsPackages + GuardPatterns.installerPackages).toSet()
    }

    fun env(): Env = Env(ZoneId.systemDefault(), context.packageName, alwaysAllowed())

    companion object {
        val SYSTEM = listOf(
            "android", "com.android.systemui", "com.android.phone", "com.android.server.telecom",
            "com.android.emergency", "com.google.android.apps.safetyhub", "com.android.incallui",
        )
    }
}
