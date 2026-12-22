package app.controlme.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.action.actionStartActivity
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.controlme.catalog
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

private val bg = ColorProvider(Color(0xEE14171D))
private fun text(c: Color, size: Int, bold: Boolean = false) =
    TextStyle(color = ColorProvider(c), fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center)

class SmallWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val t = Widgets.today(context)
        val zone = context.engine.env.zone
        provideContent { Small(t, zone) }
    }

    @Composable
    private fun Small(t: Today, zone: java.time.ZoneId) {
        Box(
            GlanceModifier.fillMaxSize().background(bg).cornerRadius(28.dp).padding(12.dp).clickable(actionStartActivity<MainActivity>()),
            contentAlignment = Alignment.Center,
        ) {
            val lock = t.lockdownNow
            if (lock != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("☾", style = text(Palette.Accent, 34))
                    Text(Copy.LOCKDOWN, style = text(Palette.Text, 15, true))
                    Text(Copy.endsAt(lock.endsAt, zone), style = text(Palette.Muted, 12))
                }
            } else {
                Image(ImageProvider(Widgets.ring(t.share, if (t.share >= 1f) Palette.Warn else Palette.Accent)), null, GlanceModifier.size(96.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(t.leftMs?.let { Copy.duration(it) } ?: Copy.duration(t.usedMs), style = text(Palette.Text, 18, true))
                    Text(if (t.leftMs != null) Copy.WIDGET_LEFT else Copy.WIDGET_TODAY, style = text(Palette.Muted, 11))
                }
            }
        }
    }
}

class MediumWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val t = Widgets.today(context)
        val zone = context.engine.env.zone
        val labels = t.apps.take(3).associate { it.pkg to context.catalog.label(it.pkg) }
        provideContent { Medium(t, labels, zone) }
    }

    @Composable
    private fun Medium(t: Today, labels: Map<String, String>, zone: java.time.ZoneId) {
        Row(
            GlanceModifier.fillMaxSize().background(bg).cornerRadius(28.dp).padding(14.dp).clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(GlanceModifier.size(90.dp), contentAlignment = Alignment.Center) {
                Image(ImageProvider(Widgets.ring(t.share, if (t.share >= 1f) Palette.Warn else Palette.Accent)), null, GlanceModifier.size(90.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(t.leftMs?.let { Copy.duration(it) } ?: Copy.duration(t.usedMs), style = text(Palette.Text, 16, true))
                    Text(if (t.leftMs != null) Copy.WIDGET_LEFT else Copy.WIDGET_TODAY, style = text(Palette.Muted, 10))
                }
            }
            Spacer(GlanceModifier.width(14.dp))
            Column(GlanceModifier.defaultWeight()) {
                for (a in t.apps.take(3)) {
                    Row(GlanceModifier.fillMaxWidth()) {
                        Text(labels[a.pkg] ?: a.pkg, style = TextStyle(color = ColorProvider(Palette.Text), fontSize = 13.sp), modifier = GlanceModifier.defaultWeight(), maxLines = 1)
                        Text(Copy.duration(a.usedMs), style = TextStyle(color = ColorProvider(Palette.Muted), fontSize = 12.sp))
                    }
                    val lim = a.limitMin
                    if (lim != null && lim > 0) {
                        LinearProgressIndicator(
                            (a.usedMs.toFloat() / (lim * 60_000f)).coerceIn(0f, 1f),
                            GlanceModifier.fillMaxWidth().height(4.dp),
                            color = ColorProvider(Palette.Accent), backgroundColor = ColorProvider(Palette.Surface2),
                        )
                    }
                    Spacer(GlanceModifier.height(6.dp))
                }
                val lock = t.lockdownNow
                val next = t.lockdownNext
                Text(
                    when {
                        lock != null -> Copy.widgetLockdownUntil(lock.endsAt, zone)
                        next != null -> Copy.lockdownAt(next.startsAt, zone)
                        else -> ""
                    },
                    style = TextStyle(color = ColorProvider(Palette.Dim), fontSize = 11.sp),
                )
            }
        }
    }
}

class SmallWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = SmallWidget() }
class MediumWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MediumWidget() }
