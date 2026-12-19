package app.obsitime.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import app.obsi.core.time.TimeDates
import app.obsi.core.ui.Caption
import app.obsi.core.ui.EmptyState
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.MenuChip
import app.obsi.core.ui.MenuChoice
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.Section
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Backup
import app.obsitime.data.Col
import app.obsitime.data.CsvImport
import app.obsitime.data.DataTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Import (design §11): a CSV from another time tracker, or an ObsiTime JSON file. Known apps (Toggl Track,
 * Clockify, Simple Time Tracker, aTimeLogger, Super Productivity) are read as they are; any other CSV gets a
 * column for each field, guessed and changeable. A preview and a count come first; importing twice adds
 * nothing, and Undo takes it all back out. Works with no vault: the entries stay on the phone until one is linked.
 */
@Composable
fun ImportScreen(say: Say, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val tools = remember { DataTools(app) }
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var cols by remember { mutableStateOf<List<Col>>(emptyList()) }
    var json by remember { mutableStateOf<CsvImport.Result?>(null) }
    var name by remember { mutableStateOf("") }
    var known by remember { mutableStateOf(false) }
    var mapping by remember { mutableStateOf(false) }
    var hours by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun reset() { rows = emptyList(); cols = emptyList(); json = null; mapping = false; hours = false }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull() }
            if (text == null) { say.show("Could not read that file"); return@launch }
            reset()
            if (Backup.looksLikeJson(text)) {
                val r = runCatching { withContext(Dispatchers.Default) { CsvImport.fromObsiTime(Backup.read(text)) } }
                r.onSuccess { json = it; name = "ObsiTime file"; known = true }.onFailure { e -> say.show((e as? Backup.NotOurs)?.message ?: "Could not read that file") }
                return@launch
            }
            val parsed = withContext(Dispatchers.Default) { CsvImport.parse(text) }
            if (parsed.size < 2) { say.show("No rows found in that file"); return@launch }
            val preset = CsvImport.detect(parsed.first())
            rows = parsed
            cols = CsvImport.guess(parsed.first())
            name = preset?.name ?: "Your file"
            known = preset != null
            mapping = preset == null
        }
    }

    val result = remember(rows, cols, hours, json) { json ?: if (rows.size < 2) null else CsvImport.entries(rows, cols, hoursDuration = hours) }
    val sum = result?.let { CsvImport.summary(it) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Import", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = Space.xxl)) {
            if (result == null) {
                EmptyState(
                    Icons.Rounded.UploadFile, "Bring your old time in",
                    "A CSV from Toggl Track, Clockify, Simple Time Tracker, aTimeLogger or any app with a start, an end and a name. Or an ObsiTime JSON file.",
                    action = "Pick a file", onAction = { open.launch(arrayOf("text/*", "application/csv", "application/json", "application/vnd.ms-excel", "*/*")) },
                )
                return@Column
            }

            Section("File") {
                ListRow(name, value = if (known) "Read as is" else null, onClick = if (rows.isNotEmpty()) ({ mapping = !mapping }) else null)
                if (Col.Duration in cols && mapping) ListRow("Durations are hours", subtitle = "Like 1.5 for an hour and a half", onClick = { hours = !hours }) {
                    Switch(checked = hours, onCheckedChange = { hours = it })
                }
            }

            if (mapping && rows.isNotEmpty()) Section("Columns", footer = "Pick what each column holds. Skip the ones you don't need.") {
                rows.first().forEachIndexed { i, h ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                        Text(h.ifBlank { "Column ${i + 1}" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MenuChip(
                            Col.entries.map { MenuChoice(it.name, it.label) },
                            cols.getOrElse(i) { Col.Skip }.name,
                            { id -> cols = cols.toMutableList().also { l -> while (l.size <= i) l.add(Col.Skip); l[i] = Col.valueOf(id) } },
                        )
                    }
                }
            }

            if (result.entries.isNotEmpty()) Section("First entries") {
                result.entries.take(5).forEach { im ->
                    val e = im.entry
                    val end = e.end ?: e.start
                    ListRow(e.path, subtitle = e.note.takeIf { it.isNotBlank() }, value = "${im.date.substring(5)}  ${TimeDates.hhmm(e.start)}–${TimeDates.hhmm(end)}${if (end >= TimeDates.DAY) "+1" else ""}")
                }
            } else Caption("Nothing to import with these columns yet.")

            if (sum != null && sum.count > 0) {
                Spacer(Modifier.height(Space.xl))
                PillButton(
                    when { busy -> "Importing…"; sum.count == 1 -> "Import 1 entry"; else -> "Import ${"%,d".format(sum.count)} entries" },
                    {
                        val r = result
                        busy = true
                        scope.launch {
                            val n = runCatching { tools.import(r.entries) }
                            busy = false
                            n.onSuccess { k ->
                                reset()
                                val text = when { k == 0 -> "All of it was here already"; k == 1 -> "Imported 1 entry"; else -> "Imported ${"%,d".format(k)} entries" }
                                if (k == 0) say.show(text) else say.show(text, "Undo") { scope.launch { runCatching { tools.undo(DataTools.Kind.Import) } } }
                            }.onFailure {
                                say.show(if (tools.canUndo(DataTools.Kind.Import)) "Import stopped. Undo import takes out what went in." else "Import stopped")
                            }
                        }
                    },
                    Modifier.padding(horizontal = Space.gutter),
                    enabled = !busy,
                )
                val dates = if (sum.first == sum.last) sum.first else "${sum.first} to ${sum.last}"
                val paths = if (sum.paths == 1) "1 path" else "${sum.paths} paths"
                Caption("$dates, $paths." + (if (sum.skipped > 0) " ${sum.skipped} rows could not be read." else "") + " A second import adds nothing.")
            }
        }
    }
}
