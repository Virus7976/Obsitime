package app.obsitime.data

import app.obsi.core.time.DailyTasks
import app.obsi.core.time.TaskFormat
import app.obsitime.system.PhoneBackupSync
import app.obsi.core.export.ExportNames
import app.obsi.core.time.BuildInput
import app.obsi.core.time.DayBuild
import app.obsi.core.time.Entry
import app.obsi.core.time.Lines
import app.obsi.core.time.PathRow
import app.obsi.core.time.SafTimeIo
import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimeDoc
import app.obsi.core.time.TimeIo
import app.obsi.core.time.TimeLine
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeShared
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeStore
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.CompletableDeferred
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** A date range for an export; null ends mean "from the first" or "to the last". */
data class DateSpan(val from: String?, val to: String?) {
    fun has(date: String) = (from == null || date >= from) && (to == null || date <= to)

    companion object {
        val ALL = DateSpan(null, null)
    }
}

/** A made export: its text, how many entries are in it, and the name to save it as. */
data class Made(val text: String, val count: Int, val name: String, val format: ExportFormat)

/**
 * Your data, on the phone: reads every entry for export and backup, and writes imported and restored entries
 * where the storage mode says, with or without a vault. Every write runs on the tracker's one writer, so it
 * never races a start or a stop, and is listed in a file on the phone so Undo takes out exactly those lines.
 *
 * Imports go in an `import` region (design §11), by default in one archive file per source
 * ("Obsi/ObsiTime/Imported from WorkingHours.md") that core reads for every date. A restore puts each entry
 * back in its own device's region. In daily-note mode a day with no note goes to the Waiting file, so neither
 * makes a pile of new notes.
 *
 * Before an import or restore changes a file, a copy of it as it was is kept on the phone (time-snapshots/),
 * until Undo has taken every line out again.
 */
class DataTools(private val app: ObsiTimeApp) {
    enum class Kind(val log: String) { Import("time-data-import.tsv"), Restore("time-data-restore.tsv") }

    private val linked get() = app.tracker.treeUri() != null
    private val where get() = if (linked) "vault" else "phone"
    private val store: TimeStore get() = app.tracker.store

    /** The files of where time goes now: the vault folder, or the phone's own folder. */
    private fun io(): TimeIo = if (linked) SafTimeIo(app) { app.tracker.treeUri() } else FileTimeIo(File(app.filesDir, PhoneLog.FOLDER))

    /** Runs [fn] on the tracker's writer (one change at a time, in order) and hands back its result. */
    private suspend fun <T> serial(fn: suspend () -> T): T {
        val done = CompletableDeferred<T>()
        app.tracker.launch {
            try { done.complete(fn()) } catch (e: Throwable) { done.completeExceptionally(e) }
        }
        return done.await()
    }

    /** How exports write: zones, old names, and Round times and rates (Settings › Storage, a path's Rate). */
    fun options(): ExportOptions = ExportOptions(
        ZoneId.systemDefault(), store.shared.devices, store.aliases::resolve,
        step = Rounding.step(chosenSettings(), Rounding.EXPORT), rows = store.rowMap(),
    )

    /** Each goal over [from]..[to] for the report: the path, the goal in words, and "Hit 18 of 22 days". */
    suspend fun goalLines(from: String, to: String): List<TimeReport.GoalLine> {
        val rows = app.tracker.state.value.rows.values.filter { !it.archived }
        val goals = rows.mapNotNull { r -> Goals.parse(r.goal)?.let { r.path to it } }.sortedBy { it.first.lowercase() }
        if (goals.isEmpty()) return emptyList()
        val today = TimeDates.ymd(LocalDate.now())
        val days = runCatching { app.tracker.days(from, minOf(to, today)) }.getOrDefault(emptyList())
        if (days.isEmpty()) return emptyList()
        // Weeks start as Settings › Plan says, as in Review.
        val weekStart = WeekRules.current.weekStart
        return goals.map { (path, g) ->
            val prog = Goals.progress(g, path, days)
            TimeReport.GoalLine(path, g.words, prog?.first ?: 0, prog?.second ?: 0, Goals.hits(g, path, days, today, weekStart)?.words.orEmpty())
        }
    }

