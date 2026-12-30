package app.controlme.engine

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import app.controlme.R
import app.controlme.admin.AdminReceiver
import app.controlme.service.GuardService

/** Checks which protections are on, and opens the Android pages that turn them on. */
object Protection {
    data class Status(
        val accessibility: Boolean,
        val admin: Boolean,
        val notifications: Boolean,
        val battery: Boolean,
        val installUpdates: Boolean,
    ) {
        val ready: Boolean get() = accessibility && admin
    }

    fun status(c: Context) = Status(
        accessibility = accessibilityOn(c),
        admin = c.getSystemService(DevicePolicyManager::class.java).isAdminActive(admin(c)),
        notifications = Notifications.allowed(c),
        battery = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName),
        installUpdates = c.packageManager.canRequestPackageInstalls(),
    )

    fun admin(c: Context) = ComponentName(c, AdminReceiver::class.java)

    fun accessibilityOn(c: Context): Boolean {
        val am = c.getSystemService(AccessibilityManager::class.java)
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == c.packageName && it.resolveInfo.serviceInfo.name == GuardService::class.java.name }
    }

    fun openAccessibility(c: Context) = c.startNewTask(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    /** ControlMe's App info page, where you allow restricted settings. */
    fun openAppInfo(c: Context) = c.startNewTask(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(c.packageName)))

    /** Android 13 and later block Accessibility for apps installed from outside the Play Store. */
    val mayRestrictAccessibility: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun adminIntent(c: Context) = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(c))
        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, c.getString(R.string.admin_description))

    @SuppressLint("BatteryLife")
    fun batteryIntent(c: Context) = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(c.packageName))

    fun installIntent(c: Context) = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri(c.packageName))
}
