package app.controlme.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

enum class WStep { Welcome, Permissions, Usage, Groups, Parts, Total, Lockdown, Overrides, Speed, Done }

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
    var part by remember { mutableStateOf<PartPick?>(null) }
    var sorting by remember { mutableStateOf<List<String>?>(null) }
    var suggested by rememberSaveable { mutableStateOf(state.rules.groups.isNotEmpty()) }
    var usageOn by remember { mutableStateOf(UsageHistory.hasAccess(context)) }
    LifecycleResumeEffect(Unit) {
        usageOn = UsageHistory.hasAccess(context)
        onRefresh()
        onPauseOrDispose { }
    }
    val avg = rememberUsageAverages(usageOn)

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
        return SortOneByOne(queue, state.rules, apps, avg, onDone = { sorting = null })
    }
    editing?.let { id ->
        BackHandler { editing = null }
        return GroupScreen(id, back = { editing = null }, avg = avg)
    }
    part?.let { p ->
        BackHandler { part = null }
        return FeedScreen(p.feed, back = { part = null })
    }
    val prev = WStep.entries.getOrNull(step.ordinal - 1)
    val next = WStep.entries.getOrNull(step.ordinal + 1)
    if (prev != null) BackHandler { step = prev }
    val today = Time.day(engine.time(), engine.env.zone)
    val avgMin = if (avg.isEmpty()) null else (Summary.avgCounted(state.rules, engine.env, avg) / Time.MINUTE).toInt()

    SetupFrame(step.ordinal / (WStep.entries.size - 1f), buttons = {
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
    }) {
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
            }, onOpen = { editing = it })
            WStep.Parts -> {
                ScreenTitle(Copy.PARTS_TITLE, Copy.PARTS_SUB)
                PartsList(state.rules, apps, onOpen = { part = PartPick(it) }, onEdit = context::edit)
            }
            WStep.Total -> TotalPage(state.rules, avgMin) { goal, stepDown ->
                context.edit(Edit.SetDailyTotal(goal))
                context.edit(Edit.SetTotalPlan(if (stepDown && goal != null && avgMin != null) StepDown.toward(avgMin, goal, today) else null))
            }
            WStep.Lockdown -> LockdownPage(state.rules) { context.edit(Edit.SetLockdown(it)) }
            WStep.Overrides -> OverridesPage(state.rules.overrides) { context.edit(Edit.SetOverrides(it)) }
            WStep.Speed -> SpeedPage(state.rules.loosenDelayMin, state.rules.grace,
                onDelay = { context.edit(Edit.SetLoosenDelay(it)) }, onGrace = { context.edit(Edit.SetGrace(it)) })
            WStep.Done -> DonePage(state.rules)
        }
        Gap(24.dp)
    }
}

/** How far you are at the top, a page that scrolls, and buttons that stay at the bottom. */
@Composable
private fun SetupFrame(progress: Float, buttons: @Composable RowScope.() -> Unit, page: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), content = page)
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, content = buttons)
    }
}

private val GOALS = listOf(60, 90, 120, 180, 240)

/** A feed picked to edit. Null means all feeds together. */
private class PartPick(val feed: Feed?)