    /**
     * Every entry, every device, with the ends worked out: an open entry that a later start closed gets that
     * start as its end; only what runs now stays open. Oldest first.
     */
    suspend fun entries(): List<Entry> = serial { readAll() }

    private fun readAll(): List<Entry> {
        val s = store
        val raw = s.allEntries(s.shared.storage).flatMap { it.entries } + s.waitingEntries() + s.archiveEntries().flatMap { it.entries }
        val all = raw.distinctBy { "${it.device}|${it.date}|${it.id}" }
        return DayBuild.resolveEnds(BuildInput(all, s.aliases, s.nowPoint())).map { d ->
            if (d.entry.end == null && !d.running) d.entry.copy(end = d.until) else d.entry
        }.let(Export::sorted)
    }

    /** The keys (date and id) of every entry here, for a merge. */
    suspend fun keysHere(): Set<String> = serial { readAll().map { Backup.keyOf(it) }.toSet() }

    private fun now(): String = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX"))

    /**
     * The settings as chosen. On the phone the store runs with pinned ones (every entry in one file), so the
     * phone's own settings file is read instead; that is what a vault gets later, and what a backup must hold.
     */
    private fun chosenSettings() =
        if (linked) store.shared else io().readOrNull(TimeShared.SHARED_PATH)?.let { runCatching { TimeShared.readShared(it) }.getOrNull() } ?: store.shared

    /** An export of [span] in [format]. JSON carries the settings and paths too. */
    suspend fun export(format: ExportFormat, span: DateSpan): Made = serial { make(readAll(), format, span) }

    /** An export made from entries read already ([entries]). Pure apart from the settings it reads. */
    fun make(all: List<Entry>, format: ExportFormat, span: DateSpan): Made {
        val list = all.filter { span.has(it.date) }
        val text = Export.write(format, list, chosenSettings(), store.rows, now(), options())
        val name = if (span == DateSpan.ALL) Export.fileName(null, null, format)
        else Export.fileName(span.from ?: list.firstOrNull()?.date, span.to ?: list.lastOrNull()?.date, format)
        return Made(text, list.size, name, format)
    }

    /**
     * The time files themselves (month notes, daily notes, import archives, Waiting) that hold an entry in [span],
     * as (path in the vault or phone folder, text), as they are on disk. For "Time files (zip)".
     */
    suspend fun rawFiles(span: DateSpan): List<Pair<String, String>> = serial {
        val s = store
        val files = s.allEntries(s.shared.storage).map { f -> f.path to f.entries.map { it.date } } +
            s.archiveEntries().map { f -> f.path to f.entries.map { it.date } } +
            listOf(TimeStore.WAITING_PATH to s.waitingEntries().map { it.date })
        val io = io()
        filesIn(files, span).mapNotNull { p -> io.readOrNull(p)?.let { p to it } }
    }

    /** True when reports can go into the vault (one is linked). */
    val canSaveToVault: Boolean get() = linked

    /**
     * Saves a Markdown report as a note at "Obsi/ObsiTime/Reports/<name>.md", replacing one of the same name.
     * Never read back as time: the folder holds no time regions, and month files are read only from the top.
     * Returns the note's path.
     */
    suspend fun saveReport(name: String, text: String): String = serial {
        check(linked) { "Link a vault first." }
        val path = reportPath(name)
        val io = io()
        if (io.readOrNull(path) == null) io.create(path, text) else io.process(path) { text }
        path
    }

    /** The full backup: settings, paths and every entry, as one JSON file. */
    suspend fun backup(): Made = export(ExportFormat.Json, DateSpan.ALL).let { it.copy(name = "ObsiTime backup ${java.time.LocalDate.now()}.json") }

