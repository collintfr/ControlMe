package app.controlme.engine

import app.controlme.core.Copy
import app.controlme.ui.theme.Palette
import androidx.compose.ui.graphics.toArgb

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.controlme.R
import app.controlme.ui.MainActivity

object Notifications {
    const val REMINDERS = "reminders"
    const val ALERTS = "alerts"
    const val UPDATES = "updates"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(REMINDERS, Copy.REMINDERS, NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = Copy.BREAK_REMINDERS_AND_SLEEP_LOCKDOWN
                },
                NotificationChannel(ALERTS, Copy.ALERTS, NotificationManager.IMPORTANCE_HIGH).apply {
                    description = Copy.BANNED_APPS_YOU_INSTALLED_AND
                },
                NotificationChannel(UPDATES, Copy.UPDATES, NotificationManager.IMPORTANCE_LOW).apply {
                    description = Copy.NEW_VERSIONS_OF_CONTROLME
                },
            ),
        )
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )

    fun show(context: Context, id: Int, channel: String, title: String, text: String, tap: PendingIntent? = null) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(Palette.Accent.toArgb())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(tap ?: openApp(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, n)
    }

    fun cancel(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)

    /** Opens ControlMe on the screen that sorts new apps. */
    fun sortNewAppsIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 1,
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SORT_NEW, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun uninstallIntent(context: Context, pkg: String): PendingIntent = PendingIntent.getActivity(
        context, pkg.hashCode(),
        Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )

    const val ID_BREAK = 10
    const val ID_LOCKDOWN = 11
    const val ID_BANNED = 12
    const val ID_UPDATE = 13
    const val ID_OVERRIDES = 14
    const val ID_NEW_APPS = 15
    const val ID_BLOCKED = 16
}
