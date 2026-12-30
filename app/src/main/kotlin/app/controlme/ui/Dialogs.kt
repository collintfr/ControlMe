package app.controlme.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.controlme.core.Copy
import app.controlme.core.TimeWindow
import app.controlme.ui.theme.Palette

/** A button in a [NumberDialog] for "no limit" or "off". */
class NoneChoice(val label: String, val onPick: () -> Unit)

/** Pick a number with a slider. */
@Composable
fun NumberDialog(
    title: String, value: Int?, range: IntRange, step: Int = 1, format: (Int) -> String,
    none: NoneChoice? = null, onDismiss: () -> Unit, onSet: (Int) -> Unit,
) {
    var v by remember { mutableIntStateOf((value ?: range.first).coerceIn(range)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(format(v), style = MaterialTheme.typography.headlineMedium, color = Palette.Accent)
                Slider(
                    v.toFloat(), { v = ((it.toInt() - range.first) / step) * step + range.first },
                    valueRange = range.first.toFloat()..range.last.toFloat(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ v = (v - step).coerceIn(range) }) { Text("−") }
                    OutlinedButton({ v = (v + step).coerceIn(range) }) { Text("+") }
                }
            }
        },
        confirmButton = { TextButton({ onDismiss(); onSet(v) }) { Text(Copy.SAVE) } },
        dismissButton = {
            Row {
                if (none != null) TextButton({ onDismiss(); none.onPick() }) { Text(none.label) }
                TextButton(onDismiss) { Text(Copy.CANCEL) }
            }
        },
    )
}

/** Pick a start and end time. If they're the same, nothing changes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindowDialog(title: String, window: TimeWindow, onDismiss: () -> Unit, onSet: (TimeWindow) -> Unit) {
    val start = rememberTimePickerState(window.start / 60, window.start % 60, false)
    val end = rememberTimePickerState(window.end / 60, window.end % 60, false)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(Copy.STARTS, color = Palette.Muted)
                TimeInput(start)
                Text(Copy.ENDS, color = Palette.Muted)
                TimeInput(end)
            }
        },
        confirmButton = {
            TextButton({
                val picked = TimeWindow(start.minuteOfDay, end.minuteOfDay)
                onDismiss()
                if (picked.start != picked.end) onSet(picked)
            }) { Text(Copy.SAVE) }
        },
        dismissButton = { TextButton(onDismiss) { Text(Copy.CANCEL) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
private val TimePickerState.minuteOfDay get() = hour * 60 + minute

/** Pick one of a few values. */
@Composable
fun <T> ChoiceDialog(title: String, choices: List<T>, current: T, label: (T) -> String, onDismiss: () -> Unit, onSet: (T) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                for (c in choices) {
                    val pick = { onDismiss(); onSet(c) }
                    Row(Modifier.fillMaxWidth().clickable(onClick = pick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(c == current, pick)
                        Text(label(c))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text(Copy.CANCEL) } },
    )
}

/** Asks before doing something you can't take back. */
@Composable
fun ConfirmDialog(title: String, body: String, action: String, actionColor: Color = Color.Unspecified, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text(action, color = actionColor) } },
        dismissButton = { TextButton(onDismiss) { Text(Copy.CANCEL) } },
    )
}