    // ------------------------------------------------------------ Everything

    /** All of it for Export everything: entries, settings, paths, each day's plan and rating, this phone's settings. */
    suspend fun everything(): Everything.Bundle = serial {
        val io = io()
        val shared = io.readOrNull(TimeShared.SHARED_PATH)
        Everything.Bundle(
            entries = readAll(),
            settings = chosenSettings(),
            rows = store.rows,
            sharedText = shared,
            // Plans, ratings, ticked daily tasks and the one thing live in daily notes, so only a vault has them.
            days = if (linked) Everything.daysIn(
                store, io,
                runCatching { DailyTasks.parse(shared.orEmpty()) }.getOrDefault(emptyList()),
                runCatching { TaskFormat.fromTasksPlugin(io.readOrNull(Pyramid.TASKS_PLUGIN_JSON)) }.getOrDefault(TaskFormat.EMOJI),
            ) else emptyMap(),
            phoneText = PhoneBackup.text(app.phone.value, PhoneBackupSync.id(app), now()),
            exported = now(),
            options = options(),
        )
    }

    /** What Import everything did, and whether this phone took the export's phone settings. */
    data class EverythingDone(val done: Everything.Done, val phoneSettings: Boolean)

    /**
     * Imports an Export everything folder into the linked vault ([Everything.importInto]). This phone takes the
     * export's phone settings only while its own are still as new.
     */
    suspend fun importEverything(r: Everything.Read): EverythingDone {
        check(linked) { "Link a vault first." }
        val done = serial { Everything.importInto(store, io(), r) }
        var phone = false
        val p = r.phone
        if (p != null && PhoneBackup.isDefault(app.phone.value)) {
            PhoneBackupSync.accept(app, p)
            phone = true
        }
        app.tracker.load()
        runCatching { store.updateTotals(r.backup.entries.map { it.date }.distinct()) }
        app.tracker.refreshSync(recents = true)
        return EverythingDone(done, phone)
    }

    // ------------------------------------------------------------ Writing

    private fun header(path: String, date: String): String = when {
        store.isArchive(path) -> "---\ntags: [hours-log]\n---\n"
        store.shared.storage == StorageMode.Month -> "---\ntags: [hours-log]\nmonth: ${date.take(7)}\n---\n"
        store.shared.storage == StorageMode.Year -> "---\ntags: [hours-log]\nyear: ${date.take(4)}\n---\n"
        else -> "---\ntags: [hours-log]\n---\n"
    }

    /**
     * Where imported time goes. [OneFile] keeps old time apart: all of it in one archive file ([archivePath]),
     * counted by Today, Log and Review like any day, and gone in one go when the file is deleted.
     * [DailyNotes] puts each day's lines in that day's note when it exists, and days with no note in the one file.
     * [NotedDays] puts each day's lines in that day's note and leaves out days with no note (daily-note mode only).
     */
    enum class Into { OneFile, DailyNotes, NotedDays }

    /**
     * The one file an import from [source] goes in: "Obsi/ObsiTime/Imported from WorkingHours.md". Entries sit
     * under day headings in its `import` region. Core (and the Hours plugin) read every such file for every
     * date; tracking never writes there.
     */
    fun archivePath(source: String): String = store.archivePath(source)

    /** The file an entry of [date] goes in, and whether it has day headings. Never makes a daily note. */
    private fun target(has: (String) -> Boolean, date: String, into: Into = Into.DailyNotes, source: String = ""): Pair<String, Boolean> {
        val s = store
        if (into == Into.OneFile) return s.archivePath(source) to true
        if (s.shared.storage != StorageMode.DailyNote) return s.sourceFor(date).let { it.path to it.dayHeadings }
        val dp = s.dailyPathFor(date)
        // An import's day with no daily note goes into its archive file (a restore still uses Waiting): never hundreds of new notes, never a full Waiting file.
        return if (has(date)) dp to false else if (source.isNotBlank()) s.archivePath(source) to true else TimeStore.WAITING_PATH to true
    }

