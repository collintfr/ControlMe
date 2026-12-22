package app.controlme.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.controlme.core.Copy
import app.controlme.ui.theme.Palette

/** Pick a number with a slider. [none] adds a button for "no limit" or "off". */
@Composable
fun NumberDialog(
    title: String,
    value: Int?,
    range: IntRange,
    step: Int = 1,
    format: (Int) -> String = { "$it" },
    none: String? = null,
    onDismiss: () -> Unit,
    onSet: (Int?) -> Unit,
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
        confirmButton = { TextButton({ onSet(v) }) { Text(Copy.SAVE) } },
        dismissButton = {
            Row {
                if (none != null) TextButton({ onSet(null) }) { Text(none) }
                TextButton(onDismiss) { Text(Copy.CANCEL) }
            }
        },
    )
}

/** Pick a start and end time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindowDialog(title: String, start: Int, end: Int, onDismiss: () -> Unit, onSet: (Int, Int) -> Unit) {
    val s = rememberTimePickerState(start / 60, start % 60, false)
    val e = rememberTimePickerState(end / 60, end % 60, false)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(Copy.STARTS, color = Palette.Muted)
                TimeInput(s)
                Text(Copy.ENDS, color = Palette.Muted)
                TimeInput(e)
            }
        },
        confirmButton = { TextButton({ onSet(s.hour * 60 + s.minute, e.hour * 60 + e.minute) }) { Text(Copy.SAVE) } },
        dismissButton = { TextButton(onDismiss) { Text(Copy.CANCEL) } },
    )
}

/** Pick one of a few values. */
@Composable
fun <T> ChoiceDialog(title: String, choices: List<T>, current: T, label: (T) -> String, onDismiss: () -> Unit, onSet: (T) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                for (c in choices) {
                    Row(Modifier.fillMaxWidth().clickable { onSet(c) }.padding(vertical = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(c == current, { onSet(c) })
                        Text(label(c))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text(Copy.CANCEL) } },
    )
}
