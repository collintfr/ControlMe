package app.controlme

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import org.robolectric.Shadows.shadowOf

/** Puts a made-up app on the test phone. [handles] is what opens it: by default, its home screen icon. */
fun Context.installFake(
    pkg: String, label: String = pkg, system: Boolean = false,
    handles: Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
) {
    val app = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label; flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0 }
    val main = ActivityInfo().apply { packageName = pkg; name = "$pkg.Main"; applicationInfo = app }
    shadowOf(packageManager).run {
        installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = app })
        addResolveInfoForIntent(handles, ResolveInfo().apply { activityInfo = main })
    }
}
