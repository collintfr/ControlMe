package app.controlme.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import app.controlme.core.AppCategory
import app.controlme.core.AppSignal
import app.controlme.core.Env
import app.controlme.core.InstalledApp
import app.controlme.core.GuardPatterns
import app.controlme.core.Helpers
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

    /** Launchable apps with the category their developer chose, for group suggestions. */
    fun installedApps(): List<InstalledApp> {
        val handlers = signalHandlers()
        return launchable().map { a ->
            val info = runCatching { pm.getApplicationInfo(a.pkg, 0) }.getOrNull()
            val signals = handlers.filterValues { a.pkg in it }.keys.toMutableSet()
            if (info != null) {
                if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0) signals += AppSignal.SystemApp
                if (usesGameEngine(info)) signals += AppSignal.GameEngine
            }
            if (readsHealthData(a.pkg)) signals += AppSignal.HealthData
            InstalledApp(a.pkg, a.label, category(info?.category ?: ApplicationInfo.CATEGORY_UNDEFINED), signals)
        }
    }

    /** For each clue, the apps that can do it. Each question asks Android once, for every app at the same time. */
    private fun signalHandlers(): Map<AppSignal, Set<String>> {
        fun svcs(i: Intent) = runCatching { pm.queryIntentServices(i, PackageManager.MATCH_ALL).map { it.serviceInfo.packageName }.toSet() }
            .getOrDefault(emptySet())
        val content = Uri.parse("content://media/external/file/1")
        return mapOf(
            AppSignal.PlaysMedia to svcs(Intent("android.media.browse.MediaBrowserService")),
            AppSignal.CarNavigation to svcs(Intent("androidx.car.app.CarAppService").addCategory("androidx.car.app.category.NAVIGATION")),
            AppSignal.Calls to acts(Intent(Intent.ACTION_DIAL, Uri.parse("tel:5550100"))) + svcs(Intent("android.telecom.InCallService")),
            AppSignal.Texts to acts(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:5550100"))),
            AppSignal.TapToPay to svcs(Intent("android.nfc.cardemulation.action.HOST_APDU_SERVICE")),
            AppSignal.OpensMapLinks to acts(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=library"))),
            AppSignal.OpensEmailLinks to acts(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:someone@example.com"))),
            AppSignal.TakesPhotos to acts(Intent(MediaStore.ACTION_IMAGE_CAPTURE)),
            AppSignal.OpensPhotos to acts(Intent(Intent.ACTION_VIEW).setDataAndType(content, "image/*")),
            AppSignal.OpensVideos to acts(Intent(Intent.ACTION_VIEW).setDataAndType(content, "video/*")),
            AppSignal.Browser to browsers(),
            AppSignal.Alarm to acts(Intent(AlarmClock.ACTION_SET_ALARM)),
            AppSignal.Calendar to acts(Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)),
        )
    }

    private fun readsHealthData(pkg: String): Boolean = runCatching {
        pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
            .any { it.startsWith("android.permission.health.") }
    }.getOrDefault(false)

    /** True if the app's files include a game engine, like Unity, Unreal, Godot, or Cocos. */
    private fun usesGameEngine(info: ApplicationInfo): Boolean = runCatching {
        val apks = listOfNotNull(info.sourceDir) + info.splitSourceDirs.orEmpty()
        apks.any { path ->
            java.util.zip.ZipFile(path).use { zip ->
                zip.entries().asSequence().any { e -> GAME_ENGINE_FILES.any { e.name.endsWith(it) } }
            }
        }
    }.getOrDefault(false)



    private fun category(c: Int): AppCategory? = when (c) {
        ApplicationInfo.CATEGORY_GAME -> AppCategory.Game
        ApplicationInfo.CATEGORY_AUDIO -> AppCategory.Audio
        ApplicationInfo.CATEGORY_VIDEO -> AppCategory.Video
        ApplicationInfo.CATEGORY_IMAGE -> AppCategory.Image
        ApplicationInfo.CATEGORY_SOCIAL -> AppCategory.Social
        ApplicationInfo.CATEGORY_NEWS -> AppCategory.News
        ApplicationInfo.CATEGORY_MAPS -> AppCategory.Maps
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> AppCategory.Productivity
        ApplicationInfo.CATEGORY_ACCESSIBILITY -> AppCategory.Accessibility
        else -> null
    }

    fun label(pkg: String): String = labels.getOrPut(pkg) {
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    }

    fun icon(pkg: String): Drawable? = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()

    fun installed(pkg: String): Boolean = runCatching { pm.getApplicationInfo(pkg, 0); true }.getOrDefault(false)

    fun forget(pkg: String) { labels.remove(pkg) }

    private fun acts(i: Intent): Set<String> =
        runCatching { pm.queryIntentActivities(i, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.toSet() }.getOrDefault(emptySet())

    private fun isSystem(pkg: String): Boolean =
        runCatching { pm.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(false)

    /** This phone's file and photo pickers, plus Android's other screens that apps open. */
    private fun systemScreens(): Set<String> {
        val pickers = acts(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")) +
            acts(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
        return Helpers.systemScreens + pickers.filter(::isSystem)
    }

    /** Apps whose time counts on the app that opened them. */
    private fun helpers(): Set<String> =
        browsers() + systemScreens() + Helpers.fileApps + GuardPatterns.settingsPackages + GuardPatterns.installerPackages

    /** Only browsers open a link to any website. Other apps only open links to their own sites. */
    private fun browsers(): Set<String> =
        acts(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE))

    /** Apps that are never blocked or counted by themselves: launchers, system UI, the phone app, keyboards, pickers, and Android itself. */
    fun alwaysAllowed(): Set<String> {
        val home = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }
        val dialer = runCatching { context.getSystemService(TelecomManager::class.java).defaultDialerPackage }.getOrNull()
        val imes = runCatching {
            context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }
        }.getOrDefault(emptyList())
        return (home + imes + listOfNotNull(dialer) + SYSTEM + GuardPatterns.settingsPackages + GuardPatterns.installerPackages + systemScreens()).toSet()
    }

    fun env(): Env = Env(ZoneId.systemDefault(), context.packageName, alwaysAllowed(), helpers())

    companion object {
        val GAME_ENGINE_FILES = listOf(
            "/libunity.so", "/libil2cpp.so", "/libUE4.so", "/libUnreal.so", "/libgodot_android.so",
            "/libcocos2dcpp.so", "/libcocos2djs.so", "/libcocos.so", "/libgdx.so", "/libGameCore.so",
        )
        val SYSTEM = listOf(
            "android", "com.android.systemui", "com.android.phone", "com.android.server.telecom",
            "com.android.emergency", "com.google.android.apps.safetyhub", "com.android.incallui",
        )
    }
}
