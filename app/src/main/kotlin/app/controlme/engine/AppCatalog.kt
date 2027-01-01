package app.controlme.engine

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.net.VpnService
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import app.controlme.core.AppCategory
import app.controlme.core.AppFacts
import app.controlme.core.AppSignal
import app.controlme.core.Copy
import app.controlme.core.Env
import app.controlme.core.GuardPatterns
import app.controlme.core.Helpers
import app.controlme.core.InstalledApp
import app.controlme.core.Sites
import app.controlme.core.SystemApps
import app.controlme.core.SystemJob
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

data class AppInfo(val pkg: String, val label: String)

/** Reads app names and icons from Android, and gathers what Android knows about each app. */
class AppCatalog(private val context: Context) {
    private val pm: PackageManager = context.packageManager
    private val labels = ConcurrentHashMap<String, String>()

    /** The system apps ControlMe found last. */
    @Volatile private var system: Set<String>? = null

    private fun withIcons() = activities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), flags = 0)

    /** The apps you can set rules for: they have an icon, and they aren't system apps. */
    fun launchable(): List<AppInfo> {
        val pkgs = withIcons() - context.packageName - (system ?: systemApps().keys)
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

    /** The name of an app, a website, or a category of websites. */
    fun label(pkg: String): String = labels.getOrPut(pkg) {
        if (Sites.isSite(pkg)) Copy.siteName(pkg) else info(pkg)?.let { pm.getApplicationLabel(it).toString() } ?: pkg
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

    /** Your home screen apps. Android Settings has a stand-in home screen for startup, which doesn't count. */
    fun launchers(): Set<String> =
        setOrEmpty { activities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)).toList() } - GuardPatterns.settingsPackages

    /** This phone's file and photo pickers, plus Android's other screens that apps open. */
    private fun systemScreens(): Set<String> {
        val pickers = activities(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")) +
            activities(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
        return Helpers.systemScreens + pickers.filter { info(it)?.isSystem == true }
    }

    /** Only browsers open a link to any website. Other apps only open links to their own sites. */
    fun browsers(): Set<String> =
        activities(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE))

    /** The jobs each app does for the phone now. */
    private fun jobs(): Map<SystemJob, Set<String>> {
        val telecom = context.getSystemService(TelecomManager::class.java)
        fun phone(ask: TelecomManager.() -> String?) = runCatching { telecom.ask() }.getOrNull()
        val incoming = services(Intent("android.telecom.InCallService")).filter { info(it)?.isSystem == true }
        return mapOf(
            SystemJob.Launcher to activities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)),
            SystemJob.Keyboard to keyboards(),
            SystemJob.Phone to incoming.toSet() + setOfNotNull(phone { defaultDialerPackage }, phone { systemDialerPackage }) + PHONE,
            SystemJob.Emergency to EMERGENCY,
            SystemJob.Settings to GuardPatterns.settingsPackages + GuardPatterns.installerPackages,
            SystemJob.Clock to activities(Intent(AlarmClock.ACTION_SET_ALARM)),
            SystemJob.Accessibility to setOrEmpty {
                context.getSystemService(AccessibilityManager::class.java)
                    .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).map { it.resolveInfo.serviceInfo.packageName }
            },
            SystemJob.Vpn to services(Intent(VpnService.SERVICE_INTERFACE)),
            SystemJob.Wallpaper to setOrEmpty { listOfNotNull(WallpaperManager.getInstance(context).wallpaperInfo?.packageName) },
        )
    }

    /** The apps your phone needs, and why. [SystemApps] in the core decides; this gathers what Android knows. */
    fun systemApps(): Map<String, SystemJob> {
        val jobs = jobs()
        val icons = withIcons()
        val browsers = browsers()
        val installed = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        val found = SystemApps.find(installed.filter { it.packageName != context.packageName }.map { a ->
            val pkg = a.packageName
            AppFacts(pkg, a.isSystem, pkg in icons, pkg in browsers, category(a.category), jobs.filterValues { pkg in it }.keys)
        })
        return found.also { system = it.keys + ANDROID }
    }

    fun env(): Env {
        val found = systemApps()
        val screens = systemScreens()
        val settings = GuardPatterns.settingsPackages + GuardPatterns.installerPackages
        // While a screen saver runs, you aren't using the app under it.
        val screenSavers = services(Intent("android.service.dreams.DreamService"))
        return Env(
            zone = ZoneId.systemDefault(), self = context.packageName,
            alwaysAllowed = found.keys + ANDROID + settings + screens,
            helpers = browsers() + screens + Helpers.fileApps + settings + keyboards() + SystemApps.helpers(found, screenSavers) - ANDROID,
        )
    }

    companion object {
        private val GAME_ENGINE_FILES = listOf(
            "/libunity.so", "/libil2cpp.so", "/libUE4.so", "/libUnreal.so", "/libgodot_android.so",
            "/libcocos2dcpp.so", "/libcocos2djs.so", "/libcocos.so", "/libgdx.so", "/libGameCore.so",
        )
        private val PHONE = setOf("com.android.phone", "com.android.server.telecom", "com.android.incallui")
        private val EMERGENCY = setOf("com.android.emergency", "com.google.android.apps.safetyhub")
        /** Always allowed, even if Android doesn't list them. */
        private val ANDROID = PHONE + EMERGENCY + setOf("android", "com.android.systemui")
    }
}
