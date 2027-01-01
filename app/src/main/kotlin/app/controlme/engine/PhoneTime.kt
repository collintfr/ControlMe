package app.controlme.engine

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import app.controlme.core.ClockReading
import java.time.ZoneId

/** Reads what the phone says about the time. */
class PhoneTime(private val context: Context) {
    private val boot = setting(Settings.Global.BOOT_COUNT)

    fun read() = ClockReading(
        at = System.currentTimeMillis(), upMs = SystemClock.elapsedRealtime(), boot = boot, zone = ZoneId.systemDefault().id,
        autoTime = setting(Settings.Global.AUTO_TIME) == 1, autoZone = setting(Settings.Global.AUTO_TIME_ZONE) == 1,
        internetAt = internetTime(),
    )

    private fun setting(name: String) = Settings.Global.getInt(context.contentResolver, name, 0)

    /** Android has no internet time until the phone goes online after a restart. */
    private fun internetTime(): Long? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) null
        else runCatching { SystemClock.currentNetworkTimeClock().millis() }.getOrNull()
}
