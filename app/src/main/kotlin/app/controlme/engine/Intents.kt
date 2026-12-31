package app.controlme.engine

import android.content.Context
import android.content.Intent
import android.net.Uri

fun packageUri(pkg: String): Uri = Uri.parse("package:$pkg")

/** Opens a screen from outside an activity. */
fun Context.startNewTask(intent: Intent) = startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** Android's screen that asks if you want to uninstall [pkg]. */
fun uninstallIntent(pkg: String): Intent = Intent(Intent.ACTION_DELETE, packageUri(pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
