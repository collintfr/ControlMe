package app.controlme.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.controlme.catalog
import app.controlme.ui.theme.Palette

@Composable
fun Ring(share: Float, modifier: Modifier = Modifier, stroke: Dp = 14.dp, color: Color = Palette.Accent) {
    Canvas(modifier) {
        val w = stroke.toPx()
        val d = size.minDimension - w
        val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
        drawArc(Palette.Surface2, 0f, 360f, false, topLeft, Size(d, d), style = Stroke(w))
        if (share > 0f) drawArc(color, -90f, 360f * share, false, topLeft, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
    }
}

@Composable
fun AppIcon(pkg: String, size: Dp = 36.dp) {
    val context = LocalContext.current
    val bmp = remember(pkg) { context.catalog.icon(pkg)?.toBitmap(96, 96)?.asImageBitmap() }
    if (bmp != null) {
        Image(bmp, contentDescription = null, modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)))
    } else {
        val label = remember(pkg) { context.catalog.label(pkg) }
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Palette.Surface2),
            contentAlignment = Alignment.Center,
        ) { Text(label.take(1), fontWeight = FontWeight.Bold) }
    }
}

/** A screen that scrolls, with the usual margins and room at the end. */
@Composable
fun ScrollingScreen(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        content()
        Gap(24.dp)
    }
}

@Composable
fun Gap(height: Dp = 12.dp) = Spacer(Modifier.height(height))

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) = Text(
    text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.Muted,
    modifier = modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
)

/** Small, quiet text that explains what's next to it. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier, color: Color = Palette.Muted, maxLines: Int = Int.MAX_VALUE) =
    Text(text, modifier, color = color, style = MaterialTheme.typography.bodySmall, maxLines = maxLines)

/** Says that a row opens another screen. */
@Composable
fun Chevron() = Text("›", color = Palette.Dim)

fun Modifier.clickableIf(onClick: (() -> Unit)?) = if (onClick != null) clickable(onClick = onClick) else this

@Composable
fun CardBox(modifier: Modifier = Modifier, color: Color = Palette.Surface, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(color).clickableIf(onClick),
        content = content,
    )
}

/** Draws each item with a line between them. */
@Composable
fun <T> Divided(items: List<T>, row: @Composable (T) -> Unit) = items.forEachIndexed { i, item ->
    if (i > 0) LineDivider()
    row(item)
}

@Composable
fun LineDivider() = HorizontalDivider(color = Palette.Line, modifier = Modifier.padding(horizontal = 16.dp))

@Composable
fun InfoNote(text: String, color: Color = Palette.Accent) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Surface).height(IntrinsicSize.Min),
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(color))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.Muted, modifier = Modifier.padding(14.dp))
    }
}

@Composable
fun UsageBar(share: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.height(6.dp).clip(CircleShape).background(Palette.Surface2)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(share.coerceIn(0f, 1f)).clip(CircleShape).background(color))
    }
}

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, outlined: Boolean = false, onClick: () -> Unit) {
    val size = modifier.fillMaxWidth().height(52.dp)
    val label: @Composable RowScope.() -> Unit = { Text(text, style = MaterialTheme.typography.labelLarge) }
    if (outlined) OutlinedButton(onClick, size, enabled, content = label) else Button(onClick, size, enabled, content = label)
}

/** Two or more views side by side. Tap one to switch to it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Tabs(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, label ->
            SegmentedButton(selected == i, { onPick(i) }, SegmentedButtonDefaults.itemShape(i, labels.size)) { Text(label) }
        }
    }
}

/** Adds [item] if it's missing, or takes it out. */
fun <T> Set<T>.toggle(item: T): Set<T> = if (item in this) this - item else this + item
