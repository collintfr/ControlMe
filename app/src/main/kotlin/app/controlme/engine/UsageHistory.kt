package app.controlme.engine

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.provider.Settings
import app.controlme.core.Time

/** Reads Android's record of how long you used each app. Needs usage access, which you turn on in Settings. */
object UsageHistory {
    const val DAYS = 7

    fun hasAccess(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java) ?: return false
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    }

    /** Opens the usage access page. Some phones open ControlMe's entry right away; others show the list. */
    fun open(c: Context) {
        val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { c.startActivity(direct) }.onFailure {
            c.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Average time per day in each app over the last [DAYS] days. Empty without usage access. */
    fun averagePerDay(c: Context, now: Long = System.currentTimeMillis()): Map<String, Long> {
        if (!hasAccess(c)) return emptyMap()
        val usm = c.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val stats = runCatching { usm.queryAndAggregateUsageStats(now - DAYS * 24 * Time.HOUR, now) }.getOrNull() ?: return emptyMap()
        return stats.mapValues { it.value.totalTimeInForeground / DAYS }.filterValues { it > 0 }
    }
}