@Composable
fun WelcomePage() {
    ScreenTitle(Copy.W_WELCOME_TITLE, Copy.W_WELCOME_SUB)
    PaddedCard(Modifier.padding(vertical = 8.dp), gap = 10.dp) {
        Copy.W_WELCOME_POINTS.forEachIndexed { i, t ->
            Row {
                Text("${i + 1}", color = Palette.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                Text(t)
            }
        }
    }
    InfoNote(Copy.W_WELCOME_NOTE)
}

@Composable
fun UsagePage(on: Boolean, avgCountedMs: Long?, onAllow: () -> Unit) {
    ScreenTitle(Copy.W_USAGE_TITLE, Copy.W_USAGE_SUB)
    PaddedCard(Modifier.padding(vertical = 8.dp)) {
        Text(Copy.W_USAGE_WHY, color = Palette.Muted)
        Gap()
        if (on) {
            Text(Copy.ON, color = Palette.Ok)
            if (avgCountedMs != null && avgCountedMs > 0) {
                Text(Copy.youUseAbout(avgCountedMs), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            }
        } else {
            OutlinedButton(onAllow) { Text(Copy.W_USAGE_ALLOW) }
            Hint(Copy.W_USAGE_HOW, Modifier.padding(top = 8.dp))
        }
    }
    InfoNote(Copy.W_USAGE_OPTIONAL)
}

@Composable
fun GroupsPage(rules: Rules, apps: List<AppInfo>, avg: Map<String, Long>, onSort: (onlyLoose: Boolean) -> Unit, onOpen: (groupId: String) -> Unit) {
    val context = LocalContext.current
    var assigning by remember { mutableStateOf<AppInfo?>(null) }
    ScreenTitle(Copy.W_GROUPS_TITLE, Copy.W_GROUPS_SUB)
    val loose = apps.filter { rules.groupOf(it.pkg) == null }.sortedByDescending { avg[it.pkg] ?: 0L }
    PaddedCard(Modifier.padding(vertical = 6.dp)) {
        Text(Copy.SORT_TITLE, style = MaterialTheme.typography.titleMedium)
        Hint(Copy.SORT_HELP, Modifier.padding(vertical = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ onSort(false) }, enabled = apps.isNotEmpty()) { Text(Copy.sortAll(apps.size)) }
            if (loose.isNotEmpty()) OutlinedButton({ onSort(true) }) { Text(Copy.sortLoose(loose.size)) }
        }
    }
    for ((kind, list) in rules.groupsByRule()) {
        KindHeader(kind, list.size)
        for ((id, g) in list) GroupCard(g, avg, { onOpen(id) })
    }
    TextButton({ onOpen(context.addGroup(Copy.NEW_GROUP)) }) { Text(Copy.ADD_A_GROUP) }

    if (loose.isNotEmpty()) {
        SectionLabel(Copy.W_NOT_IN_GROUP)
        Hint(Copy.W_NOT_IN_GROUP_HELP, Modifier.padding(horizontal = 8.dp))
        RowsCard(Modifier.padding(vertical = 8.dp)) {
            for (a in loose) {
                Row(Modifier.fillMaxWidth().clickable { assigning = a }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(a.pkg, 28.dp)
                    Text(a.label, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                    avg[a.pkg]?.let { Hint(Copy.perDay(it)) }
                    Hint("  ${Copy.W_PUT_IN_GROUP}", color = Palette.Accent)
                }
            }
        }
    }

    assigning?.let { a ->
        ModalBottomSheet({ assigning = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Palette.Surface) {
            GroupPicker(a.pkg, a.label, avg[a.pkg], rules,
                onPick = { id -> context.moveApp(a.pkg, id); assigning = null },
                onNew = { name -> context.addGroup(name, setOf(a.pkg)); assigning = null })
        }
    }
}

@Composable
fun TotalPage(rules: Rules, avgCountedMin: Int?, onSet: (goal: Int?, stepDown: Boolean) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    val goal = rules.totalPlan?.floorMin ?: rules.dailyTotalMin
    val stepDown = rules.totalPlan != null
    ScreenTitle(Copy.W_TOTAL_TITLE, Copy.W_TOTAL_SUB)
    if (avgCountedMin != null && avgCountedMin > 0) {
        Text(Copy.youUseAbout(avgCountedMin * Time.MINUTE), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp))
    }
    Chips {
        for (m in GOALS) Chip(Copy.minutes(m), goal == m) { onSet(m, stepDown) }
        Chip(Copy.OTHER, goal != null && goal !in GOALS) { custom = true }
        Chip(Copy.NO_LIMIT, goal == null) { onSet(null, false) }
    }
    Hint(Copy.W_TOTAL_HELP, Modifier.padding(8.dp))
    if (goal != null && avgCountedMin != null && avgCountedMin > goal + 5) {
        CardBox(Modifier.padding(vertical = 8.dp)) {
            SwitchRow(Copy.W_STEP_TITLE, Copy.stepToward(avgCountedMin, goal), stepDown) { onSet(goal, it) }
        }
    }
    if (custom) NumberDialog(Copy.DAILY_TOTAL, goal ?: 120, 15..600, 15, Copy::minutes, onDismiss = { custom = false }) { onSet(it, stepDown) }
}

@Composable
fun LockdownPage(rules: Rules, onSet: (Lockdown) -> Unit) {
    val l = rules.lockdown
    ScreenTitle(Copy.SLEEP_LOCKDOWN, Copy.W_LOCKDOWN_SUB)
    RowsCard(Modifier.padding(vertical = 8.dp)) {
        LockdownSwitch(l, onSet = onSet)
        if (l.enabled) {
            WindowRow(Copy.W_BEDTIME, l.window) { onSet(l.copy(window = it)) }
            Column(Modifier.padding(16.dp)) {
                Text(Copy.DAYS)
                Chips(Modifier.padding(top = 8.dp), gap = 6.dp) {
                    for (d in 1..7) Chip(Copy.dayLetters[d - 1], d in l.days) { onSet(l.copy(days = l.days.toggle(d))) }
                }
            }
        }
    }
    val essential = rules.groups.values.filter { it.rules.group == Group.Essential }.map { it.name }
    InfoNote(if (essential.isEmpty()) Copy.W_LOCKDOWN_NO_ESSENTIAL else Copy.stillOpen(essential))
}

@Composable
fun OverridesPage(o: OverrideSettings, onSet: (OverrideSettings) -> Unit) {
    ScreenTitle(Copy.W_OVERRIDES_TITLE, Copy.W_OVERRIDES_SUB)
    for (b in Bank.entries) {
        val budget = o.budget(b)
        val pick: (Int?) -> Unit = { onSet(o.withBudget(b, it)) }
        SectionLabel(Copy.eachWeek(b))
        Hint(Copy.bankHelp(b), Modifier.padding(horizontal = 8.dp))
        Chips {
            for (n in setOfNotNull(1, 2, 3, 5, 7, budget).sorted()) Chip("$n", budget == n) { pick(n) }
            Chip(Copy.NO_LIMIT, budget == null) { pick(null) }
        }
    }
    SectionLabel(Copy.WAYS_TO_EARN_ONE)
    RowsCard {
        for (k in ChallengeKind.entries) {
            SettingRow(Copy.challengeName(k), Copy.challengeHint(k, o)) {
                Checkbox(k in o.kinds, { onSet(o.copy(kinds = o.kinds.toggle(k))) })
            }
        }
    }
    InfoNote(Copy.W_OVERRIDES_NOTE)
}

@Composable
fun SpeedPage(delayMin: Int, grace: Boolean, onDelay: (Int) -> Unit, onGrace: (Boolean) -> Unit) {
    ScreenTitle(Copy.W_SPEED_TITLE, Copy.W_SPEED_SUB)
    Text(Copy.W_SPEED_HELP, color = Palette.Muted, modifier = Modifier.padding(8.dp))
    Chips { for (m in Core.DELAY_CHOICES) Chip(Copy.minutes(m), delayMin == m) { onDelay(m) } }
    CardBox(Modifier.padding(vertical = 12.dp)) {
        SwitchRow(Copy.W_GRACE_TITLE, Copy.W_GRACE_HELP, grace, onToggle = onGrace)
    }
    InfoNote(Copy.W_SPEED_NOTE)
}

@Composable
fun DonePage(rules: Rules) {
    ScreenTitle(Copy.W_DONE_TITLE, Copy.W_DONE_SUB)
    PaddedCard(Modifier.padding(vertical = 8.dp), gap = 8.dp) { for (line in Copy.setupSummary(rules)) Text("• $line") }
    InfoNote(if (rules.grace) Copy.W_DONE_GRACE else Copy.looserWait(rules.loosenDelayMin))
}

/**
 * Shows your apps one at a time. Tap a group, make a new one, or choose No group, and the next app comes up.
 * [queue] is fixed when you start, so moving an app doesn't change the order.
 */
@Composable
fun SortOneByOne(queue: List<String>, rules: Rules, apps: List<AppInfo>, avg: Map<String, Long>, onDone: (handled: Int) -> Unit) {
    val context = LocalContext.current
    var i by remember { mutableIntStateOf(0) }
    var naming by remember { mutableStateOf(false) }
    if (i >= queue.size) { LaunchedEffect(Unit) { onDone(queue.size) }; return }
    val pkg = queue[i]
    val label = apps.firstOrNull { it.pkg == pkg }?.label ?: pkg
    val now = rules.groupOf(pkg)
    val next = { i += 1 }
    val moveTo: (String?) -> Unit = { context.moveApp(pkg, it); next() }
    SetupFrame(i / queue.size.toFloat(), buttons = {
        OutlinedButton({ if (i > 0) i -= 1 else onDone(0) }) { Text(Copy.BACK) }
        Spacer(Modifier.weight(1f))
        TextButton({ onDone(i) }) { Text(Copy.SORT_STOP) }
        Button(next) { Text(if (now == null) Copy.SKIP else Copy.KEEP) }
    }) {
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
            KindHeader(kind, list.size)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((id, g) in list) Chip(g.name, now?.first == id) { moveTo(id) }
            }
        }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip({ naming = true }, { Text(Copy.ADD_A_GROUP) })
            Chip(Copy.NO_GROUP, now == null) { moveTo(null) }
        }
    }
    if (naming) RenameDialog("", { naming = false }, title = Copy.NEW_GROUP) { name -> context.addGroup(name, setOf(pkg)); next() }
}

