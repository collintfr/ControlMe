package app.controlme.engine

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.controlme.R
import app.controlme.core.Copy
import app.controlme.ui.MainActivity
import app.controlme.ui.theme.Palette

/** The kinds of notifications you can turn off in Android's settings. Android remembers them by [id]. */
enum class Channel(val id: String, val title: String, val help: String, val importance: Int) {
    Reminders("reminders", Copy.REMINDERS, Copy.BREAK_REMINDERS_AND_SLEEP_LOCKDOWN, NotificationManager.IMPORTANCE_DEFAULT),
    Alerts("alerts", Copy.ALERTS, Copy.BANNED_APPS_YOU_INSTALLED_AND, NotificationManager.IMPORTANCE_HIGH),
    Updates("updates", Copy.UPDATES, Copy.NEW_VERSIONS_OF_CONTROLME, NotificationManager.IMPORTANCE_LOW),
}

/** Every notification ControlMe shows. A new one replaces the last one of the same kind. */
enum class Notice(val id: Int, val channel: Channel) {
    Break(10, Channel.Reminders),
    Lockdown(11, Channel.Reminders),
    BannedApp(12, Channel.Alerts),
    Update(13, Channel.Updates),
    Overrides(14, Channel.Alerts),
    NewApps(15, Channel.Reminders),
    Blocked(16, Channel.Alerts),
    Browser(17, Channel.Alerts),
}

object Notifications {
    fun createChannels(context: Context) = context.getSystemService(NotificationManager::class.java).createNotificationChannels(
        Channel.entries.map { NotificationChannel(it.id, it.title, it.importance).apply { description = it.help } },
    )

    fun allowed(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun show(context: Context, notice: Notice, title: String, text: String, tap: PendingIntent = openApp(context)) {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, notice.channel.id)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(Palette.Accent.toArgb())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(notice.id, n)
    }

    fun cancel(context: Context, notice: Notice) = NotificationManagerCompat.from(context).cancel(notice.id)

    private fun openApp(context: Context) =
        tap(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    /** Opens ControlMe on the screen that sorts new apps. */
    fun sortNewApps(context: Context) = tap(
        context, 1,
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SORT_NEW, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun uninstall(context: Context, pkg: String) = tap(context, pkg.hashCode(), uninstallIntent(pkg))

    private fun tap(context: Context, code: Int, intent: Intent, flags: Int = 0): PendingIntent =
        PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE or flags)
}
