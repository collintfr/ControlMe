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
import app.controlme.core.Today
import app.controlme.engine
import app.controlme.ui.MainActivity
import app.controlme.ui.theme.Palette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun refresh(context: Context) {
        scope.launch {
            runCatching { SmallWidget().updateAll(context) }
            runCatching { MediumWidget().updateAll(context) }
        }
    }

    fun today(context: Context): Today {
        val e = context.engine
        return Summary.today(e.env, e.state.value, e.time())
    }

    /** Glance can't draw arcs, so the ring is drawn into a bitmap. */
    fun ring(share: Float, color: Color, px: Int = 240): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val w = px * 0.09f
        val r = RectF(w, w, px - w, px - w)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w; strokeCap = Paint.Cap.ROUND }
        p.color = Palette.Surface2.toArgb(); c.drawArc(r, 0f, 360f, false, p)
        p.color = color.toArgb(); if (share > 0f) c.drawArc(r, -90f, 360f * share, false, p)
        return bmp
    }
}

private val bg get() = ColorProvider(Palette.Surface.copy(alpha = 0.93f))
private fun text(c: Color, size: Int, bold: Boolean = false) =
    TextStyle(color = ColorProvider(c), fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center)

private val open get() = actionStartActivity<MainActivity>()

/** The ring with your time inside. Below 76dp there's only room for the time. */
@Composable
private fun RingWithTime(t: Today, size: Dp) {
    val px = (size.value * 3).toInt().coerceIn(96, 480)
    Box(GlanceModifier.size(size), contentAlignment = Alignment.Center) {
        Image(ImageProvider(Widgets.ring(t.share, if (t.share >= 1f) Palette.Warn else Palette.Accent, px)), null, GlanceModifier.size(size))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val time = Copy.duration(t.leftMs ?: t.usedMs)
            Text(time, style = text(Palette.Text, if (size < 60.dp) 10 else if (size < 76.dp) 12 else 16, true), maxLines = 1)
            if (size >= 76.dp) Text(if (t.leftMs != null) Copy.WIDGET_LEFT else Copy.WIDGET_TODAY, style = text(Palette.Muted, 10))
        }
    }
}

/** A ring with your time left. It starts at 1 x 1, and grows when you resize it. */
class SmallWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val t = Widgets.today(context)
        val zone = context.engine.env.zone
        provideContent { Small(t, zone) }
    }

    @Composable
    private fun Small(t: Today, zone: java.time.ZoneId) {
        val room = minOf(LocalSize.current.width, LocalSize.current.height)
        val big = room >= 100.dp
        Box(
            GlanceModifier.fillMaxSize().background(bg).cornerRadius(if (big) 28.dp else 20.dp).clickable(open),
            contentAlignment = Alignment.Center,
        ) {
            val lock = t.lockdownNow
            if (lock != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("☾", style = text(Palette.Accent, if (big) 34 else 20))
                    if (big) Text(Copy.LOCKDOWN, style = text(Palette.Text, 15, true))
                    Text(if (big) Copy.endsAt(lock.endsAt, zone) else Copy.clock(lock.endsAt, zone), style = text(Palette.Muted, if (big) 12 else 10), maxLines = 1)
                }
            } else RingWithTime(t, minOf(room - 8.dp, 140.dp))
        }
    }
}

