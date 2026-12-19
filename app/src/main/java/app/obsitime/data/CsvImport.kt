package app.obsitime.data

import app.obsi.core.time.Entry
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeLine
import app.obsi.core.time.TimePaths
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/** What a column holds. */
enum class Col(val label: String) {
    Skip("Skip"), Start("Start"), End("End"), Date("Date"), StartTime("Start time"), EndTime("End time"), EndDate("End date"),
    Duration("Duration"), Activity("Activity"), Category("Category"), Tags("Tags"), Note("Note"), Rating("Rating"),
}

/** A known app's export: which header means what, so the mapping step is skipped. */
data class Preset(val id: String, val name: String, val columns: Map<String, Col>)

/** One entry to import, with the day it goes under. */
data class Imported(val date: String, val entry: Entry)

/** What the summary before the import says. */
data class ImportSummary(val count: Int, val first: String, val last: String, val paths: Int, val skipped: Int)

/**
 * CSV import (design §11): read the file, guess the columns (or take a preset), and turn the rows into entries.
 * Pure: the writing is in [Importer]. Ids come from a hash of start and path, so a second import adds nothing.
 */
object CsvImport {
    /**
     * The export headers of other time trackers. A header mapped to [Col.Skip] is known but not needed; it
     * still counts toward telling the apps apart. Toggl and Clockify are their "Detailed" CSV reports.
     */
    val PRESETS = listOf(
        Preset("stt", "Simple Time Tracker", mapOf(
            "activity name" to Col.Activity, "time started" to Col.Start, "time ended" to Col.End, "comment" to Col.Note,
            "categories" to Col.Category, "record tags" to Col.Tags, "duration" to Col.Skip, "duration minutes" to Col.Skip,
        )),
        Preset("toggl", "Toggl Track", mapOf(
            "user" to Col.Skip, "email" to Col.Skip, "client" to Col.Skip, "project" to Col.Category, "task" to Col.Skip,
            "description" to Col.Activity, "billable" to Col.Skip, "start date" to Col.Date, "start time" to Col.StartTime,
            "end date" to Col.EndDate, "end time" to Col.EndTime, "duration" to Col.Duration, "tags" to Col.Tags,
        )),
        Preset("clockify", "Clockify", mapOf(
            "project" to Col.Category, "client" to Col.Skip, "description" to Col.Activity, "task" to Col.Skip, "user" to Col.Skip,
            "group" to Col.Skip, "email" to Col.Skip, "tags" to Col.Tags, "billable" to Col.Skip, "start date" to Col.Date,
            "start time" to Col.StartTime, "end date" to Col.EndDate, "end time" to Col.EndTime, "duration (h)" to Col.Duration,
            "duration (decimal)" to Col.Skip,
        )),
        Preset("atimelogger", "aTimeLogger", mapOf("activity type" to Col.Activity, "duration" to Col.Duration, "from" to Col.Start, "to" to Col.End, "comment" to Col.Note)),
        Preset("sp", "Super Productivity", mapOf("project" to Col.Category, "title" to Col.Activity, "date" to Col.Date, "start" to Col.StartTime, "end" to Col.EndTime, "time spent" to Col.Duration, "notes" to Col.Note, "tags" to Col.Tags)),
    )

