package app.controlme.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.engine
import app.controlme.engine.AppInfo
import app.controlme.engine.Protection
import app.controlme.engine.UsageHistory
import app.controlme.ui.*
import app.controlme.ui.screens.*
import app.controlme.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class WStep { Welcome, Permissions, Usage, Groups, Total, Lockdown, Overrides, Speed, Done }

/**
 * The first-run setup. Every change here starts right away, because setup isn't done yet.
 * The last step sends SetupFinished, and from then on looser changes wait.
 */
@Composable
fun Walkthrough(protection: Protection.Status, onRefresh: () -> Unit) {
    val context = LocalContext.current
    val engine = context.engine
    val state = rememberState()
    val apps = rememberApps()
    var step by rememberSaveable { mutableStateOf(WStep.Welcome) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var sorting by remember { mutableStateOf<List<String>?>(null) }
    var suggested by rememberSaveable { mutableStateOf(state.rules.groups.isNotEmpty()) }
    var usageOn by remember { mutableStateOf(UsageHistory.hasAccess(context)) }
    LifecycleResumeEffect(Unit) {
        usageOn = UsageHistory.hasAccess(context)
        onRefresh()
        onPauseOrDispose { }
    }
    val avg by produceState(emptyMap<String, Long>(), usageOn) {
        value = withContext(Dispatchers.IO) { UsageHistory.averagePerDay(context) }
    }

    // The first time you reach the groups step, ControlMe sorts your apps.
    LaunchedEffect(step) {
        if (step == WStep.Groups && !suggested) {
            suggested = true
            val installed = withContext(Dispatchers.IO) { context.catalog.installedApps() }
            Clusters.suggest(installed, avg).forEach { (id, g) -> context.edit(Edit.SetGroup(id, g)) }
        }
    }

    sorting?.let { queue ->
        BackHandler { sorting = null }
        SortOneByOne(queue, state.rules, apps, avg, onDone = { sorting = null },
            onPick = { pkg, id -> sortInto(context, state.rules, pkg, id) },
            onNew = { pkg, name -> context.edit(Edit.SetGroup(Clusters.newId(state.rules.groups.keys), AppGroup(name, setOf(pkg)))) })
        return
    }
    editing?.let { id ->
        BackHandler { editing = null }
        GroupScreen(id, back = { editing = null }, avg = avg)
        return
    }
    val prev = WStep.entries.getOrNull(step.ordinal - 1)
    val next = WStep.entries.getOrNull(step.ordinal + 1)
    BackHandler(prev != null) { prev?.let { step = it } }
    val today = Time.day(engine.time(), engine.env.zone)

    Column(Modifier.fillMaxSize()) {
        LinearProgressIndicator(
            progress = { step.ordinal / (WStep.entries.size - 1f) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            when (step) {
                WStep.Welcome -> WelcomePage()
                WStep.Permissions -> {
                    ScreenTitle(Copy.W_PERMISSIONS_TITLE, Copy.W_PERMISSIONS_SUB)
                    PermissionSteps(protection, onRefresh)
                }
                WStep.Usage -> UsagePage(usageOn, if (usageOn) Summary.avgCounted(state.rules, engine.env, avg) else null) {
                    UsageHistory.open(context)
                }
                WStep.Groups -> GroupsPage(state.rules, apps, avg, onSort = { onlyLoose ->
                    sorting = apps.filter { !onlyLoose || state.rules.groupOf(it.pkg) == null }
                        .sortedByDescending { avg[it.pkg] ?: 0L }.map { it.pkg }
                }, onOpen = { editing = it }, onAdd = {
                    val id = Clusters.newId(state.rules.groups.keys)
                    context.edit(Edit.SetGroup(id, AppGroup(Copy.NEW_GROUP)))
                    editing = id
                }, onNew = { pkg, name ->
                    context.edit(Edit.SetGroup(Clusters.newId(state.rules.groups.keys), AppGroup(name, setOf(pkg))))
                }) { pkg, id -> sortInto(context, state.rules, pkg, id) }
                WStep.Total -> TotalPage(state.rules, avgCountedMin(state, engine.env, avg)) { goal, stepDown ->
                    context.edit(Edit.SetDailyTotal(goal))
                    val current = avgCountedMin(state, engine.env, avg)
                    context.edit(Edit.SetTotalPlan(if (stepDown && goal != null && current != null) StepDown.toward(current, goal, today) else null))
                }
                WStep.Lockdown -> LockdownPage(state.rules) { context.edit(Edit.SetLockdown(it)) }
                WStep.Overrides -> OverridesPage(state.rules.overrides) { context.edit(Edit.SetOverrides(it)) }
                WStep.Speed -> SpeedPage(state.rules.loosenDelayMin, state.rules.grace,
                    onDelay = { context.edit(Edit.SetLoosenDelay(it)) }, onGrace = { context.edit(Edit.SetGrace(it)) })
                WStep.Done -> DonePage(state.rules)
            }
            Spacer(Modifier.height(24.dp))
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (prev != null) OutlinedButton({ step = prev }) { Text(Copy.BACK) }
            Spacer(Modifier.weight(1f))
            val canGo = step != WStep.Permissions || protection.ready
            val label = when (step) {
                WStep.Welcome -> Copy.W_START
                WStep.Permissions -> if (protection.ready) Copy.NEXT else Copy.TURN_ON_STEPS_1_AND
                WStep.Usage -> if (usageOn) Copy.NEXT else Copy.SKIP
                WStep.Done -> Copy.FINISH
                else -> Copy.NEXT
            }
            Button({
                if (next != null) step = next else engine.send { Event.SetupFinished(it) }
            }, enabled = canGo) { Text(label) }
        }
    }
}

private fun avgCountedMin(state: app.controlme.core.State, env: Env, avg: Map<String, Long>): Int? =
    if (avg.isEmpty()) null else (Summary.avgCounted(state.rules, env, avg) / Time.MINUTE).toInt()

@Composable
fun WelcomePage() {
    ScreenTitle(Copy.W_WELCOME_TITLE, Copy.W_WELCOME_SUB)
    CardBox(Modifier.padding(vertical = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Copy.W_WELCOME_POINTS.forEachIndexed { i, t ->
                Row {
                    Text("${i + 1}", color = Palette.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                    Text(t)
                }
            }
        }
    }
    InfoNote(Copy.W_WELCOME_NOTE)
}

@Composable
fun UsagePage(on: Boolean, avgCountedMs: Long?, onAllow: () -> Unit) {
    ScreenTitle(Copy.W_USAGE_TITLE, Copy.W_USAGE_SUB)
    CardBox(Modifier.padding(vertical = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(Copy.W_USAGE_WHY, color = Palette.Muted)
            Spacer(Modifier.height(12.dp))
            if (on) {
                Text(Copy.ON, color = Palette.Ok)
                if (avgCountedMs != null && avgCountedMs > 0) {
                    Text(Copy.youUseAbout(avgCountedMs), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                }
            } else {
                OutlinedButton(onAllow) { Text(Copy.W_USAGE_ALLOW) }
                Text(Copy.W_USAGE_HOW, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
    InfoNote(Copy.W_USAGE_OPTIONAL)
}

@Composable
fun GroupsPage(
    rules: Rules, apps: List<AppInfo>, avg: Map<String, Long>,
    onSort: (onlyLoose: Boolean) -> Unit = {},
    onOpen: (String) -> Unit, onAdd: () -> Unit, onNew: (pkg: String, name: String) -> Unit = { _, _ -> },
    onAssign: (pkg: String, groupId: String) -> Unit,
) {
    var assigning by remember { mutableStateOf<AppInfo?>(null) }
    ScreenTitle(Copy.W_GROUPS_TITLE, Copy.W_GROUPS_SUB)
    val looseCount = apps.count { rules.groupOf(it.pkg) == null }
    CardBox(Modifier.padding(vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(Copy.SORT_TITLE, style = MaterialTheme.typography.titleMedium)
            Text(Copy.SORT_HELP, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ onSort(false) }, enabled = apps.isNotEmpty()) { Text(Copy.sortAll(apps.size)) }
                if (looseCount > 0) OutlinedButton({ onSort(true) }) { Text(Copy.sortLoose(looseCount)) }
            }
        }
    }
    for ((kind, list) in rules.groupsByRule()) {
    SectionLabel(groupLabel(kind))
    for ((id, g) in list) {
        CardBox(Modifier.padding(vertical = 6.dp), onClick = { onOpen(id) }) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(g.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    val a = Clusters.groupAvgMs(g, avg)
                    if (a > 0) Text(Copy.perDay(a), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                    Text("  ›", color = Palette.Dim)
                }
                Text(Copy.groupSummary(g.rules, g.mode, g.apps.size), color = Palette.Accent, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    g.apps.sortedByDescending { avg[it] ?: 0L }.take(8).forEach { AppIcon(it, 28.dp) }
                    if (g.apps.size > 8) Text("+${g.apps.size - 8}", color = Palette.Muted, modifier = Modifier.align(Alignment.CenterVertically))
                }
            }
        }
    }
    }
    TextButton(onAdd) { Text(Copy.ADD_A_GROUP) }

    val loose = apps.filter { rules.groupOf(it.pkg) == null }.sortedByDescending { avg[it.pkg] ?: 0L }
    if (loose.isNotEmpty()) {
        SectionLabel(Copy.W_NOT_IN_GROUP)
        Text(Copy.W_NOT_IN_GROUP_HELP, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp))
        CardBox(Modifier.padding(vertical = 8.dp)) {
            loose.forEachIndexed { i, a ->
                if (i > 0) LineDivider()
                Row(Modifier.fillMaxWidth().clickable { assigning = a }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(a.pkg, 28.dp)
                    Text(a.label, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                    avg[a.pkg]?.let { Text(Copy.perDay(it), color = Palette.Muted, style = MaterialTheme.typography.bodySmall) }
                    Text("  ${Copy.W_PUT_IN_GROUP}", color = Palette.Accent, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    assigning?.let { a ->
        GroupPickerSheet(a.pkg, a.label, avg[a.pkg], rules, onDismiss = { assigning = null },
            onPick = { id -> if (id != null) onAssign(a.pkg, id); assigning = null },
            onNew = { name -> onNew(a.pkg, name); assigning = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TotalPage(rules: Rules, avgCountedMin: Int?, onSet: (goal: Int?, stepDown: Boolean) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    val goal = rules.totalPlan?.floorMin ?: rules.dailyTotalMin
    val stepDown = rules.totalPlan != null
    ScreenTitle(Copy.W_TOTAL_TITLE, Copy.W_TOTAL_SUB)
    if (avgCountedMin != null && avgCountedMin > 0) {
        Text(Copy.youUseAbout(avgCountedMin * Time.MINUTE), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (m in listOf(60, 90, 120, 180, 240)) FilterChip(goal == m, { onSet(m, stepDown) }, { Text(Copy.minutes(m.toLong())) })
        FilterChip(goal != null && goal !in listOf(60, 90, 120, 180, 240), { custom = true }, { Text(Copy.OTHER) })
        FilterChip(goal == null, { onSet(null, false) }, { Text(Copy.NO_LIMIT) })
    }
    Text(Copy.W_TOTAL_HELP, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
    if (goal != null && avgCountedMin != null && avgCountedMin > goal + 5) {
        CardBox(Modifier.padding(vertical = 8.dp)) {
            Row2(Copy.W_STEP_TITLE, Copy.stepToward(avgCountedMin, goal)) {
                Switch(stepDown, { onSet(goal, it) })
            }
        }
    }
    if (custom) NumberDialog(Copy.DAILY_TOTAL, goal ?: 120, 15..600, 15, { Copy.minutes(it.toLong()) }, null, { custom = false }) {
        onSet(it, stepDown); custom = false
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LockdownPage(rules: Rules, onSet: (Lockdown) -> Unit) {
    val l = rules.lockdown
    var times by remember { mutableStateOf(false) }
    ScreenTitle(Copy.W_LOCKDOWN_TITLE, Copy.W_LOCKDOWN_SUB)
    CardBox(Modifier.padding(vertical = 8.dp)) {
        Row2(Copy.TURN_ON_SLEEP_LOCKDOWN, Copy.ONLY_ESSENTIAL_APPS_OPEN_DURING) { Switch(l.enabled, { onSet(l.copy(enabled = it)) }) }
        if (l.enabled) {
            LineDivider()
            Row2(Copy.W_BEDTIME, Copy.span(l.window.start, l.window.end), Palette.Accent, onClick = { times = true })
            LineDivider()
            Column(Modifier.padding(16.dp)) {
                Text(Copy.DAYS)
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (d in 1..7) {
                        FilterChip(d in l.days, { onSet(l.copy(days = if (d in l.days) l.days - d else l.days + d)) }, { Text(Copy.dayLetters[d - 1]) })
                    }
                }
            }
        }
    }
    val essential = rules.groups.values.filter { it.rules.group == Group.Essential }.map { it.name }
    InfoNote(if (essential.isEmpty()) Copy.W_LOCKDOWN_NO_ESSENTIAL else Copy.stillOpen(essential))
    if (times) WindowDialog(Copy.W_BEDTIME, l.window.start, l.window.end, { times = false }) { s, e ->
        if (s != e) onSet(l.copy(window = TimeWindow(s, e)))
        times = false
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverridesPage(o: OverrideSettings, onSet: (OverrideSettings) -> Unit) {
    ScreenTitle(Copy.W_OVERRIDES_TITLE, Copy.W_OVERRIDES_SUB)
    SectionLabel(Copy.OVERRIDES_EACH_WEEK)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (n in listOf(1, 2, 3, 5, 7)) FilterChip(o.weeklyBudget == n, { onSet(o.copy(weeklyBudget = n)) }, { Text("$n") })
        FilterChip(o.weeklyBudget == null, { onSet(o.copy(weeklyBudget = null)) }, { Text(Copy.NO_LIMIT) })
    }
    SectionLabel(Copy.WAYS_TO_EARN_ONE)
    CardBox {
        ChallengeKind.entries.forEachIndexed { i, k ->
            if (i > 0) LineDivider()
            Row2(Copy.challengeName(k), Copy.challengeHint(k, o)) {
                Checkbox(k in o.kinds, { onSet(o.copy(kinds = if (it) o.kinds + k else o.kinds - k)) })
            }
        }
    }
    InfoNote(Copy.W_OVERRIDES_NOTE)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeedPage(delayMin: Int, grace: Boolean, onDelay: (Int) -> Unit, onGrace: (Boolean) -> Unit) {
    ScreenTitle(Copy.W_SPEED_TITLE, Copy.W_SPEED_SUB)
    Text(Copy.W_SPEED_HELP, color = Palette.Muted, modifier = Modifier.padding(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (m in Core.DELAY_CHOICES) FilterChip(delayMin == m, { onDelay(m) }, { Text(Copy.minutes(m.toLong())) })
    }
    CardBox(Modifier.padding(vertical = 12.dp)) {
        Row2(Copy.W_GRACE_TITLE, Copy.W_GRACE_HELP) { Switch(grace, onGrace) }
    }
    InfoNote(Copy.W_SPEED_NOTE)
}

@Composable
fun DonePage(rules: Rules) {
    ScreenTitle(Copy.W_DONE_TITLE, Copy.W_DONE_SUB)
    CardBox(Modifier.padding(vertical = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (line in Copy.setupSummary(rules)) Text("• $line")
        }
    }
    InfoNote(if (rules.grace) Copy.W_DONE_GRACE else Copy.looserWait(rules.loosenDelayMin))
}

/**
 * Shows your apps one at a time. Tap a group, make a new one, or choose No group, and the next app comes up.
 * [queue] is fixed when you start, so moving an app doesn't change the order.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SortOneByOne(
    queue: List<String>, rules: Rules, apps: List<AppInfo>, avg: Map<String, Long>,
    onDone: (handled: Int) -> Unit, onPick: (pkg: String, groupId: String?) -> Unit, onNew: (pkg: String, name: String) -> Unit,
    start: Int = 0,
) {
    var i by remember { mutableStateOf(start) }
    var naming by remember { mutableStateOf(false) }
    if (i >= queue.size) { LaunchedEffect(Unit) { onDone(queue.size) }; return }
    val pkg = queue[i]
    val label = apps.firstOrNull { it.pkg == pkg }?.label ?: pkg
    val now = rules.groupOf(pkg)
    val next = { i += 1 }
    Column(Modifier.fillMaxSize()) {
        LinearProgressIndicator(progress = { i / queue.size.toFloat() }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            ScreenTitle(Copy.SORT_TITLE, Copy.sortProgress(i + 1, queue.size), onBack = { onDone(i) })
            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AppIcon(pkg, 72.dp)
                Text(label, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 12.dp))
                avg[pkg]?.takeIf { it > 0 }?.let { Text(Copy.perDay(it), color = Palette.Muted) }
                Text(now?.let { Copy.inGroup(it.second.name) } ?: Copy.W_NOT_IN_GROUP, color = Palette.Accent,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
            }
            Text(Copy.PUT_IT_IN, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            for ((kind, list) in rules.groupsByRule()) {
                SectionLabel(groupLabel(kind))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((id, g) in list) FilterChip(now?.first == id, { onPick(pkg, id); next() }, { Text(g.name) })
                }
            }
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({ naming = true }, { Text(Copy.ADD_A_GROUP) })
                FilterChip(now == null, { onPick(pkg, null); next() }, { Text(Copy.NO_GROUP) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton({ if (i > 0) i -= 1 else onDone(0) }) { Text(Copy.BACK) }
            Spacer(Modifier.weight(1f))
            TextButton({ onDone(i) }) { Text(Copy.SORT_STOP) }
            Button(next) { Text(if (now == null) Copy.SKIP else Copy.KEEP) }
        }
    }
    if (naming) RenameDialog("", { naming = false }, title = Copy.NEW_GROUP) { name ->
        onNew(pkg, name); naming = false; next()
    }
}

/** Puts [pkg] in group [id], or takes it out of its group when [id] is null. */
fun sortInto(context: android.content.Context, rules: Rules, pkg: String, id: String?) {
    val now = rules.groupOf(pkg)
    when {
        id == null && now != null -> context.edit(Edit.SetGroup(now.first, now.second.copy(apps = now.second.apps - pkg)))
        id != null -> rules.groups[id]?.let { g -> context.edit(Edit.SetGroup(id, g.copy(apps = g.apps + pkg))) }
    }
}

/** Sorts apps you installed after setup, one at a time. */
@Composable
fun SortNewAppsScreen(avg: Map<String, Long>, back: () -> Unit) {
    val context = LocalContext.current
    val state = rememberState()
    val apps = rememberApps()
    // Keep the list fixed while you sort, so apps don't jump as they leave the queue.
    val queue = remember { state.newApps }
    if (queue.isEmpty()) { LaunchedEffect(Unit) { back() }; return }
    SortOneByOne(queue, state.rules, apps, avg,
        onDone = { handled ->
            val done = queue.take(handled).toSet()
            if (done.isNotEmpty()) context.engine.send { Event.NewAppsSorted(done, it) }
            back()
        },
        onPick = { pkg, id -> sortInto(context, state.rules, pkg, id) },
        onNew = { pkg, name -> context.edit(Edit.SetGroup(Clusters.newId(state.rules.groups.keys), AppGroup(name, setOf(pkg)))) })
}

/** A sheet that slides up to pick a group for one app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupPickerSheet(
    pkg: String, label: String, avgMs: Long?, rules: Rules,
    onDismiss: () -> Unit, onPick: (groupId: String?) -> Unit, onNew: (name: String) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        GroupPicker(pkg, label, avgMs, rules, onPick, onNew)
    }
}

/** The list inside [GroupPickerSheet]: the app at the top, then every group, then "+ Add a group." */
@Composable
fun GroupPicker(pkg: String, label: String, avgMs: Long?, rules: Rules, onPick: (groupId: String?) -> Unit, onNew: (name: String) -> Unit) {
    var naming by remember { mutableStateOf(false) }
    val now = rules.groupOf(pkg)?.first
    val sections = rules.groupsByRule()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(pkg, 44.dp)
            Column(Modifier.padding(start = 12.dp)) {
                Text(Copy.putInGroup(label), style = MaterialTheme.typography.titleMedium)
                avgMs?.takeIf { it > 0 }?.let { Text(Copy.perDay(it), color = Palette.Muted, style = MaterialTheme.typography.bodySmall) }
            }
        }
        HorizontalDivider(color = Palette.Line)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            for ((kind, list) in sections) {
            item(key = "h$kind") { SectionLabel(groupLabel(kind), Modifier.padding(start = 12.dp, top = 8.dp)) }
            items(list, key = { it.first }) { (id, g) ->
                Row(Modifier.fillMaxWidth().clickable { onPick(id) }.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(g.name, fontWeight = FontWeight.SemiBold)
                        Text(Copy.groupSummary(g.rules, g.mode, g.apps.size), color = Palette.Muted,
                            style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        if (g.apps.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            g.apps.take(6).forEach { AppIcon(it, 20.dp) }
                            if (g.apps.size > 6) Text("+${g.apps.size - 6}", color = Palette.Dim, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (now == id) Text("✓", color = Palette.Accent, style = MaterialTheme.typography.titleMedium)
                    else Text("›", color = Palette.Dim)
                }
                HorizontalDivider(color = Palette.Line, modifier = Modifier.padding(horizontal = 20.dp))
            }
            }
            item {
                Row(Modifier.fillMaxWidth().clickable { naming = true }.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(Copy.ADD_A_GROUP, color = Palette.Accent, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
    if (naming) RenameDialog("", { naming = false }, title = Copy.NEW_GROUP) { name -> naming = false; onNew(name) }
}

