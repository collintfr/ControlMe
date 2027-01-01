package app.controlme.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.core.State
import app.controlme.engine
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

/** With [pkg] null, shows your daily total plan and a list of app plans. With a [pkg], edits that app's plan. */
@Composable
fun PlanScreen(pkg: String?, go: (Route) -> Unit, back: () -> Unit) {
    val now = rememberState().rules
    val state = rememberPlanned()
    val today = Time.day(rememberNow(), LocalContext.current.engine.env.zone)
    var tab by rememberSaveable { mutableIntStateOf(0) }

    ScrollingScreen {
        if (pkg != null) AppPlan(pkg, state, now, today, back)
        else {
            ScreenTitle(Copy.PLAN)
            Tabs(listOf(Copy.DAILY_TOTAL, Copy.EACH_APP), tab, Modifier.padding(bottom = 12.dp)) { tab = it }
            if (tab == 0) TotalPlan(state, now, today) else AppPlans(state, now, today, go)
        }
        Gap()
        WaitNote()
    }
}

@Composable
private fun AppPlan(pkg: String, state: State, now: Rules, today: Int, back: () -> Unit) {
    val context = LocalContext.current
    ScreenTitle(Copy.STEP_DOWN_PLAN, remember(pkg) { context.catalog.label(pkg) }, onBack = back)
    Starts(state, { it.key == "appPlan:$pkg" }) { UntilHint(was(now.appPlans[pkg], state.rules.appPlans[pkg], Copy::planValue), Modifier.padding(start = 8.dp, bottom = 12.dp)) }
    PlanEditor(state.rules.appPlans[pkg], state.plans[Limits.appKey(pkg)], today, state.rules.app(pkg).dailyLimitMin ?: 60) {
        context.edit(Edit.SetAppPlan(pkg, it))
    }
    WaitingChanges(state) { it.key == "appPlan:$pkg" }
}

@Composable
private fun TotalPlan(state: State, now: Rules, today: Int) {
    val context = LocalContext.current
    val limit = state.rules.dailyTotalMin
    val setLimit: (Int?) -> Unit = { context.edit(Edit.SetDailyTotal(it)) }
    Starts(state, { it.key == "totalPlan" }) {
        UntilHint(was(now.totalPlan, state.rules.totalPlan, Copy::planValue), Modifier.padding(start = 8.dp, bottom = 12.dp))
    }
    if (state.rules.totalPlan == null) Starts(state, { it.key == "total" }) {
        CardBox {
            NumberRow(
                Copy.DAILY_TOTAL, limit, 15..720, 15, Copy::minutes, NoneChoice(Copy.NO_LIMIT) { setLimit(null) },
                sub = limit?.let(Copy::aDay) ?: Copy.NO_LIMIT,
                was = was(now.dailyTotalMin, limit) { it?.let(Copy::aDay) ?: Copy.NO_LIMIT }, onSet = setLimit,
            )
        }
        Gap()
    }
    PlanEditor(state.rules.totalPlan, state.plans[Limits.TOTAL_KEY], today, limit ?: 180) { context.edit(Edit.SetTotalPlan(it)) }
    WaitingChanges(state) { it.key == "totalPlan" || it.key == "total" }
}

@Composable
private fun AppPlans(state: State, now: Rules, today: Int, go: (Route) -> Unit) {
    val catalog = LocalContext.current.catalog
    val controlled = state.rules.apps.filter { (k, r) -> r.group == Group.Controlled && !Sites.isSite(k) }.keys.sortedBy(catalog::label)
    if (controlled.isEmpty()) Text(Copy.SET_AN_APP_TO_CONTROLLED, color = Palette.Muted, modifier = Modifier.padding(8.dp))
    RowsCard {
        for (pkg in controlled) {
            val sub = state.rules.appPlans[pkg]?.let { Copy.planNow(StepDown.limitOn(it, today, state.plans[Limits.appKey(pkg)]), it.floorMin) }
            Starts(state, { it.key == "appPlan:$pkg" }) {
                val was = was(now.appPlans[pkg], state.rules.appPlans[pkg], Copy::planValue)
                SettingRow(catalog.label(pkg), sub ?: Copy.NO_PLAN, onClick = { go(Route.AppPlan(pkg)) }, was = was) { AppIcon(pkg, 28.dp) }
            }
        }
    }
}

