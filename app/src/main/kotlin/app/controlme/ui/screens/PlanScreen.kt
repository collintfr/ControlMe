package app.controlme.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.engine
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

private enum class PlanPicker { Start, Amount, Weeks, Floor, Day, Pause }

/** With [pkg] null, shows your daily total plan and a list of app plans. With a [pkg], edits that app's plan. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(pkg: String?, go: (Route) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val state = rememberState()
    val now = rememberNow()
    val today = Time.day(now, context.engine.env.zone)
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        if (pkg != null) {
            val label = remember(pkg) { context.catalog.label(pkg) }
            ScreenTitle(Copy.STEP_DOWN_PLAN, label, onBack = back)
            val plan = state.rules.appPlans[pkg]
            PlanEditor(plan, state.plans[Limits.appKey(pkg)], today, state.rules.app(pkg).dailyLimitMin ?: 60) {
                context.edit(Edit.SetAppPlan(pkg, it))
            }
            PendingCards(state.pending.filter { it.edit.key == "appPlan:$pkg" })
            Spacer(Modifier.height(12.dp))
            WaitNote(state)
            Spacer(Modifier.height(24.dp))
            return@Column
        }
        ScreenTitle(Copy.PLAN)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            listOf(Copy.DAILY_TOTAL, Copy.EACH_APP).forEachIndexed { i, t ->
                SegmentedButton(tab == i, { tab = i }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(t) }
            }
        }
        if (tab == 0) {
            var pick by remember { mutableStateOf(false) }
            if (state.rules.totalPlan == null) {
                CardBox(onClick = { pick = true }) {
                    Row2(Copy.DAILY_TOTAL, state.rules.dailyTotalMin?.let { "${Copy.minutes(it.toLong())} a day" } ?: Copy.NO_LIMIT, Palette.Accent)
                }
                Spacer(Modifier.height(12.dp))
            }
            PlanEditor(state.rules.totalPlan, state.plans[Limits.TOTAL_KEY], today, state.rules.dailyTotalMin ?: 180) {
                context.edit(Edit.SetTotalPlan(it))
            }
            PendingCards(state.pending.filter { it.edit.key == "totalPlan" || it.edit.key == "total" })
            if (pick) NumberDialog(Copy.DAILY_TOTAL, state.rules.dailyTotalMin, 15..720, 15, { Copy.minutes(it.toLong()) }, Copy.NO_LIMIT, { pick = false }) {
                context.edit(Edit.SetDailyTotal(it)); pick = false
            }
        } else {
            val controlled = state.rules.apps.filterValues { it.group == Group.Controlled }.keys.sortedBy { context.catalog.label(it) }
            if (controlled.isEmpty()) Text(Copy.SET_AN_APP_TO_CONTROLLED, color = Palette.Muted, modifier = Modifier.padding(8.dp))
            CardBox {
                controlled.forEachIndexed { i, p ->
                    if (i > 0) LineDivider()
                    val plan = state.rules.appPlans[p]
                    val sub = plan?.let {
                        val lim = StepDown.limitOn(it, today, state.plans[Limits.appKey(p)])
                        Copy.planNow(lim, it.floorMin)
                    } ?: Copy.NO_PLAN
                    Row2(context.catalog.label(p), sub, onClick = { go(Route.AppPlan(p)) }) { AppIcon(p, 28.dp) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        WaitNote(state)
        Spacer(Modifier.height(24.dp))
    }
}

private enum class StepKind(val title: String, val help: String) {
    Percent(Copy.STEP_PERCENT, Copy.STEP_PERCENT_HELP),
    Minutes(Copy.STEP_MINUTES, Copy.STEP_MINUTES_HELP),
    Pace(Copy.STEP_PACE, Copy.STEP_PACE_HELP),
}

private fun kindOf(a: StepAmount) = when (a) {
    is StepAmount.Percent -> StepKind.Percent
    is StepAmount.Minutes -> StepKind.Minutes
    StepAmount.Pace -> StepKind.Pace
}

private fun firstAmount(k: StepKind) = when (k) {
    StepKind.Percent -> StepAmount.Percent(10)
    StepKind.Minutes -> StepAmount.Minutes(15)
    StepKind.Pace -> StepAmount.Pace
}

@Composable
private fun StepKindPicker(current: StepKind, onPick: (StepKind) -> Unit) {
    StepKind.entries.forEachIndexed { i, k ->
        if (i > 0) LineDivider()
        Row(Modifier.fillMaxWidth().clickable { if (k != current) onPick(k) }.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            RadioButton(k == current, { if (k != current) onPick(k) })
            Column(Modifier.padding(start = 4.dp, end = 8.dp)) {
                Text(k.title, fontWeight = FontWeight.SemiBold)
                Text(k.help, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun PlanEditor(plan: StepDownPlan?, record: PlanRecord?, today: Int, startDefault: Int, onChange: (StepDownPlan?) -> Unit) {
    if (plan == null) {
        var kind by rememberSaveable { mutableStateOf(StepKind.Percent) }
        CardBox {
            Column(Modifier.padding(16.dp)) {
                Text(Copy.STEP_DOWN_A_LITTLE_EACH, fontWeight = FontWeight.SemiBold)
                Text(Copy.YOUR_LIMIT_DROPS_ON_THE,
                    color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
            LineDivider()
            StepKindPicker(kind) { kind = it }
            Button({
                onChange(StepDownPlan(startDefault, today, firstAmount(kind), (startDefault / 2).coerceAtLeast(15), Time.dow(today + 1), 3))
            }, Modifier.padding(16.dp)) { Text(Copy.START_A_PLAN) }
        }
        Spacer(Modifier.height(12.dp))
        InfoNote(Copy.PLAN_ONE_CUT)
        return
    }
    var pick by remember { mutableStateOf<PlanPicker?>(null) }
    val weeks = Summary.planWeeks(plan, record, today)
    val limitNow = StepDown.limitOn(plan, today, record)
    val finish = StepDown.finishDay(plan, record, today)
    val pace = plan.amount == StepAmount.Pace
    // Every change starts from the limit you have now, so it only affects the steps ahead.
    val change = { f: (StepDownPlan) -> StepDownPlan -> onChange(f(StepDown.fromToday(plan, record, today))); pick = null }
    CardBox {
        Column(Modifier.padding(16.dp)) {
            Text(Copy.DAILY_LIMIT_BY_WEEK, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            PlanChart(weeks, today, plan.floorMin)
            if (pace) Text(Copy.PACE_CHART_NOTE, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
    val next = StepDown.nextStep(plan, today, record)
    if (next != null) {
        val (d, m) = next
        Column(Modifier.padding(vertical = 12.dp)) {
            Text(if (pace) Copy.planNextStepAtMost(d, m) else Copy.planNextStep(d, m), color = Palette.Accent, fontWeight = FontWeight.SemiBold)
            if (finish != null) Text(if (pace) Copy.finishBy(finish, plan.floorMin) else Copy.finishOn(finish, plan.floorMin), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        }
    } else if (limitNow <= plan.floorMin) {
        Text(Copy.YOU_VE_REACHED_YOUR_STOPPING, color = Palette.Ok, modifier = Modifier.padding(vertical = 12.dp))
    }
    SectionLabel(Copy.HOW_TO_STEP_DOWN)
    CardBox { StepKindPicker(kindOf(plan.amount)) { k -> change { it.copy(amount = firstAmount(k)) } } }
    Spacer(Modifier.height(12.dp))
    val weeksLeft = finish?.let { (it - today + 6) / 7 }?.coerceAtLeast(1)
    CardBox {
        Row2(Copy.START_AT, "${Copy.minutes(plan.startMin.toLong())} a day", onClick = { pick = PlanPicker.Start })
        LineDivider()
        when (val a = plan.amount) {
            is StepAmount.Percent -> { Row2(Copy.STEP_DOWN_BY, Copy.eachWeek("${a.pct}%"), onClick = { pick = PlanPicker.Amount }); LineDivider() }
            is StepAmount.Minutes -> {
                Row2(Copy.STEP_DOWN_BY, Copy.eachWeek(Copy.minutes(a.min.toLong())), onClick = { pick = PlanPicker.Amount })
                LineDivider()
                if (weeksLeft != null && next != null) { Row2(Copy.FINISH_IN, Copy.weeks(weeksLeft), onClick = { pick = PlanPicker.Weeks }); LineDivider() }
            }
            StepAmount.Pace -> {}
        }
        Row2(Copy.STOP_AT, "${Copy.minutes(plan.floorMin.toLong())} a day", onClick = { pick = PlanPicker.Floor })
        LineDivider()
        Row2(Copy.STEP_DOWN_DAY, Copy.dayNames[plan.stepDow - 1], onClick = { pick = PlanPicker.Day })
    }
    Spacer(Modifier.height(12.dp))
    CardBox {
        val n = plan.pauseIfOverDays
        Row2(Copy.PAUSE_IF_I_GO_OVER, n?.let { Copy.pauseHelp(it) } ?: Copy.KEEP_STEPPING_DOWN_EVEN_IF,
            onClick = if (n != null) ({ pick = PlanPicker.Pause }) else null) {
            Switch(n != null, { on -> change { it.copy(pauseIfOverDays = if (on) 3 else null) } })
        }
    }
    TextButton({ onChange(null) }, Modifier.padding(top = 8.dp)) { Text(Copy.STOP_THIS_PLAN, color = Palette.Muted) }

    val close = { pick = null }
    when (pick) {
        PlanPicker.Start -> NumberDialog(Copy.START_AT, plan.startMin, 15..720, 5, { Copy.minutes(it.toLong()) }, null, close) { v ->
            change { it.copy(startMin = v!!) }
        }
        PlanPicker.Amount -> when (val a = plan.amount) {
            is StepAmount.Percent -> NumberDialog(Copy.STEP_DOWN_BY, a.pct, 1..50, 1, { Copy.eachWeek("$it%") }, null, close) { v ->
                change { it.copy(amount = StepAmount.Percent(v!!)) }
            }
            is StepAmount.Minutes -> NumberDialog(Copy.STEP_DOWN_BY, a.min, 1..120, 1, { Copy.eachWeek(Copy.minutes(it.toLong())) }, null, close) { v ->
                change { it.copy(amount = StepAmount.Minutes(v!!)) }
            }
            StepAmount.Pace -> {}
        }
        PlanPicker.Weeks -> NumberDialog(Copy.FINISH_IN, weeksLeft, 1..52, 1, {
            "${Copy.weeks(it)} · ${Copy.eachWeek(Copy.minutes(StepDown.minutesFor(limitNow, plan.floorMin, it).toLong()))}"
        }, null, close) { v ->
            change { it.copy(amount = StepAmount.Minutes(StepDown.minutesFor(limitNow, it.floorMin, v!!))) }
        }
        PlanPicker.Floor -> NumberDialog(Copy.STOP_AT, plan.floorMin, 0..600, 5, { Copy.minutes(it.toLong()) }, null, close) { v ->
            change { it.copy(floorMin = v!!) }
        }
        PlanPicker.Day -> NumberDialog(Copy.STEP_DOWN_DAY, plan.stepDow, 1..7, 1, { Copy.dayNames[it - 1] }, null, close) { v ->
            change { it.copy(stepDow = v!!) }
        }
        PlanPicker.Pause -> NumberDialog(Copy.PAUSE_AFTER_THIS_MANY_DAYS, plan.pauseIfOverDays, 1..7, 1, { "$it days" }, null, close) { v ->
            change { it.copy(pauseIfOverDays = v) }
        }
        null -> {}
    }
}

@Composable
private fun PlanChart(weeks: List<Pair<Int, Int>>, today: Int, floor: Int) {
    val max = (weeks.maxOfOrNull { it.second } ?: 60).coerceAtLeast(60).toFloat()
    val current = weeks.indexOfLast { it.first <= today }
    Canvas(Modifier.fillMaxWidth().height(160.dp).padding(top = 12.dp)) {
        val n = weeks.size.coerceAtLeast(1)
        val slot = size.width / n
        val barW = slot * 0.6f
        weeks.forEachIndexed { i, (_, lim) ->
            val h = size.height * lim / max
            val x = i * slot + (slot - barW) / 2
            val top = Offset(x, size.height - h)
            when {
                i < current -> drawRoundRect(Palette.AccentDark, top, Size(barW, h), CornerRadius(8f))
                i == current -> drawRoundRect(Palette.Accent, top, Size(barW, h), CornerRadius(8f))
                else -> drawRoundRect(Palette.Accent.copy(alpha = 0.6f), top, Size(barW, h), CornerRadius(8f),
                    style = Stroke(3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
            }
        }
        val fy = size.height - size.height * floor / max
        drawLine(Palette.Ok, Offset(0f, fy), Offset(size.width, fy), strokeWidth = 3f)
    }
    Row(Modifier.fillMaxWidth()) {
        weeks.forEachIndexed { i, _ ->
            Text("W${i + 1}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = if (i == current) Palette.Text else Palette.Dim, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
    Text(Copy.stopLine(floor), color = Palette.Ok, style = MaterialTheme.typography.bodySmall)
}
