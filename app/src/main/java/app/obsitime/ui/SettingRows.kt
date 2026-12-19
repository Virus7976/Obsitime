package app.obsitime.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.TextStep

/** A setting with a few answers: the row shows the picked one; a tap opens the list right at the row. */
@Composable
fun ChoiceRow(title: String, choices: List<Pair<String, String>>, picked: String, subtitle: String? = null, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ListRow(title, subtitle = subtitle, value = choices.firstOrNull { it.first == picked }?.second ?: picked, onClick = { open = true })
        DropdownMenu(open, { open = false }) {
            choices.forEach { (id, label) ->
                DropdownMenuItem(text = { Text(if (id == picked) "$label  ✓" else label) }, onClick = { open = false; if (id != picked) onPick(id) })
            }
        }
    }
}

/** A setting you type: the row shows it; a tap opens a sheet with the box. */
@Composable
fun TextRow(title: String, value: String, placeholder: String = "", subtitle: String? = null, shown: String = value, onSave: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ListRow(title, subtitle = subtitle, value = shown.ifEmpty { placeholder.takeIf { it.isNotEmpty() }?.let { "($it)" } }, onClick = { open = true })
    if (open) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        SmoothSheet(onDismissRequest = { open = false }, sheetState = sheet) {
            Box(Modifier.navigationBarsPadding()) {
                TextStep(title, initial = value, placeholder = placeholder, onBack = { open = false }) { t -> open = false; onSave(t.trim()) }
            }
        }
    }
}