    /** Reads CSV (or tab- or semicolon-separated) text into rows of cells. Quotes and line breaks in quotes work. */
    fun parse(text: String): List<List<String>> {
        val t = text.removePrefix("\uFEFF")
        val first = t.lineSequence().firstOrNull().orEmpty()
        val sep = listOf(',', ';', '\t').maxByOrNull { c -> first.count { it == c } } ?: ','
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < t.length) {
            val c = t[i]
            when {
                quoted && c == '"' && i + 1 < t.length && t[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == sep -> { row += cell.toString(); cell.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < t.length && t[i + 1] == '\n') i++
                    row += cell.toString(); cell.clear()
                    if (row.any { it.isNotBlank() }) rows += row
                    row = ArrayList()
                }
                else -> cell.append(c)
            }
            i++
        }
        row += cell.toString()
        if (row.any { it.isNotBlank() }) rows += row
        return rows
    }

    /**
     * The app this header row came from, or null. Most of a preset's headers must be there (3, and at least 60%),
     * so a plain "start,end,notes" file is never mistaken for one app's export.
     */
    fun detect(header: List<String>): Preset? {
        val h = header.map { it.trim().lowercase() }.toSet()
        // The columns a preset reads decide whether it fits; its known extra columns break a tie between two apps.
        return PRESETS.filter { p ->
            val used = p.columns.filterValues { it != Col.Skip }.keys
            used.count { it in h } >= maxOf(3, (used.size * 3 + 4) / 5)
        }.maxByOrNull { p -> p.columns.keys.count { it in h } }
    }

    /** A guess for each column from its header. */
    fun guess(header: List<String>): List<Col> {
        detect(header)?.let { p -> return header.map { p.columns[it.trim().lowercase()] ?: Col.Skip } }
        return header.map { raw ->
            val h = raw.trim().lowercase()
            when {
                h in setOf("start", "started", "from", "begin", "start datetime", "time started") -> Col.Start
                h in setOf("end", "ended", "to", "stop", "finish", "end datetime", "time ended") -> Col.End
                h == "date" || h == "day" || h == "start date" -> Col.Date
                h == "start time" -> Col.StartTime
                h == "end date" -> Col.EndDate
                h == "end time" -> Col.EndTime
                "duration" in h || h == "minutes" || h == "time spent" -> Col.Duration
                h in setOf("activity", "task", "name", "title", "description", "activity name", "activity type") -> Col.Activity
                h in setOf("category", "project", "group", "categories", "folder") -> Col.Category
                "tag" in h -> Col.Tags
                h in setOf("note", "notes", "comment", "comments") -> Col.Note
                h in setOf("rating", "score", "mood") -> Col.Rating
                else -> Col.Skip
            }
        }
    }

    private val DATE_TIME = listOf(
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm",
        "yyyy/MM/dd HH:mm:ss", "yyyy/MM/dd HH:mm", "dd.MM.yyyy HH:mm:ss", "dd.MM.yyyy HH:mm",
        "MM/dd/yyyy HH:mm:ss", "MM/dd/yyyy HH:mm", "MM/dd/yyyy h:mm a", "M/d/yyyy H:mm", "M/d/yyyy h:mm a",
    ).map { DateTimeFormatter.ofPattern(it, java.util.Locale.US) }
    private val DATES = listOf("yyyy-MM-dd", "yyyy/MM/dd", "dd.MM.yyyy", "MM/dd/yyyy", "M/d/yyyy").map { DateTimeFormatter.ofPattern(it, java.util.Locale.US) }
    private val TIMES = listOf("HH:mm:ss", "HH:mm", "H:mm", "h:mm a", "h:mm:ss a").map { DateTimeFormatter.ofPattern(it, java.util.Locale.US) }

    fun dateTime(s: String): LocalDateTime? {
        val t = s.trim()
        if (t.isEmpty()) return null
        runCatching { return OffsetDateTime.parse(t).toLocalDateTime() }
        runCatching { return java.time.Instant.parse(t).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime() }
        for (f in DATE_TIME) runCatching { return LocalDateTime.parse(t, f) }
        return null
    }

    fun date(s: String): LocalDate? {
        val t = s.trim()
        for (f in DATES) runCatching { return LocalDate.parse(t, f) }
        return dateTime(t)?.toLocalDate()
    }

    fun time(s: String): LocalTime? {
        val t = s.trim().uppercase()
        for (f in TIMES) runCatching { return LocalTime.parse(t, f) }
        return dateTime(s)?.toLocalTime()
    }

    /** Minutes from "1:30:00", "1:30", "90", "1.5" (hours, when the header says so) or "1h 30m". */
    fun minutes(s: String, hours: Boolean = false): Int? {
        val t = s.trim().lowercase()
        if (t.isEmpty()) return null
        Regex("""^(\d+):(\d{1,2})(?::(\d{1,2}))?$""").find(t)?.let { m ->
            val (a, b, c) = m.destructured
            return if (c.isNotEmpty()) a.toInt() * 60 + b.toInt() + (c.toInt() + 30) / 60 else a.toInt() * 60 + b.toInt()
        }
        Regex("""^(?:(\d+)\s*h)?\s*(?:(\d+)\s*m(?:in)?)?$""").find(t)?.takeIf { it.value.isNotBlank() }?.let { m ->
            return (m.groupValues[1].toIntOrNull() ?: 0) * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
        }
        val n = t.replace(',', '.').toDoubleOrNull() ?: return null
        return Math.round(if (hours) n * 60 else n).toInt()
    }

    /** The path for a row: Category/Activity, renamed by [aliases] (old name → path). */
    fun pathOf(category: String, activity: String, aliases: Map<String, String>): String {
        val raw = listOf(category, activity).map { it.trim().replace("/", "-") }.filter { it.isNotEmpty() }.distinct().joinToString("/")
        aliases.entries.firstOrNull { it.key.equals(raw, true) || it.key.equals(activity.trim(), true) }?.let { return TimePaths.cleanPath(it.value) }
        return TimePaths.cleanPath(raw)
    }

    /** 1–5 from a rating cell ("4", "★4", "4/5", "80%"), or null. */
    fun rating(s: String): Int? {
        val t = s.trim().removePrefix("★")
        Regex("""^(\d+(?:\.\d+)?)\s*/\s*(\d+)$""").find(t)?.let { m ->
            val v = m.groupValues[1].toDouble() / m.groupValues[2].toDouble()
            return (Math.round(v * 4) + 1).toInt().coerceIn(1, 5)
        }
        if (t.endsWith("%")) return t.dropLast(1).toDoubleOrNull()?.let { (Math.round(it / 25) + 1).toInt().coerceIn(1, 5) }
        return t.toDoubleOrNull()?.let { Math.round(it).toInt() }?.takeIf { it in 1..5 }
    }

    data class Result(val entries: List<Imported>, val skipped: Int)

    /**
     * Turns rows (header first) into entries with [cols]. A row with no start, or no end or duration, or no path
     * is skipped and counted. An entry that runs past midnight stays under its start day, as "+1".
     */
    fun entries(rows: List<List<String>>, cols: List<Col>, aliases: Map<String, String> = emptyMap(), hoursDuration: Boolean = false): Result {
        val out = ArrayList<Imported>()
        var skipped = 0
        fun cell(r: List<String>, c: Col) = cols.indexOf(c).takeIf { it >= 0 }?.let { r.getOrNull(it) }.orEmpty()
        for (r in rows.drop(1)) {
            val start = dateTime(cell(r, Col.Start)) ?: run {
                val d = date(cell(r, Col.Date)) ?: return@run null
                val t = time(cell(r, Col.StartTime)) ?: return@run null
                LocalDateTime.of(d, t)
            }
            var end = dateTime(cell(r, Col.End)) ?: start?.let { s ->
                val t = time(cell(r, Col.EndTime)) ?: return@let null
                val d = date(cell(r, Col.EndDate))
                if (d != null) LocalDateTime.of(d, t)
                else LocalDateTime.of(s.toLocalDate(), t).let { if (it.isBefore(s)) it.plusDays(1) else it }
            }
            if (end == null && start != null) minutes(cell(r, Col.Duration), hoursDuration)?.let { end = start.plusMinutes(it.toLong()) }
            // Simple Time Tracker lists every category of an activity ("Work, Study"): the first one is its place.
            val path = pathOf(cell(r, Col.Category).split(',').first(), cell(r, Col.Activity), aliases)
            val e = end
            if (start == null || e == null || path.isEmpty() || !e.isAfter(start)) { skipped++; continue }
            val date = TimeDates.ymd(start)
            val startMin = start.hour * 60 + start.minute
            val endMin = (java.time.Duration.between(start.toLocalDate().atStartOfDay(), e).toMinutes()).toInt()
            if (endMin <= startMin) { skipped++; continue }
            val tags = cell(r, Col.Tags).split(',', ';', '|').map { it.trim().removePrefix("#").replace(' ', '-') }.filter { it.isNotEmpty() }
            val note = (listOf(cell(r, Col.Note).trim()) + tags.map { "#$it" }).filter { it.isNotEmpty() }.joinToString(" ")
            out += Imported(date, Entry(TimeLine.derivedId(startMin, path), startMin, endMin, path, rating(cell(r, Col.Rating)), note, hasId = true))
        }
        return Result(out.distinctBy { it.date + "|" + it.entry.id }, skipped)
    }

    /** An ObsiTime JSON file (export or backup) as import rows, ids kept, so importing it twice adds nothing. */
    fun fromObsiTime(file: BackupFile): Result =
        Result(file.entries.filter { it.end != null }.map { e -> Imported(e.date, e.copy(device = "", date = "", line = -1)) }, file.entries.count { it.end == null })

    fun summary(r: Result): ImportSummary {
        val dates = r.entries.map { it.date }.sorted()
        return ImportSummary(r.entries.size, dates.firstOrNull().orEmpty(), dates.lastOrNull().orEmpty(), r.entries.map { TimePaths.keyOf(it.entry.path) }.distinct().size, r.skipped)
    }
}
