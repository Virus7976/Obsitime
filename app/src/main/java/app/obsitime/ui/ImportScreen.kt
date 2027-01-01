package app.obsitime.ui

import app.obsitime.data.Hm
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import app.obsi.core.time.StorageMode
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
import app.obsitime.data.WorkingHours
import app.obsitime.system.WorkingHoursFile
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.ChoiceCards
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.TextStep
import app.obsi.core.ui.glanceCount
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.rememberModalBottomSheetState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Import (design §11): a WorkingHours backup (.wh), a CSV from another time tracker, or an ObsiTime JSON file.
 * By default it all goes into one file, "Obsi/ObsiTime/Imported from <Source>.md", so old time never fills the
 * daily notes and can be deleted in one go. Known apps (Toggl Track,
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
    var wh by remember { mutableStateOf<WorkingHours.Db?>(null) }
    var plan by remember { mutableStateOf<WorkingHours.Plan?>(null) }
    var into by remember { mutableStateOf(DataTools.Into.OneFile) }
    val st by app.tracker.state.collectAsState()
    // "Only days with a daily note" means something only with a vault, in daily-note mode.
    val noteMode = st.vault && st.shared.storage == StorageMode.DailyNote
    LaunchedEffect(noteMode) { if (!noteMode && into == DataTools.Into.NotedDays) into = DataTools.Into.DailyNotes }
    var renaming by remember { mutableStateOf<WorkingHours.Project?>(null) }

    fun reset() { rows = emptyList(); cols = emptyList(); json = null; mapping = false; hours = false; wh = null; plan = null }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            if (bytes == null) { say.show("Could not read that file"); return@launch }
            reset()
            // A WorkingHours backup (.wh): a gzipped SQLite database.
            if (WorkingHoursFile.isGzip(bytes) || bytes.take(15).toByteArray().contentEquals("SQLite format 3".toByteArray())) {
                val r = runCatching { withContext(Dispatchers.IO) { WorkingHoursFile.read(ctx, uri) } }
                r.onSuccess { db -> wh = db; plan = WorkingHours.defaultPlan(db); name = "WorkingHours"; known = true }
                    .onFailure { e -> say.show((e as? IllegalArgumentException)?.message ?: "Could not read that file") }
                return@launch
            }
            val text = bytes.toString(Charsets.UTF_8)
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

    val result = remember(rows, cols, hours, json, wh, plan) {
        val w = wh
        val p = plan
        when {
            w != null && p != null -> WorkingHours.entries(w, p)
            json != null -> json
            rows.size < 2 -> null
            else -> CsvImport.entries(rows, cols, hoursDuration = hours)
        }
    }
    val sum = result?.let { CsvImport.summary(it) }
    // With "Only days with a daily note": (days with no note, entries that leaves out), counted before importing.
    var noNote by remember { mutableStateOf(0 to 0) }
    LaunchedEffect(result, into, noteMode) {
        val r = result
        noNote = if (r == null || into != DataTools.Into.NotedDays) 0 to 0
        else runCatching { tools.withoutNote(r.entries.map { it.date }) }.getOrDefault(0 to 0)
    }
    // The app the rows came from: names the archive file ("Imported from WorkingHours.md").
    val source = when {
        wh != null -> "WorkingHours"
        json != null -> "ObsiTime backup"
        known -> name
        else -> "CSV"
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Import", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = Space.xxl)) {
            if (result == null) {
                EmptyState(
                    Icons.Rounded.UploadFile, "Bring your old time in",
                    "A WorkingHours backup (.wh), a CSV from Toggl Track, Clockify, Simple Time Tracker, aTimeLogger or any app with a start, an end and a name, or an ObsiTime JSON file.",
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

            val w = wh
            val p = plan
            if (w != null && p != null) WorkingHoursMapping(w, p, onPlan = { plan = it }, onRename = { renaming = it })

            Section("Where it goes") {
                Column(Modifier.padding(Space.s)) {
                    val file = tools.archivePath(source)
                    ChoiceCards(
                        listOfNotNull(DataTools.Into.OneFile, DataTools.Into.DailyNotes, DataTools.Into.NotedDays.takeIf { noteMode }), into,
                        label = {
                            when (it) {
                                DataTools.Into.OneFile -> "One file"
                                DataTools.Into.DailyNotes -> "Into my daily notes"
                                DataTools.Into.NotedDays -> "Only days with a daily note"
                            }
                        },
                        onPick = { into = it },
                        subtitle = {
                            when (it) {
                                DataTools.Into.OneFile -> "Goes into ${file.substringAfterLast('/')}, in ${file.substringBeforeLast('/')}. Counted with every day; delete the file and it is gone."
                                DataTools.Into.DailyNotes -> "Each day goes into its daily note when there is one. Days with no note go into the one file. No new notes are made."
                                DataTools.Into.NotedDays -> "Each day goes into its daily note. Days with no note are left out. No new notes are made."
                            }
                        },
                    )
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
                    ListRow(e.path, subtitle = e.note.takeIf { it.isNotBlank() }, value = "${im.date.substring(5)}  ${Hm.of(e.start)}–${Hm.of(end)}${if (end >= TimeDates.DAY) "+1" else ""}")
                }
            } else Caption("Nothing to import with these columns yet.")

            val count = (sum?.count ?: 0) - noNote.second
            if (sum != null && sum.count > 0) {
                Spacer(Modifier.height(Space.xl))
                PillButton(
                    when { busy -> "Importing…"; count == 1 -> "Import 1 entry"; else -> "Import ${"%,d".format(count)} entries" },
                    {
                        val r = result
                        busy = true
                        scope.launch {
                            val keep = wh?.let { db -> plan?.let { pl -> WorkingHours.rows(db, pl) } }.orEmpty()
                            val n = runCatching { tools.import(r.entries, into, keep, source) }
                            busy = false
                            n.onSuccess { done ->
                                reset()
                                val k = done.added
                                val left = if (done.noNoteDays > 0) " " + noNoteLine(done.noNoteDays) else ""
                                val text = when {
                                    k == 0 && done.noNoteDays > 0 -> "Nothing imported." + left
                                    k == 0 -> "All of it was here already"
                                    k == 1 -> "Imported 1 entry.$left"
                                    else -> "Imported ${"%,d".format(k)} entries.$left"
                                }.let { t -> if (left.isEmpty()) t.removeSuffix(".") else t }
                                if (k == 0) say.show(text) else say.show(text, "Undo") { scope.launch { runCatching { tools.undo(DataTools.Kind.Import) } } }
                            }.onFailure {
                                say.show(if (tools.canUndo(DataTools.Kind.Import)) "Import stopped. Undo import takes out what went in." else "Import stopped")
                            }
                        }
                    },
                    Modifier.padding(horizontal = Space.gutter),
                    enabled = !busy && count > 0,
                )
                val dates = if (sum.first == sum.last) sum.first else "${sum.first} to ${sum.last}"
                val paths = if (sum.paths == 1) "1 path" else "${sum.paths} paths"
                Caption(
                    "$dates, $paths." + (if (sum.skipped > 0) (if (wh != null) " ${sum.skipped} under a minute left out." else " ${sum.skipped} rows could not be read.") else "") +
                        (if (noNote.first > 0) " " + noNoteLine(noNote.first) else "") + " A second import adds nothing.",
                )
            }
        }
    }

    renaming?.let { project ->
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val current = plan?.paths?.get(project.id).orEmpty()
        SmoothSheet(onDismissRequest = { renaming = null }, sheetState = sheet) {
            Box(Modifier.navigationBarsPadding()) {
                TextStep("Path for ${project.name}", initial = current, placeholder = "Body/Eating", onBack = { renaming = null }) { t ->
                    val path = TimePaths.cleanPath(t)
                    val pl = plan
                    if (pl != null && path.isNotEmpty()) {
                        plan = pl.copy(paths = pl.paths + (project.id to path))
                    }
                    renaming = null
                }
            }
        }
    }
}

/** "40 days have no daily note and are left out." */
private fun noNoteLine(days: Int): String =
    if (days == 1) "1 day has no daily note and is left out." else "${"%,d".format(days)} days have no daily note and are left out."

/**
 * The WorkingHours choices: a path for each project (a new name keeps the old one as an old name), and what
 * each tag becomes. Tags that say how it went come first.
 */
@Composable
private fun WorkingHoursMapping(db: WorkingHours.Db, plan: WorkingHours.Plan, onPlan: (WorkingHours.Plan) -> Unit, onRename: (WorkingHours.Project) -> Unit) {
    val perProject = remember(db) { db.units.groupingBy { it.projectId }.eachCount() }
    val uses = remember(db) { WorkingHours.useCounts(db) }
    Section("Projects", footer = "Each project is a path. Tap one to give it another name, like Body/Eating. The old name still counts.") {
        db.projects.filter { (perProject[it.id] ?: 0) > 0 }.sortedBy { it.sortIndex }.forEach { pr ->
            val path = plan.paths[pr.id].orEmpty()
            ListRow(
                path, subtitle = if (TimePaths.keyOf(path) != TimePaths.keyOf(pr.name)) "Was ${pr.name}" else null,
                value = glanceCount(perProject[pr.id] ?: 0), onClick = { onRename(pr) },
            )
        }
    }
    val used = db.tags.filter { (uses[it.id] ?: 0) > 0 }.sortedBy { it.sortIndex }
    val rating = remember(db) { used.filter { WorkingHours.ratingOf(it.name) != null }.map { it.id }.toSet() }
    @Composable
    fun TagRow(t: WorkingHours.Tag) {
        val role = plan.roles[t.id] ?: WorkingHours.Role.Tag
        val home = plan.home[t.id]?.let { plan.paths[it] }
        val choices = WorkingHours.Role.entries.filter { it != WorkingHours.Role.Level || home != null }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val line = when (role) {
                    WorkingHours.Role.Level -> "$home/${t.name}"
                    WorkingHours.Role.Good -> "Rated Good"
                    WorkingHours.Role.Bad -> "Rated Bad"
                    WorkingHours.Role.Tag -> "#" + WorkingHours.slug(t.name)
                }
                Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            MenuChip(choices.map { MenuChoice(it.name, it.label) }, role.name, { id -> onPlan(plan.copy(roles = plan.roles + (t.id to WorkingHours.Role.valueOf(id)))) })
        }
    }
    if (rating.isNotEmpty()) Section("Tags that mean how it went", footer = "Good is ★5, Bad is ★1. Both on one entry means no rating.") {
        used.filter { it.id in rating }.forEach { TagRow(it) }
    }
    val rest = used.filter { it.id !in rating }
    if (rest.isNotEmpty()) Section("Other tags", footer = "A level goes under the project the tag is used with most. A tag stays a #tag in the note.") {
        rest.forEach { TagRow(it) }
    }
}