/** Sorts apps you installed after setup, one at a time. */
@Composable
fun SortNewAppsScreen(avg: Map<String, Long>, back: () -> Unit) {
    val context = LocalContext.current
    val state = rememberState()
    // Keep the list fixed while you sort, so apps don't jump as they leave the queue.
    val queue = remember { state.newApps }
    if (queue.isEmpty()) { LaunchedEffect(Unit) { back() }; return }
    SortOneByOne(queue, state.rules, rememberApps(), avg) { handled ->
        val done = queue.take(handled).toSet()
        if (done.isNotEmpty()) context.engine.send { Event.NewAppsSorted(done, it) }
        back()
    }
}

/** Picks a group for one app: the app at the top, then every group, then "+ Add a group." */
@Composable
fun GroupPicker(pkg: String, label: String, avgMs: Long?, rules: Rules, onPick: (groupId: String) -> Unit, onNew: (name: String) -> Unit) {
    var naming by remember { mutableStateOf(false) }
    val now = rules.groupOf(pkg)?.first
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(pkg, 44.dp)
            Column(Modifier.padding(start = 12.dp)) {
                Text(Copy.putInGroup(label), style = MaterialTheme.typography.titleMedium)
                avgMs?.takeIf { it > 0 }?.let { Hint(Copy.perDay(it)) }
            }
        }
        HorizontalDivider(color = Palette.Line)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            for ((kind, list) in rules.groupsByRule()) {
                item(key = "h$kind") { KindHeader(kind, list.size, Modifier.padding(horizontal = 16.dp)) }
                items(list, key = { it.first }) { (id, g) ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(id) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(g.name, fontWeight = FontWeight.SemiBold)
                            Hint(Copy.groupSummary(g.rules, g.mode, g.apps.size), maxLines = 2)
                            IconRow(g.apps.toList(), 6, 20.dp, Modifier.padding(top = 6.dp))
                        }
                        if (now == id) Text("✓", color = Palette.Accent, style = MaterialTheme.typography.titleMedium)
                        else Chevron()
                    }
                    HorizontalDivider(color = Palette.Line, modifier = Modifier.padding(horizontal = 20.dp))
                }
            }
            item {
                Row(Modifier.fillMaxWidth().clickable { naming = true }.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(Copy.ADD_A_GROUP, color = Palette.Accent, fontWeight = FontWeight.SemiBold)
                }
                Gap(16.dp)
            }
        }
    }
    if (naming) RenameDialog("", { naming = false }, title = Copy.NEW_GROUP, onSet = onNew)
}
