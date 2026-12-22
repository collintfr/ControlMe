package app.controlme.engine

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import androidx.core.content.ContextCompat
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
        notifications = ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        battery = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName),
        installUpdates = c.packageManager.canRequestPackageInstalls(),
    )

    fun admin(c: Context) = ComponentName(c, AdminReceiver::class.java)

    fun accessibilityOn(c: Context): Boolean {
        val am = c.getSystemService(AccessibilityManager::class.java)
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == c.packageName && it.resolveInfo.serviceInfo.name == GuardService::class.java.name }
    }

    fun openAccessibility(c: Context) = c.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    /** ControlMe's App info page, where you allow restricted settings. */
    fun openAppInfo(c: Context) = c.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    /** Android 13 and later block Accessibility for apps installed from outside the Play Store. */
    val mayRestrictAccessibility: Boolean get() = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU

    fun adminIntent(c: Context) = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(c))
        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, c.getString(app.controlme.R.string.admin_description))

    @android.annotation.SuppressLint("BatteryLife")
    fun batteryIntent(c: Context) = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}"))

    fun installIntent(c: Context) = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))
}