/** Your ring and a list of today's apps that scrolls. It starts at 2 x 2. A narrow one puts the ring above the list; a wide or short one puts them side by side. */
class MediumWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val t = Widgets.today(context)
        val zone = context.engine.env.zone
        val apps = t.trackedApps.take(MAX_APPS)
        val labels = apps.associate { it.pkg to context.catalog.label(it.pkg) }
        provideContent { Medium(t, apps, labels, zone) }
    }

    @Composable
    private fun Medium(t: Today, apps: List<AppUse>, labels: Map<String, String>, zone: java.time.ZoneId) {
        val (width, room) = LocalSize.current.let { it.width to it.height }
        // Android can't make a widget shorter than 1 home screen row, and rows can be much taller than the ring.
        // At 1 row, the card is only as tall as the ring, and the rest of the row stays see-through.
        val stacked = width < WIDE_MIN && room >= STACK_MIN
        val height = if (!stacked && room < ONE_ROW_MAX) minOf(room, CARD_HEIGHT) else room
        Box(GlanceModifier.fillMaxSize().clickable(open), contentAlignment = Alignment.Center) {
            if (stacked) Stacked(t, apps, labels, zone) else Card(t, apps, labels, zone, height)
        }
    }

    @Composable
    private fun Stacked(t: Today, apps: List<AppUse>, labels: Map<String, String>, zone: java.time.ZoneId) {
        Column(GlanceModifier.fillMaxSize().background(bg).cornerRadius(24.dp).padding(horizontal = 12.dp, vertical = 10.dp).clickable(open)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(Widgets.ring(t.share, if (t.share >= 1f) Palette.Warn else Palette.Accent, 132)), null, GlanceModifier.size(44.dp))
                Spacer(GlanceModifier.width(10.dp))
                Column {
                    Text(Copy.duration(t.leftMs ?: t.usedMs), style = text(Palette.Text, 18, true), maxLines = 1)
                    Text(if (t.leftMs != null) Copy.WIDGET_LEFT else Copy.WIDGET_TODAY, style = text(Palette.Muted, 11), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            AppList(t, apps, labels, zone, GlanceModifier.fillMaxWidth().defaultWeight())
        }
    }

    @Composable
    private fun Card(t: Today, apps: List<AppUse>, labels: Map<String, String>, zone: java.time.ZoneId, height: Dp) {
        Row(
            GlanceModifier.fillMaxWidth().height(height).background(bg).cornerRadius(if (height >= 100.dp) 28.dp else 20.dp)
                .padding(horizontal = 10.dp, vertical = 4.dp).clickable(open),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RingWithTime(t, minOf(height - 8.dp, 96.dp))
            Spacer(GlanceModifier.width(10.dp))
            AppList(t, apps, labels, zone, GlanceModifier.defaultWeight().fillMaxHeight())
        }
    }

    @Composable
    private fun AppList(t: Today, apps: List<AppUse>, labels: Map<String, String>, zone: java.time.ZoneId, modifier: GlanceModifier) {
        LazyColumn(modifier) {
            val lock = t.lockdownNow
            val next = t.lockdownNext
            if (lock != null) item { Note(Copy.widgetLockdownUntil(lock.endsAt, zone), Palette.Accent) }
            if (apps.isEmpty()) item { Note(Copy.NO_APP_TIME_YET_TODAY, Palette.Muted) }
            items(apps) { AppLine(it, labels[it.pkg] ?: it.pkg) }
            if (lock == null && next != null) item { Note(Copy.lockdownAt(next.startsAt, zone), Palette.Muted) }
        }
    }

    @Composable
    private fun Note(s: String, color: Color) =
        Text(s, GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(open), TextStyle(color = ColorProvider(color), fontSize = 11.sp), maxLines = 1)

    @Composable
    private fun AppLine(a: AppUse, label: String) {
        // The space at the end keeps the scroll bar off the times.
        Column(GlanceModifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp, end = 8.dp).clickable(open)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = TextStyle(color = ColorProvider(Palette.Text), fontSize = 13.sp), modifier = GlanceModifier.defaultWeight(), maxLines = 1)
                Text(Copy.duration(a.usedMs), style = TextStyle(color = ColorProvider(Palette.Muted), fontSize = 12.sp), maxLines = 1)
            }
            val lim = a.limitMin
            if (lim != null && lim > 0) LinearProgressIndicator(
                (a.usedMs.toFloat() / (lim * 60_000f)).coerceIn(0f, 1f),
                GlanceModifier.fillMaxWidth().height(3.dp),
                color = ColorProvider(Palette.Accent), backgroundColor = ColorProvider(Palette.Surface2),
            )
        }
    }

    private companion object {
        const val MAX_APPS = 20
        val ONE_ROW_MAX = 130.dp
        val WIDE_MIN = 240.dp
        val STACK_MIN = 110.dp
        val CARD_HEIGHT = 64.dp
    }
}

class SmallWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = SmallWidget() }
class MediumWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MediumWidget() }
