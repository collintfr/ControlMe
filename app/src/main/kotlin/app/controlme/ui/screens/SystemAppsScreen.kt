package app.controlme.ui.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.Copy
import app.controlme.core.SystemJob
import app.controlme.engine.AppInfo
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

/** The apps your phone needs, and why. You can only look, so the list can't be used to get around a rule. */
@Composable
fun SystemAppsScreen(back: () -> Unit) {
    val found = rememberLoaded(emptyList<Pair<AppInfo, SystemJob>>()) {
        catalog.systemApps().map { (pkg, job) -> AppInfo(pkg, catalog.label(pkg)) to job }.sortedBy { it.first.label.lowercase() }
    }
    val (parts, named) = found.partition { it.second == SystemJob.Background }
    var showParts by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item { ScreenTitle(Copy.SYSTEM_APPS, onBack = back) }
        item { InfoNote(Copy.SYSTEM_APPS_HELP) }
        items(named, key = { it.first.pkg }) { (app, job) -> SettingRow(app.label, Copy.systemJob(job), icon = app.pkg) }
        if (parts.isNotEmpty()) item {
            SettingRow(Copy.systemParts(parts.size), Copy.SYSTEM_APPS_SUB) {
                TextButton({ showParts = !showParts }) { Text(if (showParts) Copy.HIDE else Copy.SHOW, color = Palette.Accent) }
            }
        }
        if (showParts) items(parts, key = { it.first.pkg }) { (app, _) -> SettingRow(app.label, app.pkg) }
        item { Gap(24.dp) }
    }
}
