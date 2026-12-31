package app.controlme.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.action.actionStartActivity
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.controlme.catalog
import app.controlme.core.AppUse
import app.controlme.core.Copy
import app.controlme.core.Summary
import app.controlme.core.Time
import app.controlme.core.Today
import app.controlme.engine
import app.controlme.ui.MainActivity
import app.controlme.ui.theme.Palette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.ZoneId

object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun refresh(context: Context) {
        scope.launch {
            runCatching { SmallWidget().updateAll(context) }
            runCatching { MediumWidget().updateAll(context) }
        }
    }

    /** Glance can't draw arcs, so the ring is drawn into a bitmap. */
    fun ring(share: Float, color: Color, px: Int = 240): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val w = px * 0.09f
        val r = RectF(w, w, px - w, px - w)
        fun arc(degrees: Float, color: Color) = c.drawArc(r, -90f, degrees, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w
            strokeCap = Paint.Cap.ROUND
            this.color = color.toArgb()
        })
        arc(360f, Palette.Surface2)
        if (share > 0f) arc(360f * share, color)
        return bmp
    }
}

/** What the widgets show, read once before they draw. */
internal class WidgetData(context: Context) {
    val zone: ZoneId = context.engine.env.zone
    val today: Today = with(context.engine) { Summary.today(env, state.value, time()) }
    val apps: List<Pair<String, AppUse>> = today.trackedApps.filter { it.usedMs > 0 }.take(MAX_APPS).map { context.catalog.label(it.pkg) to it }

    /** Set while an emergency runs. */
    val emergency: String? = today.emergencyUntil?.let { Copy.widgetEmergencyUntil(it, zone) }

    val isOver: Boolean = today.overMs != null

    /** The time you have left or are over, or the time you used if you have no limit. */
    val time: String = Copy.duration(today.overMs ?: today.leftMs ?: today.usedMs)
    val timeHelp: String = if (isOver) Copy.WIDGET_OVER else if (today.leftMs != null) Copy.WIDGET_LEFT else Copy.WIDGET_TODAY
    val timeColor: Color get() = if (isOver) Palette.Bad else Palette.Text
    val helpColor: Color get() = if (isOver) Palette.Bad else Palette.Muted

    private companion object { const val MAX_APPS = 20 }
}

private val bg get() = ColorProvider(Palette.Surface.copy(alpha = 0.93f))
private fun text(c: Color, size: Int, bold: Boolean = false) =
    TextStyle(color = ColorProvider(c), fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center)

private val open get() = actionStartActivity<MainActivity>()

private fun corner(big: Boolean) = if (big) 28.dp else 20.dp

@Composable
private fun RingImage(t: Today, px: Int, size: Dp) =
    Image(ImageProvider(Widgets.ring(t.share, if (t.overMs != null) Palette.Bad else Palette.Accent, px)), null, GlanceModifier.size(size))

/** The ring with your time inside. Below 76dp there's only room for the time. */
@Composable
private fun RingWithTime(d: WidgetData, size: Dp) {
    Box(GlanceModifier.size(size), contentAlignment = Alignment.Center) {
        RingImage(d.today, (size.value * 3).toInt().coerceIn(96, 480), size)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(d.time, style = text(d.timeColor, if (size < 60.dp) 10 else if (size < 76.dp) 12 else 16, true), maxLines = 1)
            if (size >= 76.dp) Text(d.timeHelp, style = text(d.helpColor, 10))
        }
    }
}

/** Reads today's numbers, then draws. */
abstract class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = WidgetData(context)
        provideContent { Draw(data) }
    }

    @Composable
    internal abstract fun Draw(d: WidgetData)
}

/** A ring with your time left. It starts at 1 x 1, and grows when you resize it. */
class SmallWidget : TodayWidget() {
    @Composable
    override fun Draw(d: WidgetData) {
        val room = minOf(LocalSize.current.width, LocalSize.current.height)
        val big = room >= 100.dp
        Box(
            GlanceModifier.fillMaxSize().background(bg).cornerRadius(corner(big)).clickable(open),
            contentAlignment = Alignment.Center,
        ) {
            val lock = d.today.lockdownNow
            val emergency = d.today.emergencyUntil
            if (emergency != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("!", style = text(Palette.Warn, if (big) 34 else 20, true))
                    if (big) Text(Copy.EMERGENCY_BUTTON, style = text(Palette.Text, 15, true))
                    Text(if (big) Copy.endsAt(emergency, d.zone) else Copy.clock(emergency, d.zone), style = text(Palette.Muted, if (big) 12 else 10), maxLines = 1)
                }
            } else if (lock != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("☾", style = text(Palette.Accent, if (big) 34 else 20))
                    if (big) Text(Copy.LOCKDOWN, style = text(Palette.Text, 15, true))
                    Text(if (big) Copy.endsAt(lock.endsAt, d.zone) else Copy.clock(lock.endsAt, d.zone), style = text(Palette.Muted, if (big) 12 else 10), maxLines = 1)
                }
            } else RingWithTime(d, minOf(room - 8.dp, 140.dp))
        }
    }
}

