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
import kotlinx.coroutines.launch

/** Carries out the core's effects on the phone. No rules live here. */
class EffectRunner(private val context: Context, private val engine: Engine, private val catalog: AppCatalog) {
    private var lastWidget = 0L

    fun start(scope: CoroutineScope) {
        scope.launch { engine.effects.collect { run(it) } }
    }

    private fun run(e: Effect) {
        val zone = engine.env.zone
        when (e) {
            is Effect.Breather -> CoverActivity.show(context, CoverRequest.Breather(e.pkg, e.seconds, e.opensToday))
            is Effect.Block -> {
                GuardService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                CoverActivity.show(context, CoverRequest.Block(e.pkg, e.reason, e.opensAgainAt, e.overridesLeft, e.canOverride))
            }
            is Effect.Guard -> {
                GuardService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                CoverActivity.show(context, CoverRequest.Guard(e.overridesLeft, e.canOverride))
            }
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
            Effect.NoOverridesLeft -> Notifications.show(
                context, Notifications.ID_OVERRIDES, Notifications.ALERTS, Copy.NO_OVERRIDES_LEFT, Copy.earnOverride(0),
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
}
