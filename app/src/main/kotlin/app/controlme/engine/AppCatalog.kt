package app.controlme.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import app.controlme.core.AppCategory
import app.controlme.core.AppSignal
import app.controlme.core.Env
import app.controlme.core.GuardPatterns
import app.controlme.core.Helpers
import app.controlme.core.InstalledApp
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

data class AppInfo(val pkg: String, val label: String)

/** Reads app names and icons from Android, and works out which apps are always allowed. */
class AppCatalog(private val context: Context) {
    private val pm: PackageManager = context.packageManager
    private val labels = ConcurrentHashMap<String, String>()

    fun launchable(): List<AppInfo> {
        val pkgs = activities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), flags = 0) - context.packageName
        return pkgs.map { AppInfo(it, label(it)) }.sortedBy { it.label.lowercase() }
    }

    /** Launchable apps with the category their developer chose, for group suggestions. */
    fun installedApps(): List<InstalledApp> {
        val handlers = signalHandlers()
        return launchable().map { a ->
            val info = info(a.pkg)
            val signals = handlers.filterValues { a.pkg in it }.keys + setOfNotNull(
                AppSignal.SystemApp.takeIf { info?.isSystem == true },
                AppSignal.GameEngine.takeIf { info != null && usesGameEngine(info) },
                AppSignal.HealthData.takeIf { readsHealthData(a.pkg) },
            )
            InstalledApp(a.pkg, a.label, category(info?.category ?: ApplicationInfo.CATEGORY_UNDEFINED), signals)
        }
    }

    /** For each clue, the apps that can do it. Each question asks Android once, for every app at the same time. */
    private fun signalHandlers(): Map<AppSignal, Set<String>> {
        val content = Uri.parse("content://media/external/file/1")
        return mapOf(
            AppSignal.PlaysMedia to services(Intent("android.media.browse.MediaBrowserService")),
            AppSignal.CarNavigation to services(Intent("androidx.car.app.CarAppService").addCategory("androidx.car.app.category.NAVIGATION")),
            AppSignal.Calls to activities(Intent(Intent.ACTION_DIAL, Uri.parse("tel:5550100"))) + services(Intent("android.telecom.InCallService")),
            AppSignal.Texts to activities(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:5550100"))),
            AppSignal.TapToPay to services(Intent("android.nfc.cardemulation.action.HOST_APDU_SERVICE")),
            AppSignal.OpensMapLinks to activities(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=library"))),
            AppSignal.OpensEmailLinks to activities(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:someone@example.com"))),
            AppSignal.TakesPhotos to activities(Intent(MediaStore.ACTION_IMAGE_CAPTURE)),
            AppSignal.OpensPhotos to activities(Intent(Intent.ACTION_VIEW).setDataAndType(content, "image/*")),
            AppSignal.OpensVideos to activities(Intent(Intent.ACTION_VIEW).setDataAndType(content, "video/*")),
            AppSignal.Browser to browsers(),
            AppSignal.Alarm to activities(Intent(AlarmClock.ACTION_SET_ALARM)),
            AppSignal.Calendar to activities(Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)),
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
            ZipFile(path).use { zip ->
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
        info(pkg)?.let { pm.getApplicationLabel(it).toString() } ?: pkg
    }

    fun icon(pkg: String): Drawable? = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()

    fun forget(pkg: String) { labels.remove(pkg) }

    private fun info(pkg: String): ApplicationInfo? = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()

    private val ApplicationInfo.isSystem get() = flags and ApplicationInfo.FLAG_SYSTEM != 0

    /** The apps with a screen that handles [i]. */
    private fun activities(i: Intent, flags: Int = PackageManager.MATCH_ALL): Set<String> = setOrEmpty {
        pm.queryIntentActivities(i, flags).map { it.activityInfo.packageName }
    }

    /** The apps with a background service that handles [i]. */
    private fun services(i: Intent): Set<String> = setOrEmpty {
        pm.queryIntentServices(i, PackageManager.MATCH_ALL).map { it.serviceInfo.packageName }
    }

    private fun setOrEmpty(ask: () -> List<String>): Set<String> = runCatching { ask().toSet() }.getOrDefault(emptySet())

    fun keyboards(): Set<String> = setOrEmpty {
        context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }
    }

    /** This phone's file and photo pickers, plus Android's other screens that apps open. */
    private fun systemScreens(): Set<String> {
        val pickers = activities(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")) +
            activities(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
        return Helpers.systemScreens + pickers.filter { info(it)?.isSystem == true }
    }

    /** Apps whose time counts on the app that opened them. */
    private fun helpers(): Set<String> =
        browsers() + systemScreens() + keyboards() + Helpers.fileApps + GuardPatterns.settingsPackages + GuardPatterns.installerPackages

    /** Only browsers open a link to any website. Other apps only open links to their own sites. */
    private fun browsers(): Set<String> =
        activities(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE))

    /** Apps that are never blocked or counted by themselves: launchers, system UI, the phone app, keyboards, pickers, and Android itself. */
    fun alwaysAllowed(): Set<String> {
        val home = activities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), flags = 0)
        val dialer = runCatching { context.getSystemService(TelecomManager::class.java).defaultDialerPackage }.getOrNull()
        return home + keyboards() + setOfNotNull(dialer) + SYSTEM + GuardPatterns.settingsPackages + GuardPatterns.installerPackages + systemScreens()
    }

    fun env(): Env = Env(ZoneId.systemDefault(), context.packageName, alwaysAllowed(), helpers())

    companion object {
        private val GAME_ENGINE_FILES = listOf(
            "/libunity.so", "/libil2cpp.so", "/libUE4.so", "/libUnreal.so", "/libgodot_android.so",
            "/libcocos2dcpp.so", "/libcocos2djs.so", "/libcocos.so", "/libgdx.so", "/libGameCore.so",
        )
        private val SYSTEM = listOf(
            "android", "com.android.systemui", "com.android.phone", "com.android.server.telecom",
            "com.android.emergency", "com.google.android.apps.safetyhub", "com.android.incallui",
        )
    }
}
