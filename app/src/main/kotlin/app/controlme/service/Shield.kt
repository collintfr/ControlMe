package app.controlme.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.controlme.core.Cover
import app.controlme.core.Effect
import app.controlme.ui.cover.ShieldScreen
import app.controlme.ui.theme.ControlMeTheme

/**
 * Covers a blocked app from above. It's an Accessibility window, not a screen, so you can't swipe it away.
 * It stays for as long as the blocked app is in front, and goes away when you leave the app or it may open again.
 */
class Shield(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private var cover by mutableStateOf<Cover?>(null)
    private var view: ShieldView? = null
    private var target = ShieldTarget("", null, 0L)
    private var area: Rect? = null
    private var hasBar by mutableStateOf(false)

    val up: Boolean get() = view != null

    /**
     * Covers the screen, or only [area] for a website. [front] is the app in front now. [hasBar] means you can still
     * reach the address bar. Returns false if Android refused.
     */
    fun show(c: Cover, front: String?, area: Rect? = null, hasBar: Boolean = false): Boolean {
        val pkg = (c as? Effect.Block)?.pkg ?: (c as? Effect.Breather)?.pkg ?: return false
        val now = System.currentTimeMillis()
        if (!up || target.pkg != pkg) target = ShieldTarget(pkg, front, now)
        cover = c
        if (up) { if (area != null) move(area, hasBar); return true }
        this.area = area
        this.hasBar = hasBar
        val v = ShieldView(service) { goHome() }
        v.content.setContent { ControlMeTheme { cover?.let { ShieldScreen(it, hasBar = this.hasBar, onClose = if (area == null) ::goHome else ::goBack) } } }
        return runCatching { windows.addView(v, layout()) }.onSuccess { view = v; v.start() }.isSuccess
    }

    /** Moves the cover, like when the address bar moves or the keyboard opens. */
    fun move(area: Rect, hasBar: Boolean) {
        val v = view ?: return
        this.hasBar = hasBar
        if (area == this.area) return
        this.area = area
        runCatching { windows.updateViewLayout(v, layout()) }
    }

    /** Takes the shield down once [front] is another app, or [sessionPkg] shows the core let the app open. */
    fun follow(front: String?, sessionPkg: String?) {
        if (!up) return
        target = target.seen(front)
        if (target.isOver(front, sessionPkg, System.currentTimeMillis())) hide()
    }

    fun hide() {
        val v = view ?: return
        view = null
        cover = null
        v.stop()
        runCatching { windows.removeViewImmediate(v) }
    }

    private fun goHome() { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) }

    private fun goBack() { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }

    private fun layout() = area?.let(::pageLayout) ?: LayoutParams(
        LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        // It takes the focus from the app, so the keyboard closes and typing can't reach the app.
        LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.OPAQUE,
    ).apply { layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
}

/** Covers only [area]. Touches outside it and all typing go to the browser, so you can enter another address. */
private fun pageLayout(area: Rect) = LayoutParams(
    area.width(), area.height(), area.left, area.top, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL,
    PixelFormat.OPAQUE,
).apply {
    gravity = Gravity.TOP or Gravity.START
    layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
}

/**
 * What the shield is covering. The app in front isn't always [pkg]: a banned app's store page and a page your
 * reader opened in a browser are blocked too. So this remembers the app that was in front, [first], as well.
 */
data class ShieldTarget(val pkg: String, val first: String?, val since: Long) {
    /** Once [pkg] itself is in front, only [pkg] counts. */
    fun seen(front: String?) = if (front == pkg) copy(first = null) else this

    /** Apps can take a moment to come to the front, so the first [SETTLE_MS] never end it. */
    fun isOver(front: String?, sessionPkg: String?, now: Long): Boolean =
        sessionPkg == pkg || (front != null && front != pkg && front != first && now - since > SETTLE_MS)

    companion object { const val SETTLE_MS = 600L }
}

/** Compose needs these owners, which a service doesn't have. Back works like Close. */
private class ShieldView(context: Context, private val onBack: () -> Unit) : FrameLayout(context), SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    val content = ComposeView(context)

    init {
        saved.performRestore(null)
        setViewTreeLifecycleOwner(this)
        setViewTreeSavedStateRegistryOwner(this)
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun start() { registry.currentState = Lifecycle.State.RESUMED }
    fun stop() { registry.currentState = Lifecycle.State.DESTROYED }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_UP) onBack()
        return true
    }
}