    /**
     * Whether a date has its daily note, asked many times: the daily notes folder is listed once (a year of
     * imports costs one listing, not a read per entry). If the listing fails, each date's note is read once.
     */
    private fun noteLookup(io: TimeIo): (String) -> Boolean {
        val s = store
        val listed = runCatching { io.list(s.dailyConfig().folder).mapNotNull { s.dateOf(it) }.toHashSet() }.getOrNull()
        val asked = HashMap<String, Boolean>()
        return { d -> listed?.contains(d) ?: asked.getOrPut(d) { io.readOrNull(s.dailyPathFor(d)) != null } }
    }

    /** Daily-note mode with a vault: the only place "Only days with a daily note" means anything. */
    private val noteMode get() = linked && store.shared.storage == StorageMode.DailyNote

    /**
     * For "Only days with a daily note", before importing: how many of [dates]' days have no daily note, and how
     * many entries that leaves out. (0, 0) outside daily-note mode.
     */
    suspend fun withoutNote(dates: List<String>): Pair<Int, Int> = serial {
        if (!noteMode) return@serial 0 to 0
        val has = noteLookup(io())
        val (_, days) = onlyNotedDays(dates, has) { it }
        days to dates.count { !has(it) }
    }

    /**
     * Writes [list] (entries with their dates). [device] null = each entry's own device (a restore); else that
     * region (imports go in "import"). An entry already in its region with the same date and id is left alone.
     * Returns how many lines were added.
     */
    private suspend fun write(list: List<Imported>, kind: Kind, device: String?, into: Into = Into.DailyNotes, source: String = "", lookup: ((String) -> Boolean)? = null): Int {
        val io = io()
        val log = StringBuilder()
        var n = 0
        val byFile = LinkedHashMap<String, Pair<Boolean, MutableList<Imported>>>()
        val none: (String) -> Boolean = { false }
        val has = if (into == Into.OneFile || store.shared.storage != StorageMode.DailyNote) none else lookup ?: noteLookup(io)
        for (x in list) {
            val (path, dayHeadings) = target(has, x.date, into, source)
            byFile.getOrPut(path) { dayHeadings to ArrayList() }.second += x
        }
        try {
            for ((path, v) in byFile) {
                val (dayHeadings, items) = v
                // A copy of the file as it was, on the phone, before the first line goes in.
                snapshot(kind, path, io.readOrNull(path))
                if (io.readOrNull(path) == null) io.create(path, header(path, items.first().date))
                val place = store.place(dayHeadings)
                // Filled inside the change and taken after it: a vault write may run the change again on a fresher read.
                var fileLog = ""
                var fileN = 0
                io.process(path) { t ->
                    val l = Lines(t)
                    val logHere = StringBuilder()
                    var nHere = 0
                    // What the file has already, read once: an entry with the same date and id is not added again.
                    val have = TimeDoc.parseDoc(l, if (dayHeadings) "" else items.first().date).entries.map { "${it.date}|${it.id}" }.toHashSet()
                    val fresh = items.filter { have.add("${it.date}|${it.entry.id}") }.map { x ->
                        TimeDoc.cleanDevice(device ?: x.entry.device.ifEmpty { store.device }) to
                            x.copy(entry = x.entry.copy(path = TimePaths.cleanPath(x.entry.path), device = "", date = "", line = -1, hasId = true))
                    }
                    for ((dev, group) in fresh.groupBy({ it.first }, { it.second })) {
                        // Hundreds of lines into one file (a year of imports) are put in at once; a few, one by one.
                        if (!dayHeadings || group.size < 20 || !putMany(l, dev, group, place)) {
                            for (x in group) TimeDoc.putEntry(l, dev, x.date, x.entry, place)
                        }
                        for (x in group) logHere.append(where).append('\t').append(path).append('\t').append(dev).append('\t').append(x.date).append('\t').append(x.entry.id).append('\n')
                        nHere += group.size
                    }
                    fileLog = logHere.toString()
                    fileN = nHere
                    l.toString()
                }
                log.append(fileLog)
                n += fileN
            }
        } finally {
            // Whatever went in is listed, even when a later file failed, so Undo can still take it out.
            runCatching { File(app.filesDir, kind.log).appendText(log.toString()) }
            // Written past the store: its kept parses are dropped, so the next read sees these lines.
            store.clearCache()
        }
        return n
    }

