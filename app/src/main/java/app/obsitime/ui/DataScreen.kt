package app.obsitime.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Entry
import app.obsi.core.time.TimeDates
import app.obsi.core.ui.Caption
import app.obsi.core.ui.CapsLabel
import app.obsi.core.ui.ChoiceCards
import app.obsi.core.ui.FileExport
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.RoundIconButton
import app.obsi.core.ui.Section
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SheetPages
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.glanceCount
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Backup
import app.obsitime.data.BackupFile
import app.obsitime.data.DataTools
import app.obsitime.data.DateSpan
import app.obsitime.data.Export
import app.obsitime.data.ExportFormat
import app.obsitime.data.RestoreSummary
import app.obsitime.system.AutoBackup
import app.obsitime.system.Automation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A back button and the page's name, the way every inner Settings page starts. */
@Composable
internal fun DataPageTop(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
        Text(title, Modifier.padding(start = Space.l), style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
}

/** Makes a file with the type of the format picked, not one type fixed when the screen opened. */
private class SaveAs : ActivityResultContracts.CreateDocument("application/octet-stream") {
    var mime = "text/plain"
    override fun createIntent(context: Context, input: String): Intent = super.createIntent(context, input).setType(mime)
}

private fun copy(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13 and later show their own "Copied" note.
    if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}

private fun shortDate(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

/**
 * Settings › Your data: export, backup and restore, import, and automation, for people who keep their data
 * in more than one tool. One page; each action opens one sheet. Works the same with no vault.
 */
@Composable
fun DataScreen(say: Say, onBack: () -> Unit, openImport: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val tools = remember { DataTools(app) }
    val scope = rememberCoroutineScope()
    val state by app.tracker.state.collectAsState()
    val vault = app.tracker.treeUri() != null

    var exporting by remember { mutableStateOf(false) }
    var restoreFile by remember { mutableStateOf<Pair<BackupFile, RestoreSummary>?>(null) }
    var weekly by remember { mutableStateOf(false) }
    var recipe by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    // Bumped after a change, so rows that read files (undo, last backup) read again.
    var tick by remember { mutableIntStateOf(0) }
    var automation by remember { mutableStateOf(Automation.isOn(ctx)) }
    LaunchedEffect(Unit) { AutoBackup.arm(ctx) }

    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "Saving the backup…"
        scope.launch {
            val ok = runCatching {
                val made = tools.backup()
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(made.text.toByteArray(Charsets.UTF_8)) } }
                made.count
            }
            busy = null
            say.show(ok.fold({ n -> if (n == 1) "Saved 1 entry" else "Saved ${"%,d".format(n)} entries" }, { "Could not save the backup" }))
        }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "Reading the backup…"
        scope.launch {
            val r = runCatching {
                val text = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }
                val file = withContext(Dispatchers.Default) { Backup.read(text) }
                file to Backup.summary(file, tools.keysHere())
            }
            busy = null
            r.onSuccess { restoreFile = it }.onFailure { e -> say.show((e as? Backup.NotOurs)?.message ?: "Could not read that file") }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree == null) return@rememberLauncherForActivityResult
        AutoBackup.setFolder(ctx, tree)
        tick++
        say.show("A backup goes there every week")
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Your data", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = Space.xxl)) {
            Section("Export") {
                ListRow("Export", icon = Icons.Rounded.FileDownload, value = "CSV, JSON, Calendar", onClick = { exporting = true })
            }

            val last = remember(tick) { AutoBackup.lastAt(ctx) }
            val folder = remember(tick) { AutoBackup.folderName(ctx) }
            val failed = remember(tick) { AutoBackup.failed(ctx) }
            val canUndoRestore = remember(tick) { tools.canUndo(DataTools.Kind.Restore) }
            Section("Backup", footer = "One file with your settings, paths and every entry. A restore never adds an entry twice.") {
                ListRow("Make a backup", icon = Icons.Rounded.Save, onClick = { if (busy == null) saveBackup.launch("ObsiTime backup ${LocalDate.now()}.json") })
                ListRow("Restore a backup", icon = Icons.Rounded.Restore, onClick = { if (busy == null) openBackup.launch(arrayOf("application/json", "text/*", "application/octet-stream")) })
                ListRow(
                    "Every week", icon = Icons.Rounded.Backup,
                    subtitle = if (failed && folder != null) "The last one did not save. Pick the folder again." else null,
                    value = when {
                        folder == null -> "Off"
                        last > 0 -> shortDate(last)
                        else -> folder
                    },
                    onClick = { if (folder == null) { runCatching { pickFolder.launch(null) } } else { weekly = true } },
                )
                if (canUndoRestore) ListRow("Undo last restore", icon = Icons.AutoMirrored.Rounded.Undo, onClick = {
                    scope.launch {
                        val n = runCatching { tools.undo(DataTools.Kind.Restore) }.getOrDefault(0)
                        tick++
                        say.show(if (n == 1) "Took out 1 entry" else "Took out $n entries")
                    }
                })
            }

            val canUndoImport = remember(tick) { tools.canUndo(DataTools.Kind.Import) }
            Section("Import") {
                ListRow("Import from another app", icon = Icons.Rounded.UploadFile, value = "CSV, JSON", onClick = openImport)
                if (canUndoImport) ListRow("Undo last import", icon = Icons.AutoMirrored.Rounded.Undo, onClick = {
                    scope.launch {
                        val n = runCatching { tools.undo(DataTools.Kind.Import) }.getOrDefault(0)
                        tick++
                        say.show(if (n == 1) "Took out 1 entry" else "Took out $n entries")
                    }
                })
            }

            val example = state.recents.firstOrNull() ?: state.known.firstOrNull() ?: "School/Math"
            Section(
                "Automation",
                footer = if (automation) "Tap a line to copy it. Send broadcasts to the package app.obsitime." else "Tasker, Automate, MacroDroid or an NFC tag can start and stop timers.",
            ) {
                ListRow("Let other apps start and stop timers", onClick = { automation = !automation; Automation.setOn(ctx, automation) }) {
                    Switch(checked = automation, onCheckedChange = { automation = it; Automation.setOn(ctx, it) })
                }
                if (automation) {
                    ListRow("Tasker: Send Intent", subtitle = Automation.tasker(example).replace("\n", " · "), mono = true, onClick = { copy(ctx, "Tasker", Automation.tasker(example)) })
                    Automation.examples(example).forEach { (title, line) ->
                        ListRow(title, subtitle = line, mono = true, onClick = { copy(ctx, title, line) })
                    }
                }
            }
            if (automation) Section("Recipes") {
                ListRow("An NFC tag starts a path", icon = Icons.Rounded.Nfc, onClick = { recipe = "nfc" })
                ListRow("Arrive at a place, start Work", icon = Icons.Rounded.Place, onClick = { recipe = "place" })
            }

            Section(
                "In your vault",
                footer = if (vault) "Each entry is one line of plain markdown under # Time, readable by anything. With the Hours plugin, Dataview reads it through its API."
                else "Your time is kept on this phone. Link a vault and it moves into plain markdown notes.",
            ) {
                val api = "app.plugins.plugins.hours.api.range(\"2026-12-01\", \"2026-12-31\")"
                ListRow("Dataview", subtitle = api, icon = Icons.Rounded.Code, mono = true, onClick = { copy(ctx, "Dataview", api) })
            }

            busy?.let { Caption(it) }
        }
    }

    if (exporting) ExportSheet(tools, onDone = { msg -> exporting = false; msg?.let { say.show(it) } })

    restoreFile?.let { (file, sum) ->
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        SmoothSheet(onDismissRequest = { restoreFile = null }, sheetState = sheet) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.l).padding(bottom = Space.l)) {
                SheetHeader("Restore backup", subtitle = file.exported.take(10).takeIf { it.isNotEmpty() }?.let { "Made $it" })
                GroupCard {
                    ListRow("Entries", value = "%,d".format(sum.count))
                    if (sum.first.isNotEmpty()) ListRow("Dates", value = if (sum.first == sum.last) sum.first else "${sum.first} to ${sum.last}")
                    glanceCount(sum.paths)?.let { ListRow("Paths", value = it) }
                    if (sum.already > 0) ListRow("Already here", value = "%,d".format(sum.already))
                }
                Spacer(Modifier.height(Space.xl))
                PillButton(
                    if (sum.adding > 0) (if (sum.adding == 1) "Add 1 entry" else "Add ${"%,d".format(sum.adding)} entries") else "Nothing new to add",
                    {
                        restoreFile = null
                        busy = "Restoring…"
                        scope.launch {
                            val n = runCatching { tools.restore(file) }
                            busy = null
                            tick++
                            n.onSuccess { k ->
                                say.show(if (k == 1) "Restored 1 entry" else "Restored ${"%,d".format(k)} entries", "Undo") {
                                    scope.launch { runCatching { tools.undo(DataTools.Kind.Restore) }; tick++ }
                                }
                            }.onFailure { e -> say.show(e.message?.takeIf { it.length < 100 } ?: "Could not restore") }
                        }
                    },
                    enabled = sum.adding > 0,
                )
                Caption(Backup.summaryText(sum) + ". Entries already here stay as they are.")
            }
        }
    }

    if (weekly) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        SmoothSheet(onDismissRequest = { weekly = false }, sheetState = sheet) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.l).padding(bottom = Space.l)) {
                SheetHeader("Every week")
                val last = remember(tick) { AutoBackup.lastAt(ctx) }
                GroupCard {
                    ListRow("Folder", icon = Icons.Rounded.Folder, value = remember(tick) { AutoBackup.folderName(ctx) }, onClick = { runCatching { pickFolder.launch(null) } })
                    ListRow("Back up now", icon = Icons.Rounded.Save, value = if (last > 0) shortDate(last) else null, onClick = {
                        if (busy != null) return@ListRow
                        busy = "Saving the backup…"
                        scope.launch {
                            val name = AutoBackup.run(app)
                            busy = null
                            tick++
                            say.show(if (name != null) "Saved $name" else "Could not save it. Pick the folder again.")
                        }
                    })
                }
                Spacer(Modifier.height(Space.xl))
                PillButton("Stop weekly backups", { AutoBackup.setFolder(ctx, null); weekly = false; tick++ }, tone = PillTone.Quiet)
                Caption("The newest ${AutoBackup.KEEP} stay in the folder. Older ones go.")
            }
        }
    }

    recipe?.let { r ->
        val example = state.recents.firstOrNull() ?: state.known.firstOrNull() ?: "School/Math"
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val (title, steps, line) = when (r) {
            "nfc" -> Triple(
                "NFC tag",
                listOf("Get an NFC tag and an app that writes them, like NFC Tools.", "Write a link record (URL) to the tag.", "Tap the phone on the tag to start the path. A second tag with obsitime://stop stops it."),
                "obsitime://toggle?path=${example.replace(" ", "%20")}",
            )
            else -> Triple(
                "Arrive at a place",
                listOf("In Tasker, make a Profile: State › Net › Wifi Connected (your work network), or Location.", "Add a Task with the action System › Send Intent, as below.", "Add an Exit Task that sends app.obsitime.action.STOP."),
                "Action: app.obsitime.action.START\nExtra: path:Work\nPackage: app.obsitime\nTarget: Broadcast Receiver",
            )
        }
        SmoothSheet(onDismissRequest = { recipe = null }, sheetState = sheet) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.l).padding(bottom = Space.l)) {
                SheetHeader(title)
                GroupCard {
                    Column(Modifier.padding(Space.l), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Space.s)) {
                        steps.forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodyLarge) }
                    }
                }
                CapsLabel(if (r == "nfc") "Write this to the tag" else "The Send Intent action")
                GroupCard {
                    Text(
                        line, Modifier.padding(Space.l),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(Space.xl))
                PillButton("Copy", { copy(ctx, title, line); recipe = null })
                Caption("Works while Let other apps start and stop timers is on.")
            }
        }
    }
}