private enum class StepKind(val title: String, val help: String, val first: StepAmount) {
    Percent(Copy.STEP_PERCENT, Copy.STEP_PERCENT_HELP, StepAmount.Percent(10)),
    Minutes(Copy.STEP_MINUTES, Copy.STEP_MINUTES_HELP, StepAmount.Minutes(15)),
    Pace(Copy.STEP_PACE, Copy.STEP_PACE_HELP, StepAmount.Pace),
}

@Composable
private fun StepKindPicker(current: StepKind, onPick: (StepKind) -> Unit) {
    for (k in StepKind.entries) RadioRow(k.title, k.help, k == current) { if (k != current) onPick(k) }
}

@Composable
private fun PlanEditor(plan: StepDownPlan?, record: PlanRecord?, today: Int, startDefault: Int, onChange: (StepDownPlan?) -> Unit) {
    if (plan == null) return NewPlan { kind ->
        onChange(StepDownPlan(startDefault, today, kind.first, (startDefault / 2).coerceAtLeast(15), Time.dow(today + 1), 3))
    }
    val limitNow = StepDown.limitOn(plan, today, record)
    val finish = StepDown.finishDay(plan, record, today)
    val next = StepDown.nextStep(plan, today, record)
    val pace = plan.amount == StepAmount.Pace
    // Every change starts from the limit you have now, so it only affects the steps ahead.
    val change: (StepDownPlan.() -> StepDownPlan) -> Unit = { onChange(StepDown.fromToday(plan, record, today).it()) }

    PaddedCard {
        Hint(Copy.DAILY_LIMIT_BY_WEEK)
        PlanChart(Summary.planWeeks(plan, record, today), today, plan.floorMin)
        if (pace) Hint(Copy.PACE_CHART_NOTE)
    }
    if (next != null) {
        val (day, min) = next
        Column(Modifier.padding(vertical = 12.dp)) {
            Text(Copy.planNextStep(day, min, pace), color = Palette.Accent, fontWeight = FontWeight.SemiBold)
            if (finish != null) Hint(Copy.planFinish(finish, plan.floorMin, pace))
        }
    } else if (limitNow <= plan.floorMin) {
        Text(Copy.YOU_VE_REACHED_YOUR_STOPPING, color = Palette.Ok, modifier = Modifier.padding(vertical = 12.dp))
    }
    SectionLabel(Copy.HOW_TO_STEP_DOWN)
    val kind = StepKind.entries.first { it.first::class == plan.amount::class }
    RowsCard { StepKindPicker(kind) { change { copy(amount = it.first) } } }
    Gap()
    RowsCard {
        PlanRow(Copy.START_AT, plan.startMin, 15..720, 5, Copy::minutes, Copy::aDay) { change { copy(startMin = it) } }
        val amount = plan.amount
        if (amount is StepAmount.Percent) {
            PlanRow(Copy.STEP_DOWN_BY, amount.pct, 1..50, 1, { Copy.eachWeek("$it%") }) { change { copy(amount = StepAmount.Percent(it)) } }
        }
        if (amount is StepAmount.Minutes) {
            PlanRow(Copy.STEP_DOWN_BY, amount.min, 1..120, 1, { Copy.eachWeek(Copy.minutes(it)) }) { change { copy(amount = StepAmount.Minutes(it)) } }
            if (finish != null && next != null) {
                val weeksLeft = ((finish - today + 6) / 7).coerceAtLeast(1)
                fun perWeek(weeks: Int) = StepDown.minutesFor(limitNow, plan.floorMin, weeks)
                PlanRow(Copy.FINISH_IN, weeksLeft, 1..52, 1, { "${Copy.weeks(it)} · ${Copy.eachWeek(Copy.minutes(perWeek(it)))}" }, Copy::weeks) {
                    change { copy(amount = StepAmount.Minutes(perWeek(it))) }
                }
            }
        }
        PlanRow(Copy.STOP_AT, plan.floorMin, 0..600, 5, Copy::minutes, Copy::aDay) { change { copy(floorMin = it) } }
        PlanRow(Copy.STEP_DOWN_DAY, plan.stepDow, 1..7, 1, { Copy.dayNames[it - 1] }) { change { copy(stepDow = it) } }
    }
    Gap()
    CardBox {
        NumberRule(
            Copy.PAUSE_IF_I_GO_OVER, plan.pauseIfOverDays, 3, 1..7, 1, Copy::pauseHelp, Copy::days,
            off = Copy.KEEP_STEPPING_DOWN_EVEN_IF, dialogTitle = Copy.PAUSE_AFTER_THIS_MANY_DAYS, subColor = Palette.Muted,
        ) { change { copy(pauseIfOverDays = it) } }
    }
    TextButton({ onChange(null) }, Modifier.padding(top = 8.dp)) { Text(Copy.STOP_THIS_PLAN, color = Palette.Muted) }
}

