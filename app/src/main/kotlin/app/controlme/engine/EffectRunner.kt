package app.controlme.engine

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.controlme.core.Copy
import app.controlme.core.Effect
import app.controlme.service.GuardService
import app.controlme.ui.cover.CoverActivity
import app.controlme.ui.cover.CoverRequest
import app.controlme.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Carries out the core's effects on the phone. No rules live here. */
class EffectRunner(private val context: Context, private val engine: Engine, private val catalog: AppCatalog) {
    private var lastWidget = 0L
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
    private fun cover(r: CoverRequest, fallback: (() -> Pair<String, String>)?) {
        val asked = System.currentTimeMillis()
        CoverActivity.show(context, r)
        if (fallback == null) return
        scope.launch {
            delay(COVER_CHECK_MS)
            if (CoverActivity.shownAt >= asked) return@launch
            GuardService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            val (title, text) = fallback()
            Notifications.show(context, Notifications.ID_BLOCKED, Notifications.ALERTS, title, text)
        }
    }

    private fun run(e: Effect) {
        val zone = engine.env.zone
        when (e) {
            is Effect.Breather -> cover(CoverRequest.Breather(e.pkg, e.seconds, e.opensToday), null)
            // Show the cover on top of the app. Don't press Home first: after Home, Android blocks
            // new screens for a few seconds, so the cover often wouldn't show.
            is Effect.Block -> cover(CoverRequest.Block(e.pkg, e.reason, e.opensAgainAt, e.overridesLeft, e.canOverride)) {
                val st = engine.state.value
                val day = app.controlme.core.Time.day(System.currentTimeMillis(), zone)
                val limit = if (e.reason == app.controlme.core.BlockReason.DailyTotal) app.controlme.core.Limits.totalMin(st, day)
                else app.controlme.core.Limits.appMin(st, day, e.pkg)
                Copy.blockTitle(e.reason, catalog.label(e.pkg), limit, st.rules.groupOf(e.pkg)?.second?.name) to
                    Copy.blockBody(e.reason, e.opensAgainAt, zone)
            }
            is Effect.BlockFeed -> GuardService.instance?.blockFeed(e, Copy.feedBlockTitle(e.feed, e.story), Copy.feedBlockBody(e.block, zone))
            is Effect.AllowFeed -> GuardService.instance?.allowFeed(e)
            is Effect.Guard -> cover(CoverRequest.Guard(e.overridesLeft, e.canOverride)) { Copy.GUARD_FALLBACK_TITLE to Copy.GUARD_FALLBACK_BODY }
            is Effect.Launch -> context.packageManager.getLaunchIntentForPackage(e.pkg)?.let {
                context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            is Effect.BreakReminder -> Notifications.show(
                context, Notifications.ID_BREAK, Notifications.REMINDERS, Copy.TIME_FOR_A_BREAK,
                Copy.breakReminder(catalog.label(e.pkg), e.minutes),
            )
            is Effect.LockdownSoon -> Notifications.show(
                context, Notifications.ID_LOCKDOWN, Notifications.REMINDERS, Copy.SLEEP_LOCKDOWN_SOON, Copy.lockdownSoon(e.startsAt, zone),
            )
            Effect.ClearLockdownNotice -> Notifications.cancel(context, Notifications.ID_LOCKDOWN)
            is Effect.LockdownStarted -> Notifications.show(
                context, Notifications.ID_LOCKDOWN, Notifications.REMINDERS, Copy.LOCKDOWN_ON, Copy.lockdownStarted(e.endsAt, zone),
            )
            is Effect.NewApp -> Notifications.show(
                context, Notifications.ID_NEW_APPS, Notifications.REMINDERS, Copy.NEW_APP_TITLE,
                if (e.waiting == 1) Copy.newAppBody(catalog.label(e.pkg)) else Copy.newAppsBody(e.waiting),
                Notifications.sortNewAppsIntent(context),
            )
            is Effect.AskUninstall -> {
                val label = catalog.label(e.pkg)
                Notifications.show(
                    context, Notifications.ID_BANNED, Notifications.ALERTS, Copy.BANNED_APP_INSTALLED,
                    Copy.bannedInstalled(label), Notifications.uninstallIntent(context, e.pkg),
                )
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${e.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            is Effect.NoOverridesLeft -> Notifications.show(
                context, Notifications.ID_OVERRIDES, Notifications.ALERTS, Copy.NO_OVERRIDES_LEFT, Copy.earnOverride(0, e.bank),
            )
            Effect.RefreshWidget -> {
                val now = System.currentTimeMillis()
                if (now - lastWidget > 20_000L) {
                    lastWidget = now
                    Widgets.refresh(context)
                }
            }
        }
    }

    companion object {
        const val COVER_CHECK_MS = 1_500L
    }
}