    /** What an import did: [added] lines, and [noNoteDays] days left out because they have no daily note. */
    data class ImportDone(val added: Int, val noNoteDays: Int = 0)

    /**
     * Imports rows into the `import` region: by default into the archive file for [source] (the app the rows
     * came from, "WorkingHours"). With [Into.NotedDays], days with no daily note are left out and counted.
     */
    suspend fun import(list: List<Imported>, into: Into = Into.OneFile, rows: List<PathRow> = emptyList(), source: String = "another app"): ImportDone = serial {
        // Colours and old names first, so the entries show under their colours as soon as they land.
        if (rows.isNotEmpty()) mergeRows(io(), rows)
        var todo = list
        var noNote = 0
        var lookup: ((String) -> Boolean)? = null
        if (into == Into.NotedDays && noteMode) {
            val has = noteLookup(io())
            val (keep, days) = onlyNotedDays(list, has) { it.date }
            todo = keep
            noNote = days
            lookup = has
        }
        val n = if (todo.isEmpty()) 0 else write(todo, Kind.Import, Tracker.IMPORT, into, source, lookup)
        if (rows.isNotEmpty()) app.tracker.load()
        // Time kept in its archive file writes no totals into the daily notes: they stay as they were.
        if (into != Into.OneFile) runCatching { store.updateTotals(todo.map { it.date }.distinct()) }
        app.tracker.refreshSync(recents = true)
        ImportDone(n, noNote)
    }

    /**
     * Restores a backup: entries not here go back in their own device's region; path rows are merged (what is
     * set here stays, empty fields and old names are filled in); the settings are used only when there is no
     * settings file yet. Returns how many entries were added.
     */
    suspend fun restore(file: BackupFile): Int = serial {
        val io = io()
        restoreSettings(io, file)
        val here = readAll().map { Backup.keyOf(it) }.toSet()
        val add = Backup.toAdd(file, here).map { Imported(it.date, it) }
        val n = write(add, Kind.Restore, null)
        // Settings and paths may have changed: read everything again (on the phone this re-reads its own file).
        app.tracker.load()
        runCatching { store.updateTotals(add.map { it.date }.distinct()) }
        n
    }

    private fun restoreSettings(io: TimeIo, file: BackupFile) {
        if (file.settings == null && file.rows.isEmpty()) return
        if (io.readOrNull(TimeShared.SHARED_PATH) == null) {
            val base = file.settings ?: chosenSettings()
            io.create(TimeShared.SHARED_PATH, TimeShared.newSharedFile(base))
        }
        mergeRows(io, file.rows)
    }

    /** Merges path rows into the settings file (made when missing): what is set stays, the rest is filled in. */
    private fun mergeRows(io: TimeIo, rows: List<PathRow>) {
        if (rows.isEmpty()) return
        if (io.readOrNull(TimeShared.SHARED_PATH) == null) io.create(TimeShared.SHARED_PATH, TimeShared.newSharedFile(chosenSettings()))
        io.process(TimeShared.SHARED_PATH) { t ->
            val l = Lines(t)
            val have = TimeShared.readRows(l).associateBy { TimePaths.keyOf(it.path) }
            for (r in rows) Backup.mergeRow(have[TimePaths.keyOf(r.path)], r)?.let { TimeShared.setRow(l, it) }
            l.toString()
        }
    }

