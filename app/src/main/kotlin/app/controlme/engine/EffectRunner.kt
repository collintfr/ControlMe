package app.controlme.engine

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.SystemClock
import app.controlme.core.Copy
import app.controlme.core.Cover
import app.controlme.core.Effect
import app.controlme.core.Limits
import app.controlme.core.Sites
import app.controlme.core.Time
import app.controlme.service.GuardService
import app.controlme.ui.cover.CoverActivity
import app.controlme.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Carries out the core's effects on the phone. No rules live here. */
class EffectRunner(private val context: Context, private val engine: Engine, private val catalog: AppCatalog) {
    private var lastWidget = -WIDGET_GAP_MS
    private lateinit var scope: CoroutineScope

    fun start(scope: CoroutineScope) {
        this.scope = scope
        scope.launch { engine.effects.collect { run(it) } }
    }

    /**
     * Shows the cover. If it hasn't appeared after a moment, Android stopped it. Then ControlMe goes home,
     * so the app still closes, and shows the reason in a notification. [fallback] gives its title and text;
     * null means nothing needs to close, like for the breather.
     */
    private fun cover(r: Cover, fallback: (() -> Pair<String, String>)? = null) {
        val asked = System.currentTimeMillis()
        CoverActivity.show(context, r)
        if (fallback == null) return
        scope.launch {
            delay(COVER_CHECK_MS)
            if (CoverActivity.shownAt >= asked) return@launch
            GuardService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            val (title, text) = fallback()
            notify(Notice.Blocked, title, text)
        }
    }

    private fun shield(c: Cover) = GuardService.instance?.shield(c) == true

    private fun notify(notice: Notice, title: String, text: String) = Notifications.show(context, notice, title, text)

    private fun run(e: Effect) {
        val zone = engine.env.zone
        when (e) {
            is Effect.Breather -> if (Sites.isSite(e.pkg)) GuardService.instance?.coverSite(e) else if (!shield(e)) cover(e)
            // If the shield can't show, use the cover. Don't press Home first: after Home, Android blocks
            // new screens for a few seconds, so the cover often wouldn't show.
            is Effect.Block -> if (Sites.isSite(e.pkg)) GuardService.instance?.coverSite(e) else if (!shield(e)) cover(e) {
                blockTitle(e) to Copy.blockBody(e.reason, e.opensAgainAt, zone)
            }
            Effect.AllowSite -> GuardService.instance?.allowSite()
            is Effect.CantReadBrowser -> notify(Notice.Browser, Copy.CANT_READ_BROWSER, Copy.cantReadBrowser(catalog.label(e.browser)))
            is Effect.BlockFeed -> GuardService.instance?.blockFeed(e, Copy.feedBlockTitle(e.feed, e.story), Copy.feedBlockBody(e.block, zone))
            is Effect.AllowFeed -> GuardService.instance?.allowFeed(e)
            is Effect.Guard -> cover(e) { Copy.GUARD_FALLBACK_TITLE to Copy.GUARD_FALLBACK_BODY }
            is Effect.Launch -> if (Sites.isSite(e.pkg)) GuardService.instance?.checkSite() else if (GuardService.instance?.resume(e.pkg) != true) {
                context.packageManager.getLaunchIntentForPackage(e.pkg)?.let(context::startNewTask)
            }
            is Effect.BreakReminder -> notify(Notice.Break, Copy.TIME_FOR_A_BREAK, Copy.breakReminder(catalog.label(e.pkg), e.minutes))
            is Effect.LockdownSoon -> notify(Notice.Lockdown, Copy.SLEEP_LOCKDOWN_SOON, Copy.lockdownSoon(e.startsAt, zone))
            Effect.ClearLockdownNotice -> Notifications.cancel(context, Notice.Lockdown)
            is Effect.LockdownStarted -> notify(Notice.Lockdown, Copy.LOCKDOWN_ON, Copy.lockdownStarted(e.endsAt, zone))
            is Effect.NewApp -> {
                val body = if (e.waiting == 1) Copy.newAppBody(catalog.label(e.pkg)) else Copy.newAppsBody(e.waiting)
                Notifications.show(context, Notice.NewApps, Copy.NEW_APP_TITLE, body, Notifications.sortNewApps(context))
            }
            is Effect.AskUninstall -> {
                val body = Copy.bannedInstalled(catalog.label(e.pkg))
                Notifications.show(context, Notice.BannedApp, Copy.BANNED_APP_INSTALLED, body, Notifications.uninstall(context, e.pkg))
                runCatching { context.startActivity(uninstallIntent(e.pkg)) }
            }
            is Effect.NoOverridesLeft -> notify(Notice.Overrides, Copy.NO_OVERRIDES_LEFT, Copy.earnOverride(0, e.bank))
            Effect.RefreshWidget -> {
                val now = SystemClock.elapsedRealtime()
                if (now - lastWidget > WIDGET_GAP_MS) {
                    lastWidget = now
                    Widgets.refresh(context)
                }
            }
        }
    }

    private fun blockTitle(e: Effect.Block): String {
        val state = engine.state.value
        val limit = Limits.behind(e.reason, state, Time.day(engine.time(), engine.env.zone), e.rule)
        return Copy.blockTitle(e, limit, state.rules.groupOf(e.rule)?.second?.name, catalog::label)
    }

    private companion object {
        const val COVER_CHECK_MS = 1_500L
        const val WIDGET_GAP_MS = 20_000L
    }
}
