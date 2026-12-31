package app.controlme.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.controlme.core.Copy
import app.controlme.core.TimeWindow
import app.controlme.ui.theme.Palette

/** The basic row in a card: a title, a line under it, and anything at the end. [icon] is an app whose icon goes first. */
@Composable
fun SettingRow(
    title: String, sub: String? = null, subColor: Color = Palette.Muted, onClick: (() -> Unit)? = null,
    icon: String? = null, trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().clickableIf(onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Box(Modifier.padding(end = 16.dp)) { AppIcon(icon, 32.dp) }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (sub != null) Hint(sub, color = subColor)
        }
        trailing()
    }
}

/** A card with one row that opens another screen. */
@Composable
fun LinkCard(title: String, sub: String? = null, modifier: Modifier = Modifier, subColor: Color = Palette.Muted, onClick: () -> Unit) =
    CardBox(modifier, onClick = onClick) { SettingRow(title, sub, subColor) { Chevron() } }

@Composable
fun SwitchRow(
    title: String, sub: String, on: Boolean, subColor: Color = Palette.Muted, onClick: (() -> Unit)? = null,
    icon: String? = null, onToggle: (Boolean) -> Unit,
) = SettingRow(title, sub, subColor, onClick, icon) { Switch(on, onToggle) }

/** An optional rule. When it's on, tap it to change it. */
@Composable
fun RuleRow(
    title: String, sub: String, on: Boolean, onClick: (() -> Unit)? = null,
    subColor: Color = if (on) Palette.Accent else Palette.Dim, onToggle: (Boolean) -> Unit,
) = SwitchRow(title, sub, on, subColor, if (on) onClick else null, onToggle = onToggle)

/** An optional rule that is a number. It starts at [first] when you turn it on, and shows [off] until then. */
@Composable
fun NumberRule(
    title: String, value: Int?, first: Int, range: IntRange, step: Int = 1,
    label: (Int) -> String, format: (Int) -> String = label, off: String = Copy.OFF, dialogTitle: String = title,
    subColor: Color = if (value != null) Palette.Accent else Palette.Dim, onSet: (Int?) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    RuleRow(title, value?.let(label) ?: off, value != null, { picking = true }, subColor) { onSet(if (it) first else null) }
    if (picking) NumberDialog(dialogTitle, value, range, step, format, NoneChoice(Copy.OFF) { onSet(null) }, { picking = false }, onSet)
}

/** A row that shows a number. Tap it to change the number. */
@Composable
fun NumberRow(
    title: String, value: Int?, range: IntRange, step: Int = 1, format: (Int) -> String, none: NoneChoice? = null,
    sub: String = value?.let(format) ?: none?.label.orEmpty(), subColor: Color = Palette.Accent, onSet: (Int) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    SettingRow(title, sub, subColor, { picking = true })
    if (picking) NumberDialog(title, value, range, step, format, none, { picking = false }, onSet)
}

/** A row that shows a start and end time. Tap it to change them. */
@Composable
fun WindowRow(title: String, window: TimeWindow, onSet: (TimeWindow) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    SettingRow(title, Copy.span(window), Palette.Accent, { picking = true })
    if (picking) WindowDialog(title, window, { picking = false }, onSet)
}

/** One of a few choices, with a line of help. */
@Composable
fun RadioRow(title: String, help: String, selected: Boolean, onPick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onPick).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onPick)
        Column(Modifier.padding(start = 4.dp, end = 8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Hint(help)
        }
    }
}

@Composable
fun CheckRow(text: String, checked: Boolean, modifier: Modifier = Modifier, color: Color = Color.Unspecified, onCheck: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onCheck(!checked) }.then(modifier), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheck)
        Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
    }
}
