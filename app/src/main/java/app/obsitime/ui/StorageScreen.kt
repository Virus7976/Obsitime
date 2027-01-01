package app.obsitime.ui

import app.obsi.core.time.TimeDates
import app.obsitime.data.Hm
import app.obsitime.data.MinEntry
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.ConflictCopy
import app.obsi.core.time.KeyName
import app.obsi.core.time.StorageMode
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.Section
import app.obsi.core.ui.SheetHeader
import app.obsitime.ObsiTimeApp
import app.obsitime.data.FreshStart
import app.obsitime.data.SettingChoices
import app.obsi.core.ui.RowAction
import app.obsitime.system.MorningNote
import kotlinx.coroutines.launch

/**
 * Storage (design §4.7): where entries go and what goes in the front matter. Every choice is written to
 * Obsi/ObsiTime/ObsiTime.md, so the phone and the desktop always agree.
 */
@Composable
fun StorageScreen(say: Say, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val st by app.tracker.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    val s = st.shared
    val scope = rememberCoroutineScope()
    var moveFrom by remember { mutableStateOf<Pair<StorageMode, Int>?>(null) }
    var copies by remember { mutableStateOf<List<ConflictCopy>>(emptyList()) }
    var freshPick by remember { mutableStateOf(false) }
    LaunchedEffect(st.loaded) { copies = runCatching { app.tracker.conflicts() }.getOrDefault(emptyList()) }
    val daily = app.tracker.obsidianDaily()

    fun set(field: String, f: (app.obsi.core.time.TimeSettings) -> app.obsi.core.time.TimeSettings) = app.tracker.setShared(field, f)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Storage", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            Section("Where entries go", footer = when (s.storage) {
                StorageMode.DailyNote -> "In a Time section of each daily note, with totals in its front matter. No new files."
                StorageMode.Month -> "One file a month in ${s.folder}."
                StorageMode.Year -> "One file a year in ${s.folder}."
            }) {
                ChoiceRow("Save in", SettingChoices.STORAGE, s.storage.id) { id ->
                    val from = s.storage
                    val to = StorageMode.of(id) ?: return@ChoiceRow
                    set("storage") { it.copy(storage = to) }
                    scope.launch {
                        val n = runCatching { app.tracker.countIn(from) }.getOrDefault(0)
                        if (n > 0) moveFrom = from to n
                    }
                }
                if (s.storage != StorageMode.DailyNote) {
                    TextRow("Folder", s.folder, "Obsi/ObsiTime") { v -> set("folder") { it.copy(folder = v.ifEmpty { "Obsi/ObsiTime" }) } }
                    if (s.storage == StorageMode.Month) TextRow("File name", s.monthName, "YYYY-MM") { v -> set("monthName") { it.copy(monthName = v.ifEmpty { "YYYY-MM" }) } }
                    else TextRow("File name", s.yearName, "YYYY") { v -> set("yearName") { it.copy(yearName = v.ifEmpty { "YYYY" }) } }
                }
                // core min-entry: a stop shorter than this is a mis-tap and is not kept (Keep on the stop undoes it).
                ChoiceRow("Shortest entry to keep", MinEntry.ROWS, MinEntry.of(s).toString(),
                    subtitle = "Shorter stops are not kept, with Keep to undo") { v -> set("minEntry") { it.copy(minEntry = v.toInt()) } }
            }

            if (s.storage == StorageMode.DailyNote) Section("Daily notes", footer = "Empty fields use Obsidian's own daily note settings" + when (daily.source) {
                "periodic-notes" -> " (from Periodic Notes)."
                "daily-notes" -> " (from Daily notes)."
                else -> "."
            }) {
                TextRow("Folder", s.dailyFolder, daily.folder.ifEmpty { "vault root" }) { v -> set("dailyFolder") { it.copy(dailyFolder = v) } }
                TextRow("Date format", s.dailyFormat, daily.format.ifEmpty { "YYYY-MM-DD" }) { v -> set("dailyFormat") { it.copy(dailyFormat = v) } }
                TextRow("Template", s.dailyTemplate, daily.template.ifEmpty { "none" }) { v -> set("dailyTemplate") { it.copy(dailyTemplate = v) } }
                TextRow("Section heading", s.dailyHeading, "Time") { v -> set("dailyHeading") { it.copy(dailyHeading = v.ifEmpty { "Time" }) } }
                if (st.vault) {
                    val make = when { !s.createDaily -> "never"; phone.morningNote -> "morning"; else -> "track" }
                    ChoiceRow(
                        "Make the daily note", SettingChoices.MAKE_DAILY, make,
                        subtitle = when (make) {
                            "track" -> "From your template, the first time you track that day"
                            "morning" -> "From your template each morning, even if you track nothing"
                            else -> "Entries wait until you make the note"
                        },
                    ) { id ->
                        if ((id != "never") != s.createDaily) set("createDaily") { it.copy(createDaily = id != "never") }
                        app.phone.update { it.copy(morningNote = id == "morning") }
                        MorningNote.arm(app)
                        if (id == "morning") scope.launch {
                            if (runCatching { app.tracker.morningNote() }.getOrDefault(false)) say.show("Made today's note")
                        }
                    }
                    if (make == "morning") TextRow("Make it at", Hm.ofText(phone.morningNoteAt), Hm.of(6 * 60)) { v ->
                        SettingChoices.clockOrNull(v)?.let { t -> app.phone.update { it.copy(morningNoteAt = t) }; MorningNote.arm(app) }
                    }
                }
                SwitchRow("List entries in the note", "Off: only totals in the front matter", s.listEntries) { on -> set("listEntries") { it.copy(listEntries = on) } }
                ListRow("Add the Time section to my template", onClick = {
                    scope.launch {
                        val p = runCatching { app.tracker.addSectionToTemplate() }.getOrNull()
                        say.show(if (p == null) "No daily template found" else "Added to $p")
                    }
                })
            }

            Section("Front matter", footer = "Keys like ${s.keyPrefix}total: 6h 10m. Plain values, so Bases and Dataview can sort them.") {
                SwitchRow("Totals in the front matter", null, s.totals) { on -> set("totals") { it.copy(totals = on) } }
                if (s.totals) {
                    TextRow("Key prefix", s.keyPrefix, "time-") { v -> set("keyPrefix") { it.copy(keyPrefix = v) } }
                    KeyName.entries.forEach { k ->
                        SwitchRow(when (k) { KeyName.Total -> "Total"; KeyName.Untracked -> "Not tracked"; KeyName.Good -> "Good time"; KeyName.Rating -> "Average rating"; KeyName.Paths -> "Time per path" }, null, k in s.keys) { on ->
                            set("keys") { it.copy(keys = if (on) (it.keys + k).distinct().sortedBy { x -> x.ordinal } else it.keys - k) }
                        }
                    }
                    if (KeyName.Paths in s.keys) ChoiceRow("Path depth", listOf("1" to "Top level", "2" to "Two levels", "3" to "Three levels"), s.keyDepth.toString()) { v -> set("keyDepth") { it.copy(keyDepth = v.toInt()) } }
                    ChoiceRow("Who writes totals", (listOf(phone.device, s.totalsWriter) + s.devices.keys + "desktop").filter { it.isNotBlank() }.distinct().map { it to if (it == phone.device) "This phone" else it }, s.totalsWriter,
                        subtitle = "One writer avoids sync conflicts") { v -> set("totalsWriter") { it.copy(totalsWriter = v) } }
                }
            }

            // Round times: in every storage mode, since Review and exports round too. Entries keep the exact minute.
            Section("Round times", footer = if (s.rounding > 1) "Entries keep the exact minute. Only what is shown or sent rounds." else null) {
                ChoiceRow("Round times", SettingChoices.ROUNDING, s.rounding.toString(), subtitle = if (s.rounding > 1) null else "Exact minutes") { v ->
                    set("rounding") { it.copy(rounding = v.toInt()) }
                }
                if (s.rounding > 1) ChoiceRow("Round in", SettingChoices.ROUNDING_SCOPE, s.roundingScope, subtitle = SettingChoices.roundingScopeWords(s.roundingScope)) { v ->
                    set("roundingScope") { it.copy(roundingScope = v) }
                }
            }

            // Fresh start: learning starts over from a day you pick (the shared learn-from). The time log stays.
            Section("Fresh start", footer = "Usual times, suggestions and setup tips learn only from this day on. Your time log stays as it is.") {
                val canUndo = s.learnFrom != null && FreshStart.canUndo(phone.freshAt, System.currentTimeMillis())
                ListRow(
                    "Fresh start", onClick = { freshPick = true },
                    subtitle = if (s.learnFrom == null) "Learn only from a day you pick" else FreshStart.words(s.learnFrom),
                    trailing = if (canUndo) ({
                        RowAction("Undo", {
                            app.tracker.undoFreshStart()
                            say.show(FreshStart.words(TimeDates.parseYmd(phone.freshBefore)))
                        })
                    }) else null,
                )
            }

            Section("This phone", footer = "Entries from this phone are kept under this name, so two devices never write the same lines.") {
                TextRow("Device name", phone.device, "phone") { v -> app.tracker.renameDevice(v) }
            }

            if (copies.isNotEmpty()) Section("Sync copies", footer = "Your sync app made these copies when two devices wrote at once. Merge keeps every entry from both.") {
                copies.forEach { c ->
                    ListRow(c.copy.substringAfterLast('/'), subtitle = "Merge into ${c.original.substringAfterLast('/')}", onClick = {
                        scope.launch {
                            val n = runCatching { app.tracker.merge(c.copy, c.original) }.getOrDefault(0)
                            copies = copies - c
                            say.show("Merged $n entries")
                        }
                    })
                }
            }
        }
    }

    if (freshPick) FreshStartPicker(
        s.learnFrom,
        onDismiss = { freshPick = false },
        onPick = { d ->
            freshPick = false
            app.tracker.freshStart(d)
            say.show(if (d == null) "Learning from all days" else FreshStart.words(d))
        },
    )

    moveFrom?.let { (from, n) ->
        // A question about the screen's own data: a sheet with one main answer, like every Obsi sheet.
        val sheet = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        SmoothSheet(onDismissRequest = { moveFrom = null }, sheetState = sheet) {
            Column(
                Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l),
                verticalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                SheetHeader(if (n == 1) "Move 1 entry?" else "Move $n entries?")
                Text(
                    "They are still in the old place. Moving puts everything in one place, and checks each one before the old copy goes.",
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PillButton("Move", {
                    moveFrom = null
                    scope.launch {
                        val r = runCatching { app.tracker.move(from) }.getOrNull()
                        say.show(if (r == null) "Could not move them" else if (r.kept > 0) "Moved ${r.moved}. ${r.kept} kept in the old place." else "Moved ${r.moved}")
                    }
                }, Modifier.padding(top = Space.s))
                PillButton("Leave them", { moveFrom = null }, tone = PillTone.Quiet)
            }
        }
    }
}

/** Fresh start's day: today by default, never a day to come; All days takes `learn-from` away again. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun FreshStartPicker(current: java.time.LocalDate?, onDismiss: () -> Unit, onPick: (java.time.LocalDate?) -> Unit) {
    val utc = java.time.ZoneOffset.UTC
    val today = todayDate()
    val st = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = today.atStartOfDay(utc).toInstant().toEpochMilli(),
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                !java.time.Instant.ofEpochMilli(utcTimeMillis).atZone(utc).toLocalDate().isAfter(today)
        },
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                onPick(st.selectedDateMillis?.let { java.time.Instant.ofEpochMilli(it).atZone(utc).toLocalDate() } ?: today)
            }) { Text("Learn from then") }
        },
        dismissButton = {
            androidx.compose.foundation.layout.Row {
                if (current != null) androidx.compose.material3.TextButton(onClick = { onPick(null) }) { Text("All days") }
                androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    ) { androidx.compose.material3.DatePicker(st) }
}
