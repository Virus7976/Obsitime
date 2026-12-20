package app.obsitime.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.RowDivider
import app.obsi.core.ui.groupGap
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.TextStep

/**
 * A setting with a few answers: the row shows the picked one; a tap opens the answers out of the row itself,
 * like a drawer, inside the same group (never a menu floating on top). The picked one has a check.
 */
@Composable
fun ChoiceRow(title: String, choices: List<Pair<String, String>>, picked: String, subtitle: String? = null, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // The group's 2dp gap goes on the whole block, so the row still reads as one row of its group.
    Column(Modifier.groupGap()) {
        ListRow(title, subtitle = subtitle, value = choices.firstOrNull { it.first == picked }?.second ?: picked, onClick = { open = !open })
        AnimatedVisibility(open, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(), exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
            Column {
                RowDivider()
                choices.forEach { (id, label) ->
                    ListRow(
                        label, onClick = { open = false; if (id != picked) onPick(id) },
                        titleColor = if (id == picked) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Unspecified,
                        trailing = if (id == picked) ({ Icon(Icons.Rounded.Check, "Picked", tint = MaterialTheme.colorScheme.primary) }) else null,
                    )
                }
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
