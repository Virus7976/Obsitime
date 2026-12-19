package app.obsitime.data

import app.obsi.core.time.BuildInput
import app.obsi.core.time.DayBuild
import app.obsi.core.time.Entry
import app.obsi.core.time.Lines
import app.obsi.core.time.SafTimeIo
import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimeDoc
import app.obsi.core.time.TimeIo
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeShared
import app.obsi.core.time.TimeStore
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.CompletableDeferred
import java.io.File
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
 * Imports go in an `import` region (design §11); a restore puts each entry back in its own device's region.
 * In daily-note mode a day with no note goes to the Waiting file, so neither makes a pile of new notes.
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

    fun options(): ExportOptions = ExportOptions(ZoneId.systemDefault(), store.shared.devices, store.aliases::resolve)

    /**
     * Every entry, every device, with the ends worked out: an open entry that a later start closed gets that
     * start as its end; only what runs now stays open. Oldest first.
     */
    suspend fun entries(): List<Entry> = serial { readAll() }

    private fun readAll(): List<Entry> {
        val s = store
        val raw = s.allEntries(s.shared.storage).flatMap { it.entries } + s.waitingEntries()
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

    /** The full backup: settings, paths and every entry, as one JSON file. */
    suspend fun backup(): Made = export(ExportFormat.Json, DateSpan.ALL).let { it.copy(name = "ObsiTime backup ${java.time.LocalDate.now()}.json") }

    // ------------------------------------------------------------ Writing

    private fun header(storage: StorageMode, date: String): String = when (storage) {
        StorageMode.Month -> "---\ntags: [hours-log]\nmonth: ${date.take(7)}\n---\n"
        StorageMode.Year -> "---\ntags: [hours-log]\nyear: ${date.take(4)}\n---\n"
        StorageMode.DailyNote -> "---\ntags: [hours-log]\n---\n"
    }

    /** The file an entry of [date] goes in, and whether it has day headings. Never makes a daily note. */
    private fun target(io: TimeIo, date: String): Pair<String, Boolean> {
        val s = store
        if (s.shared.storage != StorageMode.DailyNote) return s.sourceFor(date).let { it.path to it.dayHeadings }
        val dp = s.dailyPathFor(date)
        return if (io.readOrNull(dp) != null) dp to false else TimeStore.WAITING_PATH to true
    }

    /**
     * Writes [list] (entries with their dates). [device] null = each entry's own device (a restore); else that
     * region (imports go in "import"). An entry already in its region with the same date and id is left alone.
     * Returns how many lines were added.
     */
    private suspend fun write(list: List<Imported>, kind: Kind, device: String?): Int {
        val io = io()
        val log = StringBuilder()
        var n = 0
        val byFile = LinkedHashMap<String, Pair<Boolean, MutableList<Imported>>>()
        for (x in list) {
            val (path, dayHeadings) = target(io, x.date)
            byFile.getOrPut(path) { dayHeadings to ArrayList() }.second += x
        }
        try {
            for ((path, v) in byFile) {
                val (dayHeadings, items) = v
                if (io.readOrNull(path) == null) io.create(path, header(store.shared.storage, items.first().date))
                io.process(path) { t ->
                    val l = Lines(t)
                    for (x in items) {
                        val dev = TimeDoc.cleanDevice(device ?: x.entry.device.ifEmpty { store.device })
                        val have = TimeDoc.parseDoc(l, if (dayHeadings) "" else x.date).entries.any { it.id == x.entry.id && it.date == x.date }
                        if (have) continue
                        val e = x.entry.copy(path = TimePaths.cleanPath(x.entry.path), device = "", date = "", line = -1, hasId = true)
                        TimeDoc.putEntry(l, dev, x.date, e, store.place(dayHeadings))
                        n++
                        log.append(where).append('\t').append(path).append('\t').append(dev).append('\t').append(x.date).append('\t').append(e.id).append('\n')
                    }
                    l.toString()
                }
            }
        } finally {
            // Whatever went in is listed, even when a later file failed, so Undo can still take it out.
            runCatching { File(app.filesDir, kind.log).appendText(log.toString()) }
        }
        return n
    }

    /** Imports rows into the `import` region. Returns how many were added. */
    suspend fun import(list: List<Imported>): Int = serial {
        val n = write(list, Kind.Import, Tracker.IMPORT)
        runCatching { store.updateTotals(list.map { it.date }.distinct()) }
        app.tracker.refreshSync(recents = true)
        n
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
        if (file.rows.isEmpty()) return
        io.process(TimeShared.SHARED_PATH) { t ->
            val l = Lines(t)
            val have = TimeShared.readRows(l).associateBy { TimePaths.keyOf(it.path) }
            for (r in file.rows) Backup.mergeRow(have[TimePaths.keyOf(r.path)], r)?.let { TimeShared.setRow(l, it) }
            l.toString()
        }
    }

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
            for ((path, list) in mine.groupBy { it[1] }) {
                if (io.readOrNull(path) == null) continue
                io.process(path) { t ->
                    val l = Lines(t)
                    for (r in list) if (removeOne(l, r[2], r[3], r[4])) gone++
                    // An import region left empty goes too.
                    val p = TimeDoc.parseDoc(l, "x")
                    for (dev in list.map { it[2] }.distinct()) {
                        if (p.entries.none { it.device == dev } && p.bad.none { it.device == dev } && p.regions.any { it.device == dev }) TimeDoc.removeRegion(l, dev)
                    }
                    l.toString()
                }
            }
            f.delete()
            runCatching { store.updateTotals(mine.map { it[3] }.distinct()) }
            app.tracker.refreshSync(recents = true)
            gone
        }
        if (kind == Kind.Import && app.tracker.canUndoImport()) n += runCatching { app.tracker.undoImport() }.getOrDefault(0)
        return n
    }

    companion object {
        private val DAY_HEADING = Regex("""^#{1,6}\s+\d{4}-\d{2}-\d{2}\s*$""")
        private val MARKER = Regex("""^/?hours\s""")

        /**
         * Removes the line of [id] in [device]'s region on [date]. Ids made from start and path repeat on other
         * days, so the date must match too. A day heading left with nothing under it goes as well.
         */
        fun removeOne(l: Lines, device: String, date: String, id: String): Boolean {
            // A daily note has no day headings: its entries take the note's date, which is [date].
            val p = TimeDoc.parseDoc(l, date)
            val e = p.entries.firstOrNull { it.id == id && it.device == device && it.date == date } ?: return false
            l.remove(e.line)
            val h = e.line - 1
            if (h >= 0 && DAY_HEADING.matches(l[h])) {
                val next = l.lines.getOrNull(h + 1)
                if (next == null || next.isBlank() || DAY_HEADING.matches(next) || MARKER.containsMatchIn(next.trimStart('%', ' '))) l.remove(h)
            }
            return true
        }
    }
}