    // ------------------------------------------------------------ Snapshots

    /** Copies of each file an import (or restore) changed, as it was before, kept on the phone until Undo. */
    fun snapshots(kind: Kind) = Snapshots(File(app.filesDir, "time-snapshots/${kind.name.lowercase()}"))

    private fun snapshot(kind: Kind, path: String, text: String?) = snapshots(kind).take(where, path, text)

    private fun clearSnapshots(kind: Kind) = snapshots(kind).clear()

    // ------------------------------------------------------------ Undo

    /** True when there is an import (or restore) to undo, here or from before 1.0. */
    fun canUndo(kind: Kind): Boolean =
        File(app.filesDir, kind.log).length() > 0 || (kind == Kind.Import && app.tracker.canUndoImport())

    /** Takes out exactly the lines the imports (or restores) added. Returns how many went. */
    suspend fun undo(kind: Kind): Int {
        var n = serial {
            val f = File(app.filesDir, kind.log)
            val rows = runCatching { f.readLines() }.getOrDefault(emptyList()).mapNotNull { it.split('\t').takeIf { p -> p.size == 5 } }
            // Lines written to the other place (before a vault was linked, or after) cannot be reached from here.
            val mine = rows.filter { it[0] == where }
            val io = io()
            var gone = 0
            var failed = false
            for ((path, list) in mine.groupBy { it[1] }) {
                if (io.readOrNull(path) == null) continue
                var goneHere = 0
                val r = runCatching { io.process(path) { t ->
                    val l = Lines(t)
                    goneHere = removeMany(l, list.map { Triple(it[2], it[3], it[4]) }.toSet())
                    // An import region left empty goes too.
                    for (dev in list.map { it[2] }.distinct()) dropIfEmpty(l, dev)
                    l.toString()
                } }
                if (r.isFailure) { failed = true; continue }
                gone += goneHere
                // An archive file that held only this import goes as a whole.
                if (store.isArchive(path) && io.readOrNull(path)?.let { onlyHeader(it) } == true) runCatching { io.delete(path) }
            }
            store.clearCache()
            if (failed) {
                // What could not be taken out stays listed (and its copy kept), so Undo can try again.
                val left = mine.filter { row -> io.readOrNull(row[1])?.let { t -> TimeDoc.parseDoc(t, row[3]).entries.any { it.device == row[2] && it.date == row[3] && it.id == row[4] } } == true }
                runCatching { f.writeText((rows.filter { it[0] != where } + left).joinToString("") { it.joinToString("\t") + "\n" }) }
            } else {
                f.delete()
                clearSnapshots(kind)
            }
            runCatching { store.updateTotals(mine.filter { !store.isArchive(it[1]) }.map { it[3] }.distinct()) }
            app.tracker.refreshSync(recents = true)
            gone
        }
        if (kind == Kind.Import && app.tracker.canUndoImport()) n += runCatching { app.tracker.undoImport() }.getOrDefault(0)
        return n
    }

