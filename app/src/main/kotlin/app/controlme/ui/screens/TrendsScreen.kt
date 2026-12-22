package app.controlme.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.engine
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

/** Your use over time: all apps that count, or one app when [pkg] is set. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrendsScreen(pkg: String?, go: (Route) -> Unit, back: () -> Unit, startWeeks: Boolean = false) {
    val context = LocalContext.current
    val env = context.engine.env
    val state = rememberState()
    val today = Time.day(rememberNow(), env.zone)
    var weeks by rememberSaveable { mutableStateOf(startWeeks) }
    val points = remember(state.usage, state.rules, today, weeks) {
        if (weeks) Trends.byWeek(state, env, today, 8, pkg) else Trends.byDay(state, env, today, 14, pkg)
    }
    var picked by remember(weeks) { mutableStateOf<Int?>(null) }
    val c = remember(state.usage, state.rules, today) { Trends.compare(state, env, today, pkg) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        ScreenTitle(if (pkg == null) Copy.TRENDS else context.catalog.label(pkg), if (pkg == null) Copy.TRENDS_SUB else Copy.TRENDS, onBack = back)
        val now = c.nowMs
        if (now != null) {
            Text(Copy.perDay(now), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 8.dp, top = 8.dp))
            Text(Copy.trendChange(c), color = Palette.Muted, modifier = Modifier.padding(start = 8.dp, bottom = 16.dp))
        } else {
            Text(Copy.TRENDS_NOT_YET, color = Palette.Muted, modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 16.dp))
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf(Copy.LAST_14_DAYS, Copy.LAST_8_WEEKS).forEachIndexed { i, t ->
                SegmentedButton(weeks == (i == 1), { weeks = i == 1 }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(t) }
            }
        }
        Spacer(Modifier.height(12.dp))
        CardBox {
            Column(Modifier.padding(16.dp)) {
                val sel = picked?.let { points.getOrNull(it) } ?: points.last { it.usedMs != null || it == points.last() }
                Text(Copy.trendPoint(sel, weeks, today), style = MaterialTheme.typography.titleMedium)
                Text(sel.limitMin?.let { Copy.trendLimit(it) } ?: Copy.TAP_A_BAR, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                UseChart(points, weeks, today, points.indexOf(sel)) { picked = it }
                if (points.any { it.limitMin != null }) Text(Copy.TREND_LIMIT_KEY, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (pkg == null) {
            val changes = remember(state.usage, state.rules, today) { Trends.appChanges(state, env, today).take(6) }
            if (changes.isNotEmpty()) {
                SectionLabel(Copy.BIGGEST_CHANGES)
                CardBox {
                    changes.forEachIndexed { i, a ->
                        if (i > 0) LineDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.padding(start = 16.dp)) { AppIcon(a.pkg, 32.dp) }
                            Row2(context.catalog.label(a.pkg), Copy.appWas(a), onClick = { go(Route.Trends(a.pkg)) }) {
                                Text(Copy.changeShort(a.changeMs), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** Bars for each day or week, with a dash where your limit was. Tap a bar to pick it. */
@Composable
private fun UseChart(points: List<UsePoint>, weeks: Boolean, today: Int, selected: Int, onPick: (Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(color = Palette.Muted, fontSize = 10.sp)
    val top = points.maxOf { maxOf((it.usedMs ?: 0L) / Time.MINUTE, (it.limitMin ?: 0).toLong()) }.coerceAtLeast(10L)
    val step = listOf(5L, 15L, 30L, 60L, 120L, 240L, 480L).first { it * 4 >= top || it == 480L }
    val max = ((top + step - 1) / step * step).toFloat()
    val spoken = points.filter { it.usedMs != null }.joinToString(". ") { Copy.trendPoint(it, weeks, today) }
    Canvas(
        Modifier.fillMaxWidth().height(200.dp).padding(top = 12.dp).semantics { contentDescription = spoken }
            .pointerInput(points) {
                detectTapGestures { p ->
                    val left = 40.dp.toPx()
                    val i = ((p.x - left) / ((size.width - left) / points.size)).toInt()
                    if (p.x >= left && i in points.indices) onPick(i)
                }
            },
    ) {
        val left = 40.dp.toPx()
        val base = size.height - 20.dp.toPx()
        val roof = 8.dp.toPx()
        fun y(min: Float) = base - (base - roof) * min / max
        var g = 0L
        while (g <= max) {
            drawLine(Palette.Line, Offset(left, y(g.toFloat())), Offset(size.width, y(g.toFloat())), 1.dp.toPx())
            val label = measurer.measure(Copy.minutes(g), style)
            drawText(label, topLeft = Offset(left - 6.dp.toPx() - label.size.width, y(g.toFloat()) - label.size.height / 2))
            g += step
        }
        val slot = (size.width - left) / points.size
        val barW = minOf(slot - 4.dp.toPx(), 24.dp.toPx())
        points.forEachIndexed { i, p ->
            val x = left + i * slot + (slot - barW) / 2
            val used = p.usedMs
            if (used != null && used > 0) {
                val r = CornerRadius(4.dp.toPx())
                val t = minOf(y(used.toFloat() / Time.MINUTE), base - 2.dp.toPx())
                val bar = Path().apply { addRoundRect(RoundRect(Rect(x, t, x + barW, base), topLeft = r, topRight = r)) }
                drawPath(bar, Palette.Accent.copy(alpha = if (i == selected) 1f else 0.5f))
            }
            p.limitMin?.let { lim ->
                drawLine(Palette.Text, Offset(left + i * slot + 1.dp.toPx(), y(lim.toFloat())), Offset(left + (i + 1) * slot - 1.dp.toPx(), y(lim.toFloat())), 2.dp.toPx())
            }
            val name = measurer.measure(Copy.trendTick(p.day, weeks), style.copy(color = if (i == selected) Palette.Text else Palette.Muted))
            drawText(name, topLeft = Offset(left + i * slot + (slot - name.size.width) / 2, base + 5.dp.toPx()))
        }
    }
}
