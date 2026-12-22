package app.controlme.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.controlme.core.AppGroup
import app.controlme.core.Clusters
import app.controlme.core.Copy
import app.controlme.core.Group
import app.controlme.ui.AppIcon
import app.controlme.ui.theme.Palette

/** One color for each kind of rule, used wherever groups or apps are listed. */
fun groupColor(g: Group): Color = when (g) {
    Group.Controlled -> Palette.Controlled
    Group.Banned -> Palette.Bad
    Group.NotCounted -> Palette.NotCounted
    Group.Essential -> Palette.Essential
    Group.Normal -> Palette.Muted
}

/** Starts a section for one kind of rule: a colored dot and name, a count, and a line across. */
@Composable
fun KindHeader(kind: Group, count: Int, modifier: Modifier = Modifier) {
    val color = groupColor(kind)
    Row(modifier.fillMaxWidth().padding(start = 4.dp, top = 28.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(groupLabel(kind), style = MaterialTheme.typography.titleMedium, color = color, modifier = Modifier.padding(start = 10.dp))
        Text("$count", style = MaterialTheme.typography.bodySmall, color = Palette.Muted, modifier = Modifier.padding(horizontal = 10.dp))
        HorizontalDivider(Modifier.weight(1f), color = color.copy(alpha = 0.35f))
    }
}

/** A row of app icons, then "+3" for the ones that don't fit. */
@Composable
fun IconRow(pkgs: List<String>, max: Int, size: Dp, modifier: Modifier = Modifier) {
    if (pkgs.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        pkgs.take(max).forEach { AppIcon(it, size) }
        if (pkgs.size > max) Text("+${pkgs.size - max}", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

/** One group: a stripe in its rule's color, its name, its rules, and its apps' icons, most used first. */
@Composable
fun GroupCard(g: AppGroup, avg: Map<String, Long>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color = groupColor(g.rules.group)
    Row(
        modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(Palette.Surface)
            .clickable(onClick = onClick).height(IntrinsicSize.Min),
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(color))
        Column(Modifier.padding(start = 13.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                val a = Clusters.groupAvgMs(g, avg)
                if (a > 0) Text(Copy.perDay(a), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                Text("  ›", color = Palette.Dim)
            }
            Text(Copy.groupSummary(g.rules, g.mode, g.apps.size), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            IconRow(g.apps.sortedByDescending { avg[it] ?: 0L }, 7, 28.dp, Modifier.padding(top = 10.dp))
        }
    }
}