/** Your ring and a list of today's apps that scrolls. It starts at 2 x 2. A narrow one puts the ring above the list; a wide or short one puts them side by side. */
class MediumWidget : TodayWidget() {
    @Composable
    override fun Draw(d: WidgetData) {
        val (width, room) = LocalSize.current.let { it.width to it.height }
        // Android can't make a widget shorter than 1 home screen row, and rows can be much taller than the ring.
        // At 1 row, the card is only as tall as the ring, and the rest of the row stays see-through.
        val stacked = width < WIDE_MIN && room >= STACK_MIN
        val height = if (!stacked && room < ONE_ROW_MAX) minOf(room, CARD_HEIGHT) else room
        Box(GlanceModifier.fillMaxSize().clickable(open), contentAlignment = Alignment.Center) {
            if (stacked) Stacked(d) else Card(d, height)
        }
    }

    @Composable
    private fun Stacked(d: WidgetData) {
        Column(GlanceModifier.fillMaxSize().background(bg).cornerRadius(24.dp).padding(horizontal = 12.dp, vertical = 10.dp).clickable(open)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RingImage(d.today, 132, 44.dp)
                Spacer(GlanceModifier.width(10.dp))
                Column {
                    Text(d.time, style = text(d.timeColor, 18, true), maxLines = 1)
                    Text(d.timeHelp, style = text(d.helpColor, 11), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            AppList(d, GlanceModifier.fillMaxWidth().defaultWeight())
        }
    }

    @Composable
    private fun Card(d: WidgetData, height: Dp) {
        Row(
            GlanceModifier.fillMaxWidth().height(height).background(bg).cornerRadius(corner(height >= 100.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp).clickable(open),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RingWithTime(d, minOf(height - 8.dp, 96.dp))
            Spacer(GlanceModifier.width(10.dp))
            AppList(d, GlanceModifier.defaultWeight().fillMaxHeight())
        }
    }

    @Composable
    private fun AppList(d: WidgetData, modifier: GlanceModifier) {
        LazyColumn(modifier) {
            val lock = d.today.lockdownNow
            val next = d.today.lockdownNext
            d.emergency?.let { item { Note(it, Palette.Warn) } }
            if (lock != null) item { Note(Copy.widgetLockdownUntil(lock.endsAt, d.zone), Palette.Accent) }
            if (d.apps.isEmpty()) item { Note(Copy.NO_APP_TIME_YET_TODAY, Palette.Muted) }
            items(d.apps) { (label, use) -> AppLine(label, use) }
            if (lock == null && next != null) item { Note(Copy.lockdownAt(next.startsAt, d.zone), Palette.Muted) }
        }
    }

    @Composable
    private fun Note(s: String, color: Color) =
        Text(s, GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(open), TextStyle(color = ColorProvider(color), fontSize = 11.sp), maxLines = 1)

    @Composable
    private fun AppLine(label: String, a: AppUse) {
        // The space at the end keeps the scroll bar off the times.
        Column(GlanceModifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp, end = 8.dp).clickable(open)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = TextStyle(color = ColorProvider(Palette.Text), fontSize = 13.sp), modifier = GlanceModifier.defaultWeight(), maxLines = 1)
                Text(Copy.duration(a.usedMs), style = TextStyle(color = ColorProvider(Palette.Muted), fontSize = 12.sp), maxLines = 1)
            }
            val lim = a.limitMin
            if (lim != null && lim > 0) LinearProgressIndicator(
                (a.usedMs.toFloat() / (lim * Time.MINUTE).toFloat()).coerceIn(0f, 1f),
                GlanceModifier.fillMaxWidth().height(3.dp),
                color = ColorProvider(Palette.Accent), backgroundColor = ColorProvider(Palette.Surface2),
            )
        }
    }

    private companion object {
        val ONE_ROW_MAX = 130.dp
        val WIDE_MIN = 240.dp
        val STACK_MIN = 110.dp
        val CARD_HEIGHT = 64.dp
    }
}

class SmallWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = SmallWidget() }
class MediumWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MediumWidget() }