/** Offers to start a plan. */
@Composable
private fun NewPlan(onStart: (StepKind) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(StepKind.Percent) }
    CardBox {
        Rows {
            Column(Modifier.padding(16.dp)) {
                Text(Copy.STEP_DOWN_A_LITTLE_EACH, fontWeight = FontWeight.SemiBold)
                Hint(Copy.YOUR_LIMIT_DROPS_ON_THE, Modifier.padding(top = 8.dp))
            }
            StepKindPicker(kind) { kind = it }
        }
        Button({ onStart(kind) }, Modifier.padding(16.dp)) { Text(Copy.START_A_PLAN) }
    }
    Gap()
    InfoNote(Copy.PLAN_ONE_CUT)
}

/** One number in a plan. [label] is how the row shows it, and [format] is how the dialog does. */
@Composable
private fun PlanRow(title: String, value: Int, range: IntRange, step: Int, format: (Int) -> String, label: (Int) -> String = format, onSet: (Int) -> Unit) =
    NumberRow(title, value, range, step, format, sub = label(value), subColor = Palette.Muted, onSet = onSet)

/** A bar for each week's limit, and a green line where the plan stops. */
@Composable
private fun PlanChart(weeks: List<Pair<Int, Int>>, today: Int, floor: Int) {
    val max = maxOf(60, weeks.maxOf { it.second }).toFloat()
    val current = weeks.indexOfLast { it.first <= today }
    val dashed = Stroke(3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
    Canvas(Modifier.fillMaxWidth().height(160.dp).padding(top = 12.dp)) {
        val slot = size.width / weeks.size
        val barW = slot * 0.6f
        weeks.forEachIndexed { i, (_, lim) ->
            val h = size.height * lim / max
            val x = i * slot + (slot - barW) / 2
            val color = when {
                i < current -> Palette.AccentDark
                i == current -> Palette.Accent
                else -> Palette.Accent.copy(alpha = 0.6f)
            }
            drawRoundRect(color, Offset(x, size.height - h), Size(barW, h), CornerRadius(8f), style = if (i > current) dashed else Fill)
        }
        val fy = size.height - size.height * floor / max
        drawLine(Palette.Ok, Offset(0f, fy), Offset(size.width, fy), strokeWidth = 3f)
    }
    Row(Modifier.fillMaxWidth()) {
        for (i in weeks.indices) {
            Text("W${i + 1}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = if (i == current) Palette.Text else Palette.Dim, textAlign = TextAlign.Center)
        }
    }
    Hint(Copy.stopLine(floor), color = Palette.Ok)
}