    companion object {
        /** Where a report note goes: always under Obsi/ObsiTime, with a name safe on every vault. */
        fun reportPath(name: String): String =
            "Obsi/ObsiTime/Reports/" + ExportNames.fileName(name, "md")

        /** The paths (in order, each once) of the files with at least one entry dated inside [span]. */
        fun filesIn(files: List<Pair<String, List<String>>>, span: DateSpan): List<String> =
            files.filter { (_, dates) -> dates.any { span.has(it) } }.map { it.first }.distinct()

        /**
         * "Only days with a daily note": the items whose date has a note ([hasNote] is asked once per date), and
         * how many dates had none. Order is kept.
         */
        fun <T> onlyNotedDays(items: List<T>, hasNote: (String) -> Boolean, dateOf: (T) -> String): Pair<List<T>, Int> {
            val asked = HashMap<String, Boolean>()
            val keep = items.filter { asked.getOrPut(dateOf(it)) { hasNote(dateOf(it)) } }
            return keep to asked.values.count { !it }
        }

        /**
         * Removes [device]'s region when nothing is left in it. A line in it that ObsiTime cannot read (typed there
         * by hand) keeps the region, and itself. True when the region went.
         */
        fun dropIfEmpty(l: Lines, device: String): Boolean {
            val p = TimeDoc.parseDoc(l, "x")
            if (p.regions.none { it.device == device } || p.entries.any { it.device == device } || p.bad.any { it.device == device }) return false
            return TimeDoc.removeRegion(l, device)
        }

        private val DAY_HEADING = Regex("""^#{1,6}\s+\d{4}-\d{2}-\d{2}\s*$""")

        /** True when a file holds nothing but front matter and blank lines (an archive emptied by Undo). */
        fun onlyHeader(text: String): Boolean {
            val l = Lines(text)
            val fm = app.obsi.core.time.TimeFrontmatter.fmRange(l)
            val from = if (fm != null) fm[1] + 1 else 0
            return (from until l.length).all { l[it].isBlank() }
        }
        private val MARKER = Regex("""^/?hours\s""")

        /**
         * Removes the line of [id] in [device]'s region on [date]. Ids made from start and path repeat on other
         * days, so the date must match too. A day heading left with nothing under it goes as well.
         */
        fun removeOne(l: Lines, device: String, date: String, id: String): Boolean = removeMany(l, setOf(Triple(device, date, id))) > 0

        /**
         * Removes every line in [targets] (device, date, id), reading the file once. Day headings inside our
         * regions left with nothing under them go too; nothing outside the regions is touched.
         */
        fun removeMany(l: Lines, targets: Set<Triple<String, String, String>>): Int {
            if (targets.isEmpty()) return 0
            // A daily note has no day headings: its entries take the note's date, the one in the targets.
            val p = TimeDoc.parseDoc(l, targets.first().second)
            val lines = p.entries.filter { Triple(it.device, it.date, it.id) in targets }.map { it.line }.distinct().sortedDescending()
            for (i in lines) l.remove(i)
            if (lines.isEmpty()) return 0
            for (r in TimeDoc.findRegions(l).sortedByDescending { it.open }) {
                for (i in r.end downTo r.open + 1) {
                    if (i >= l.length || !DAY_HEADING.matches(l[i])) continue
                    val next = l.lines.getOrNull(i + 1)
                    if (next == null || next.isBlank() || DAY_HEADING.matches(next) || MARKER.containsMatchIn(next.trimStart('%', ' '))) l.remove(i)
                }
            }
            return lines.size
        }

        /**
         * Puts many entries into [device]'s region of a file with day headings in one go: the region's lines are
         * written again, each day under its heading in date order, each day's lines by start. Returns false (and
         * changes nothing) when the region holds a line it cannot read, so that line is never lost.
         */
        fun putMany(l: Lines, device: String, items: List<Imported>, place: app.obsi.core.time.Place): Boolean {
            if (TimeDoc.findRegions(l).none { it.device == device }) TimeDoc.ensureRegion(l, device, place)
            val p = TimeDoc.parseDoc(l, "")
            if (p.bad.any { it.device == device }) return false
            val r = TimeDoc.findRegions(l).firstOrNull { it.device == device } ?: return false
            data class Line(val date: String, val start: Int, val text: String)
            val old = p.entries.filter { it.device == device }.map { Line(it.date, it.start, l[it.line]) }
            val add = items.map { Line(it.date, it.entry.start, TimeLine.formatLine(it.entry)) }
            val body = (old + add).groupBy { it.date }.toSortedMap().flatMap { (d, xs) -> listOf("## $d") + xs.sortedBy { it.start }.map { it.text } }
            val count = r.end - r.open
            if (count > 0) l.remove(r.open + 1, count)
            l.insert(r.open + 1, body)
            return true
        }
    }
}
