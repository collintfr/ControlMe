package app.controlme.ui.screens

import app.controlme.core.Copy

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.controlme.engine.Protection
import app.controlme.ui.BigButton
import app.controlme.ui.CardBox
import app.controlme.ui.theme.Palette

/** First-run setup: turn on what ControlMe needs. */
@Composable
fun SetupScreen(p: Protection.Status, onRefresh: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        ScreenTitle(Copy.SET_UP_CONTROLME, Copy.TURN_THESE_ON_SO_CONTROLME)
        PermissionSteps(p, onRefresh)
        Spacer(Modifier.height(16.dp))
        BigButton(if (p.ready) Copy.CONTINUE else Copy.TURN_ON_STEPS_1_AND, enabled = p.ready, onClick = onDone)
        TextButton(onRefresh, Modifier.padding(top = 8.dp)) { Text(Copy.I_TURNED_THEM_ON_CHECK) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Step(
    n: Int, title: String, why: String, done: Boolean, required: Boolean,
    extra: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    CardBox(Modifier.padding(vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("$n. $title" + if (required) "" else Copy.RECOMMENDED, fontWeight = FontWeight.SemiBold)
            Text(why, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
            if (done) Text(Copy.ON, color = Palette.Ok) else OutlinedButton(onClick) { Text(Copy.TURN_ON) }
            extra?.invoke()
        }
    }
}

/** Help for Android's "Restricted setting" block on Accessibility. */
@Composable
private fun RestrictedHelp(openAppInfo: () -> Unit) {
    Column(Modifier.padding(top = 12.dp)) {
        HorizontalDivider(color = Palette.Line)
        Text(Copy.RESTRICTED_TITLE, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
        Text(Copy.RESTRICTED_WHY, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
        Copy.RESTRICTED_STEPS.forEachIndexed { i, step ->
            Text("${i + 1}. $step", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(openAppInfo, contentPadding = PaddingValues(0.dp)) { Text(Copy.OPEN_APP_INFO) }
    }
}

/** The 5 permission steps, used by this screen and by the setup walkthrough. */
@Composable
fun PermissionSteps(p: Protection.Status, onRefresh: () -> Unit) {
    val context = LocalContext.current
    val admin = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onRefresh() }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onRefresh() }
    val other = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onRefresh() }

    Step(1, Copy.TURN_ON_ACCESSIBILITY, Copy.CONTROLME_USES_IT_TO_SEE, p.accessibility, true,
        extra = if (!p.accessibility && Protection.mayRestrictAccessibility) {
            { RestrictedHelp { Protection.openAppInfo(context) } }
        } else null,
    ) {
        Protection.openAccessibility(context)
    }
    Step(2, Copy.TURN_ON_DEVICE_ADMIN, Copy.THIS_STOPS_CONTROLME_FROM_BEING, p.admin, true) {
        admin.launch(Protection.adminIntent(context))
    }
    Step(3, Copy.ALLOW_NOTIFICATIONS, Copy.FOR_BREAK_REMINDERS_LOCKDOWN_NOTICES, p.notifications, false) {
        notif.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    Step(4, Copy.LET_CONTROLME_RUN_IN_THE, Copy.SOME_PHONES_STOP_APPS_TO, p.battery, false) {
        other.launch(Protection.batteryIntent(context))
    }
    Step(5, Copy.ALLOW_UPDATES, Copy.LETS_CONTROLME_INSTALL_ITS_OWN, p.installUpdates, false) {
        other.launch(Protection.installIntent(context))
    }
}