/** The ranges an export offers. */
private enum class ExportSpan(val label: String) { All("Everything"), ThisMonth("This month"), LastMonth("Last month"), ThisYear("This year"), Custom("Pick dates") }

private fun spanOf(s: ExportSpan, custom: DateSpan?): DateSpan {
    val today = LocalDate.now()
    return when (s) {
        ExportSpan.All -> DateSpan.ALL
        ExportSpan.ThisMonth -> DateSpan(TimeDates.ymd(today.withDayOfMonth(1)), TimeDates.ymd(today))
        ExportSpan.LastMonth -> today.minusMonths(1).let { m -> DateSpan(TimeDates.ymd(m.withDayOfMonth(1)), TimeDates.ymd(m.withDayOfMonth(m.lengthOfMonth()))) }
        ExportSpan.ThisYear -> DateSpan(TimeDates.ymd(today.withDayOfYear(1)), TimeDates.ymd(today))
        ExportSpan.Custom -> custom ?: DateSpan(TimeDates.ymd(today.withDayOfMonth(1)), TimeDates.ymd(today))
    }
}

private fun hint(f: ExportFormat) = when (f) {
    ExportFormat.Csv -> "A row per entry, for Excel, Sheets and other trackers"
    ExportFormat.Json -> "Everything, with your settings and paths"
    ExportFormat.Ics -> "An event per entry, for any calendar"
    ExportFormat.Markdown -> "The same lines as your vault"
}

