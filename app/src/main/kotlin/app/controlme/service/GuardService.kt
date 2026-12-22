package app.controlme.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import app.controlme.catalog
import app.controlme.core.Event
import app.controlme.core.GuardPatterns
import app.controlme.core.Group
import app.controlme.core.Page
import app.controlme.engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Sees which app is in front and sends it to the engine. Sends a tick every 30 seconds while the
 * screen is on. Spots guarded Settings and store pages.
 */
class GuardService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ticker: Job? = null
    private var keyboards: Set<String> = emptySet()
    private var lastGuardCheck = 0L
    private var lastPage: Page? = null
    private var lastPageAt = 0L

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { engine.send { Event.ScreenOff(it) }; stopTicker() }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    startTicker()
                    rootInActiveWindow?.packageName?.toString()?.let { p -> engine.send { Event.Foreground(p, it) } }
                }
            }
        }
    }

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val pkg = i.data?.schemeSpecificPart ?: return
            catalog.forget(pkg)
            engine.refreshEnv()
            if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            when (i.action) {
                Intent.ACTION_PACKAGE_ADDED -> {
                    val launchable = packageManager.getLaunchIntentForPackage(pkg) != null
                    engine.send { Event.PackageAdded(pkg, it, launchable) }
                }
                Intent.ACTION_PACKAGE_REMOVED -> engine.send { Event.PackageRemoved(pkg, it) }
            }
        }
    }

    override fun onServiceConnected() {
        instance = this
        keyboards = runCatching { getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet() }
            .getOrDefault(emptySet())
        engine.refreshEnv()
        engine.send { Event.ServiceStarted(it) }
        // These are system broadcasts; the system can send them to a receiver that isn't exported.
        ContextCompat.registerReceiver(this, screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(this, packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addDataScheme("package")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        if (getSystemService(PowerManager::class.java).isInteractive) startTicker()
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                engine.send { Event.Tick(it) }
                delay(TICK_MS)
            }
        }
    }

    private fun stopTicker() { ticker?.cancel(); ticker = null }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        WindowMapper.foreground(e.eventType, pkg, e.className?.toString(), keyboards)?.let { p ->
            engine.send { Event.Foreground(p, it) }
        }
        if (pkg in GuardPatterns.settingsPackages || pkg in GuardPatterns.installerPackages || pkg in GuardPatterns.storePackages) {
            checkGuarded(pkg)
        }
    }

    private fun checkGuarded(pkg: String) {
        val now = System.currentTimeMillis()
        if (now - lastGuardCheck < 500) return
        lastGuardCheck = now
        val root = rootInActiveWindow ?: return
        val texts = ArrayList<String>()
        collect(root, texts, budget = intArrayOf(400))
        val banned = engine.state.value.rules.apps.filterValues { it.group == Group.Banned }.keys
            .associateBy { catalog.label(it) }
        val page = GuardPatterns.classify(pkg, texts, getString(app.controlme.R.string.app_name), banned) ?: return
        if (page == lastPage && now - lastPageAt < 3_000) return
        lastPage = page
        lastPageAt = now
        engine.send { Event.GuardedPage(page, it) }
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<String>, budget: IntArray) {
        if (budget[0]-- <= 0) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, out, budget) }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        runCatching { unregisterReceiver(screen) }
        runCatching { unregisterReceiver(packages) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val TICK_MS = 30_000L

        @Volatile
        var instance: GuardService? = null
            private set
    }
}
