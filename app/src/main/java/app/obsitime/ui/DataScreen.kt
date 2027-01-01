package app.obsitime.ui

import app.obsitime.data.Everything
import app.obsitime.system.EverythingFolder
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
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DriveFolderUpload
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import app.obsi.core.ui.sheetOrigin
import app.obsi.core.ui.rememberSheetOrigin
import androidx.compose.material.icons.rounded.Event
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
import app.obsi.core.export.ExportPanel
import app.obsi.core.ui.BackRow
import app.obsi.core.time.Entry
import app.obsi.core.time.TimeDates
import app.obsi.core.ui.Caption
import app.obsi.core.ui.CapsLabel
import app.obsi.core.ui.ChoiceCards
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
import app.obsitime.data.TimeReport
import app.obsitime.data.RestoreSummary
import app.obsitime.system.AutoBackup
import app.obsitime.system.Automation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import app.obsitime.data.WeekRules

/** A back button and the page's name: core's BackRow, the way every inner Settings page starts (core's own too). */
@Composable
internal fun DataPageTop(title: String, onBack: () -> Unit) = BackRow(title, onBack)

private fun copy(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13 and later show their own "Copied" note.
    if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}

private fun shortDate(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

/**
 * Settings › Export and import: export, backup and restore, import, and automation, for people who keep their data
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
    var calendarFill by remember { mutableStateOf(false) }
    val calendarOrigin = rememberSheetOrigin()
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
    // Export everything: one folder with entries, plans, goals and settings, made inside the folder you pick.
    var everythingIn by remember { mutableStateOf<Everything.Read?>(null) }
    val saveEverything = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree == null) return@rememberLauncherForActivityResult
        busy = "Saving everything…"
        scope.launch {
            val r = runCatching {
                val b = tools.everything()
                val files = withContext(Dispatchers.Default) { Everything.files(b) }
                withContext(Dispatchers.IO) { EverythingFolder.write(ctx, tree, "ObsiTime ${LocalDate.now()}", files) }
            }
            busy = null
            say.show(r.fold({ "Saved to $it" }, { "Could not save there. Try another folder." }))
        }
    }
    val openEverything = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree == null) return@rememberLauncherForActivityResult
        busy = "Reading the export…"
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) { Everything.read(EverythingFolder.reader(ctx, tree)) }
            }
            busy = null
            r.onSuccess { everythingIn = it }.onFailure { e ->
                say.show((e as? Everything.NotOurs)?.message ?: (e as? Backup.NotOurs)?.message ?: "Could not read that folder")
            }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree == null) return@rememberLauncherForActivityResult
        AutoBackup.setFolder(ctx, tree)
        tick++
        say.show("A backup goes there every week")
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Export and import", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = Space.xxl)) {
            Section("Export") {
                ListRow("Export", subtitle = "Report, spreadsheet, calendar, files", icon = Icons.Rounded.FileDownload, onClick = { exporting = true })
                ListRow("Everything", subtitle = "One folder: entries, plans, goals and settings", icon = Icons.Rounded.DriveFolderUpload, onClick = {
                    if (busy == null) runCatching { saveEverything.launch(null) }
                })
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
                ListRow("Import everything", subtitle = "A folder from Everything, for a new phone", icon = Icons.Rounded.DriveFolderUpload, onClick = {
                    if (busy == null) runCatching { openEverything.launch(null) }
                })
                androidx.compose.foundation.layout.Box(Modifier.sheetOrigin(calendarOrigin)) {
                    ListRow("Fill gaps from your calendar", subtitle = "Events in time you did not track", icon = Icons.Rounded.Event, value = "2 weeks", onClick = { calendarFill = true })
                }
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

    if (calendarFill) {
        val today = state.today?.date ?: todayYmd()
        CalendarFillSheet(TimeDates.addDays(today, -13), today, say, onDismiss = { calendarFill = false }, origin = calendarOrigin)
    }
    if (exporting) RangeExportSheet(tools, onDone = { msg -> exporting = false; msg?.let { say.show(it) } })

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

    everythingIn?.let { r ->
        EverythingSheet(r, tools, say, onDone = { everythingIn = null; tick++ })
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
private enum class ExportSpan(val label: String) {
    ThisWeek("This week"), LastWeek("Last week"), ThisMonth("This month"), LastMonth("Last month"), ThisYear("This year"), All("Everything"), Custom("Pick dates")
}

private fun spanOf(s: ExportSpan, custom: DateSpan?): DateSpan {
    val today = LocalDate.parse(todayYmd())
    val ymd = TimeDates.ymd(today)
    return when (s) {
        ExportSpan.All -> DateSpan.ALL
        ExportSpan.ThisWeek -> DateSpan(TimeDates.weekStartOf(ymd, WeekRules.current.weekStart), ymd)
        ExportSpan.LastWeek -> TimeDates.addDays(TimeDates.weekStartOf(ymd, WeekRules.current.weekStart), -7).let { a -> DateSpan(a, TimeDates.addDays(a, 6)) }
        ExportSpan.ThisMonth -> DateSpan(TimeDates.ymd(today.withDayOfMonth(1)), ymd)
        ExportSpan.LastMonth -> today.minusMonths(1).let { m -> DateSpan(TimeDates.ymd(m.withDayOfMonth(1)), TimeDates.ymd(m.withDayOfMonth(m.lengthOfMonth()))) }
        ExportSpan.ThisYear -> DateSpan(TimeDates.ymd(today.withDayOfYear(1)), ymd)
        ExportSpan.Custom -> custom ?: DateSpan(TimeDates.ymd(today.withDayOfMonth(1)), ymd)
    }
}

/** "14 to 20 Dec 2026", or "Everything". */
private fun spanWords(d: DateSpan): String = if (d.from == null || d.to == null) "Everything" else TimeReport.span(d.from, d.to)

private fun entriesWord(n: Int) = if (n == 1) "1 entry" else "${"%,d".format(n)} entries"

/**
 * Export: pick the dates (each with how many entries it holds), then core's Save and share sheet for them: the
 * report as PDF or Markdown, CSV, calendar, JSON, the vault's lines and the time files.
 */
@Composable
private fun RangeExportSheet(tools: DataTools, onDone: (String?) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var page by remember { mutableStateOf<String?>(null) }
    var span by remember { mutableStateOf(ExportSpan.ThisMonth) }
    var custom by remember { mutableStateOf<DateSpan?>(null) }
    val all by produceState<List<Entry>?>(null) { value = runCatching { tools.entries() }.getOrDefault(emptyList()) }
    val chosen = spanOf(span, custom)

    SmoothSheet(onDismissRequest = { onDone(null) }, sheetState = sheet) {
        SheetPages(page, onBack = { page = if (page == "formats" && span == ExportSpan.Custom) "dates" else null }, depth = { p -> when (p) { null -> 0; "dates" -> 1; else -> 2 } }) { p ->
            when (p) {
                "dates" -> {
                    val today = LocalDate.parse(todayYmd())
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
                            if (a != null && b != null) { custom = DateSpan(ymd(a), ymd(b)); span = ExportSpan.Custom; page = "formats" } else page = null
                        }, Modifier.padding(horizontal = Space.l), enabled = a != null)
                    }
                }
                "formats" -> {
                    val options = remember(chosen) { TimeExports.options(tools, chosen) }
                    ExportPanel(spanWords(chosen), options, heading = "Export", onBack = { page = if (span == ExportSpan.Custom) "dates" else null })
                }
                else -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = Space.l).padding(bottom = Space.l)) {
                    SheetHeader("Export", subtitle = "Pick the dates, then the file")
                    ChoiceCards(
                        ExportSpan.entries.toList(), span,
                        label = { it.label },
                        onPick = { if (it == ExportSpan.Custom) { page = "dates" } else { span = it; page = "formats" } },
                        subtitle = sub@{ s ->
                            if (s == ExportSpan.Custom && custom == null) return@sub null
                            val d = spanOf(s, custom)
                            val n = all?.count { d.has(it.date) }
                            val words = if (s == ExportSpan.All) null else spanWords(d)
                            listOfNotNull(words, n?.let { entriesWord(it) }).joinToString(" · ").ifEmpty { null }
                        },
                    )
                    Caption(if (all == null) "Reading your entries…" else "Reports count finished entries. A timer running now waits for the next one.")
                }
            }
        }
    }
}