/**
 * Export: pick the range and the format, then save the file to a folder or send it to an app. The count of
 * what goes in shows before anything is made.
 */
@Composable
private fun ExportSheet(tools: DataTools, onDone: (String?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var page by remember { mutableStateOf<String?>(null) }
    var span by remember { mutableStateOf(ExportSpan.ThisMonth) }
    var custom by remember { mutableStateOf<DateSpan?>(null) }
    var format by remember { mutableStateOf(ExportFormat.Csv) }
    var busy by remember { mutableStateOf(false) }
    val all by produceState<List<Entry>?>(null) { value = runCatching { tools.entries() }.getOrDefault(emptyList()) }
    val chosen = spanOf(span, custom)
    val count = all?.count { chosen.has(it.date) }
    val contract = remember { SaveAs() }
    val saver = rememberLauncherForActivityResult(contract) { uri: Uri? ->
        val list = all
        if (uri == null || list == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val ok = runCatching {
                val made = withContext(Dispatchers.Default) { tools.make(list, format, chosen) }
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(made.text.toByteArray(Charsets.UTF_8)) } }
            }.isSuccess
            busy = false
            onDone(if (ok) "Saved" else "Could not save the file")
        }
    }

    SmoothSheet(onDismissRequest = { onDone(null) }, sheetState = sheet) {
        SheetPages(page, onBack = { page = null }) { p ->
            if (p == "dates") {
                val today = LocalDate.now()
                fun ms(d: String?) = d?.let { LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
                val picker = rememberDateRangePickerState(
                    initialSelectedStartDateMillis = ms(custom?.from) ?: ms(TimeDates.ymd(today.withDayOfMonth(1))),
                    initialSelectedEndDateMillis = ms(custom?.to) ?: ms(TimeDates.ymd(today)),
                )
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = Space.l)) {
                    SheetHeader("Pick dates", onBack = { page = null })
                    DateRangePicker(picker, Modifier.fillMaxWidth().height(440.dp), title = null, showModeToggle = true)
                    val a = picker.selectedStartDateMillis
                    val b = picker.selectedEndDateMillis ?: a
                    PillButton("Use these dates", {
                        fun ymd(m: Long) = TimeDates.ymd(Instant.ofEpochMilli(m).atZone(ZoneOffset.UTC).toLocalDate())
                        if (a != null && b != null) { custom = DateSpan(ymd(a), ymd(b)); span = ExportSpan.Custom }
                        page = null
                    }, Modifier.padding(horizontal = Space.l), enabled = a != null)
                }
                return@SheetPages
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = Space.l).padding(bottom = Space.l)) {
                SheetHeader("Export", trailing = {
                    IconButton(
                        onClick = {
                            val list = all ?: return@IconButton
                            busy = true
                            scope.launch {
                                val made = runCatching { withContext(Dispatchers.Default) { tools.make(list, format, chosen) } }.getOrNull()
                                val sent = made != null && runCatching {
                                    val tmp = File(ctx.cacheDir, "export-out").apply { mkdirs() }.resolve(made.name)
                                    withContext(Dispatchers.IO) { tmp.writeText(made.text, Charsets.UTF_8) }
                                    FileExport.send(ctx, tmp, made.name, format.mime)
                                }.getOrDefault(false)
                                busy = false
                                if (sent) onDone(null) else Toast.makeText(ctx, "Could not make the file", Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = !busy && (count ?: 0) > 0,
                        modifier = Modifier.padding(end = Space.xs),
                    ) { Icon(Icons.Rounded.Share, "Send to an app") }
                })
                CapsLabel("Range")
                ChoiceCards(
                    ExportSpan.entries.toList(), span,
                    label = { it.label },
                    onPick = { if (it == ExportSpan.Custom) { page = "dates" } else { span = it } },
                    subtitle = { s -> if (s == ExportSpan.Custom) custom?.let { c -> if (c.from == c.to) c.from else "${c.from} to ${c.to}" } else null },
                )
                CapsLabel("Format")
                ChoiceCards(
                    ExportFormat.entries.toList(), format,
                    label = { it.label },
                    onPick = { format = it },
                    icon = { f -> when (f) { ExportFormat.Csv -> Icons.Rounded.TableChart; ExportFormat.Json -> Icons.Rounded.Code; ExportFormat.Ics -> Icons.Rounded.Event; ExportFormat.Markdown -> Icons.Rounded.Description } },
                    subtitle = { hint(it) },
                )
                Spacer(Modifier.height(Space.xl))
                PillButton(if (busy) "Making the file…" else "Save to a file", {
                    contract.mime = format.mime
                    if (all == null) return@PillButton
                    saver.launch(if (chosen == DateSpan.ALL) Export.fileName(null, null, format) else Export.fileName(chosen.from, chosen.to, format))
                }, enabled = !busy && (count ?: 0) > 0)
                Caption(
                    when {
                        count == null -> "Reading your entries…"
                        count == 0 -> "Nothing in this range."
                        count == 1 -> "1 entry."
                        else -> "${"%,d".format(count)} entries."
                    },
                )
            }
        }
    }
}
