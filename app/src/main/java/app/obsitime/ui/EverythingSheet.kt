package app.obsitime.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.obsi.core.ui.Caption
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DataTools
import app.obsitime.data.Everything
import kotlinx.coroutines.launch

/**
 * Import everything: what the folder holds, then one button. With no vault yet, the button first picks the vault
 * folder (the notes are made there); once it is linked, the same button imports. Nothing is replaced: day notes that
 * are there are merged into, and the summary says what happened.
 */
@Composable
fun EverythingSheet(r: Everything.Read, tools: DataTools, say: Say, onDone: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val st by app.tracker.state.collectAsState()
    val link = rememberVaultLink()
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val vault = app.tracker.treeUri() != null
    val dates = r.backup.entries.map { it.date }.sorted()
    SmoothSheet(onDismissRequest = { if (!running) onDone() }, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.l).padding(bottom = Space.l)) {
            SheetHeader("Import everything", subtitle = r.exported.take(10).takeIf { it.isNotEmpty() }?.let { "Made $it" })
            GroupCard {
                ListRow("Entries", value = "%,d".format(r.backup.entries.size))
                if (dates.isNotEmpty()) ListRow("Dates", value = if (dates.first() == dates.last()) dates.first() else "${dates.first()} to ${dates.last()}")
                val plans = r.days.values.count { it.plan.isNotEmpty() }
                if (plans > 0) ListRow("Days with a plan", value = "%,d".format(plans))
                if (r.backup.rows.isNotEmpty()) ListRow("Paths", value = "%,d".format(r.backup.rows.size))
                if (r.phone != null) ListRow("Phone settings", value = "Included")
            }
            Spacer(Modifier.height(Space.xl))
            if (!vault) {
                PillButton("Pick your vault folder", { link.launch(link.other != null) })
                Caption("The notes are made in your vault. Day notes that are there already are added to, never replaced.")
            } else {
                PillButton(if (running) "Importing…" else "Import", {
                    running = true
                    scope.launch {
                        val done = runCatching { tools.importEverything(r) }
                        running = false
                        onDone()
                        done.onSuccess { d ->
                            say.show(Everything.summary(d.done) + if (d.phoneSettings) " Phone settings in use." else "")
                        }.onFailure { e -> say.show(e.message?.takeIf { it.length < 100 } ?: "Could not import that folder") }
                    }
                }, enabled = !running && st.loaded)
                Caption("Into ${app.settings.value.vault.ifBlank { "your vault" }}. Missing notes are made from your template; notes that are there are added to, never replaced.")
            }
        }
    }
}
