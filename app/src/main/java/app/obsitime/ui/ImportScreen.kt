package app.obsitime.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.obsi.core.ui.EmptyState
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.MenuChip
import app.obsi.core.ui.MenuChoice
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.Section
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Col
import app.obsitime.data.CsvImport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Import (design §11): a CSV from another time tracker. Known apps are read as they are; any other file gets a
 * column for each field, guessed and changeable. A preview and a count come first; importing twice adds nothing,
 * and Undo import takes it all back out.
 */
@Composable
fun ImportScreen(say: Say, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var cols by remember { mutableStateOf<List<Col>>(emptyList()) }
    var name by remember { mutableStateOf("") }
    var hours by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var canUndo by remember { mutableStateOf(app.tracker.canUndoImport()) }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull() }
            val parsed = text?.let { CsvImport.parse(it) }.orEmpty()
            if (parsed.size < 2) { say.show("No rows found in that file"); return@launch }
            rows = parsed
            cols = CsvImport.guess(parsed.first())
            name = CsvImport.detect(parsed.first())?.name ?: "Your file"
        }
    }

    val result = remember(rows, cols, hours) { if (rows.size < 2) null else CsvImport.entries(rows, cols, hoursDuration = hours) }
    val sum = result?.let { CsvImport.summary(it) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        SheetHeader("Import", onBack = onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            if (rows.isEmpty()) {
                EmptyState(
                    Icons.Rounded.UploadFile, "Bring your old time in",
                    "A CSV from Simple Time Tracker, Toggl, Clockify, aTimeLogger, or any app with a start, an end and a name.",
                    action = "Pick a CSV file", onAction = { open.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "*/*")) },
                )
                if (canUndo) Section("Last import") {
                    ListRow("Undo import", subtitle = "Takes out every entry it added", onClick = {
                        scope.launch {
                            val n = runCatching { app.tracker.undoImport() }.getOrDefault(0)
                            canUndo = app.tracker.canUndoImport()
                            say.show("Took out $n entries")
                        }
                    })
                }
                return@Column
            }

            Section(name, footer = "Pick what each column holds. Skip the ones you don't need.") {
                rows.first().forEachIndexed { i, h ->
                    Row(Modifier.padding(horizontal = Space.l, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                        Text(h.ifBlank { "Column ${i + 1}" }, Modifier.weight(1f).padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MenuChip(
                            Col.entries.map { MenuChoice(it.name, it.label) },
                            cols.getOrElse(i) { Col.Skip }.name,
                            { id -> cols = cols.toMutableList().also { l -> while (l.size <= i) l.add(Col.Skip); l[i] = Col.valueOf(id) } },
                        )
                    }
                }
                if (Col.Duration in cols) SwitchRow("Durations are hours", "Like 1.5 for an hour and a half", hours) { hours = it }
            }

            Section("Preview") {
                Column(Modifier.horizontalScroll(rememberScrollState()).padding(Space.l)) {
                    result?.entries?.take(5)?.forEach { im ->
                        Text("${im.date}  ${app.obsi.core.time.TimeDates.hhmm(im.entry.start)}–${app.obsi.core.time.TimeDates.hhmm(im.entry.end ?: im.entry.start)}  ${im.entry.path}", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    }
                    if (result?.entries.isNullOrEmpty()) Text("Nothing to import with these columns yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (sum != null && sum.count > 0) {
                Text(
                    "${sum.count} entries from ${sum.first} to ${sum.last}, ${sum.paths} paths." + if (sum.skipped > 0) " ${sum.skipped} rows skipped." else "",
                    Modifier.padding(horizontal = Space.gutter + Space.xs, vertical = Space.s), style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(Modifier.padding(Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                PillButton("Other file", { rows = emptyList() }, Modifier.weight(1f), tone = PillTone.Quiet)
                PillButton(if (busy) "Importing…" else "Import", {
                    val r = result ?: return@PillButton
                    busy = true
                    scope.launch {
                        val n = runCatching { app.tracker.import(r.entries) }.getOrNull()
                        busy = false
                        if (n == null) { canUndo = app.tracker.canUndoImport(); say.show(if (canUndo) "Import stopped. Undo import takes out what went in." else "Import stopped") }
                        else {
                            rows = emptyList(); canUndo = app.tracker.canUndoImport()
                            say.show("Imported $n entries", "Undo") { scope.launch { app.tracker.undoImport(); canUndo = app.tracker.canUndoImport() } }
                        }
                    }
                }, Modifier.weight(1f), enabled = !busy && (sum?.count ?: 0) > 0)
            }
        }
    }
}
