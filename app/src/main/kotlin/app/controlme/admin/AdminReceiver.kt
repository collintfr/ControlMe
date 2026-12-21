package app.controlme.admin

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import app.controlme.R

/** Device admin stops ControlMe from being uninstalled until you turn this off. */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.admin_disable_warning)
}
