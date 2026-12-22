package app.controlme.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) = Text(
    text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.Muted,
    modifier = modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
)

@Composable
fun CardBox(modifier: Modifier = Modifier, color: Color = Palette.Surface, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(color)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        content = content,
    )
}

@Composable
fun Row2(title: String, sub: String? = null, subColor: Color = Palette.Muted, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = subColor)
        }
        trailing()
    }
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
    if (outlined) {
        OutlinedButton(onClick, modifier.fillMaxWidth().height(52.dp), enabled = enabled) { Text(text, style = MaterialTheme.typography.labelLarge) }
    } else {
        Button(onClick, modifier.fillMaxWidth().height(52.dp), enabled = enabled) { Text(text, style = MaterialTheme.typography.labelLarge) }
    }
}
