package app.obsitime.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsitime.data.KeyMap

/** Ctrl + /: the keyboard shortcuts, one row each. Only ever opened from a keyboard, so it never shows otherwise. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun KeysSheet(onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    SmoothSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            SheetHeader("Keyboard shortcuts", subtitle = "Ctrl and one key, on the main screens")
            GroupCard {
                KeyMap.all.forEach { k -> ListRow(k.what, value = k.shown) }
            }
            SheetHeader("On the plan", subtitle = "One key, no Ctrl")
            GroupCard {
                KeyMap.plan.forEach { k -> ListRow(k.what, value = k.shown) }
            }
        }
    }
}
