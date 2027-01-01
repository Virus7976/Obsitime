package app.obsitime.data

import app.obsi.core.time.Entry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeLine
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import app.obsi.core.time.TimeShared
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** The file types Your data can make. */
enum class ExportFormat(val label: String, val ext: String, val mime: String) {
    Csv("CSV", "csv", "text/csv"),
    Json("JSON", "json", "application/json"),
    Ics("Calendar", "ics", "text/calendar"),
    Markdown("Markdown", "md", "text/markdown"),
}

/**
 * How entries are written out: the zone of each device (from `devices` in ObsiTime.md, else [zone]) and the
 * name a path counts under now ([resolve], old names to new ones).
 */
data class ExportOptions(
    val zone: ZoneId,
    val devices: Map<String, String> = emptyMap(),
    val resolve: (String) -> String = { it },
    /** Minutes rounded to this step in the CSV's extra column (Round times, when it covers exports); 1 = none. */
    val step: Int = 1,
    /** The path rows, for each entry's rate. A rate and amount column come only when some path has a rate. */
    val rows: Map<String, PathRow> = emptyMap(),
)

/**
 * The export writers (brief "Your data"). Pure functions over a list of entries, so every format is tested
 * without a phone. Each entry carries its date and device ([Entry.date], [Entry.device]); an entry with no end
 * is one that is running now.
 *
 * Later these belong in core (the plugin writes the same files); for this round they live in the app.
 */
object Export {
    /** The CSV header. The first 13 columns are fixed; start_iso and end_iso carry the full date and offset. */
    const val CSV_HEADER = "date,start,end,minutes,path,level_1,level_2,level_3,rating,tags,note,device,id,start_iso,end_iso"

    const val JSON_FORMAT = "obsitime"
    const val JSON_VERSION = 1

    private val TAG = Regex("""(?:^|\s)#([\p{L}\p{N}_/-]+)""")
    private val ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")
    private val ICS_UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")

    /** The #tags written in a note, as written, each once. */
    fun tagsIn(note: String): List<String> =
        TAG.findAll(note).map { it.groupValues[1] }.distinctBy { it.lowercase() }.toList()

    /** Bad / OK / Good for 1 / 3 / 5; other steps as stars. */
    fun ratingWord(r: Int): String = when (r) { 1 -> "Bad"; 3 -> "OK"; 5 -> "Good"; else -> "★$r" }

    /** The zone an entry's wall-clock times are in. */
    fun zoneOf(device: String, o: ExportOptions): ZoneId =
        o.devices[device]?.let { z -> runCatching { ZoneId.of(z) }.getOrNull() } ?: o.zone

    fun startOf(e: Entry): LocalDateTime = LocalDate.parse(e.date).atStartOfDay().plusMinutes(e.start.toLong())

    fun endOf(e: Entry): LocalDateTime? = e.end?.let { LocalDate.parse(e.date).atStartOfDay().plusMinutes(it.toLong()) }

    fun iso(t: LocalDateTime, zone: ZoneId): String = t.atZone(zone).format(ISO)

    /** Oldest first, then by start. */
    fun sorted(list: List<Entry>): List<Entry> = list.sortedWith(compareBy({ it.date }, { it.start }, { it.device }, { it.id }))

    // ------------------------------------------------------------ CSV

    /** One cell, quoted when it holds a comma, a quote, a line break or space at an end (RFC 4180). */
    fun csvCell(s: String): String {
        val needs = s.any { it == ',' || it == '"' || it == '\n' || it == '\r' } || (s.isNotEmpty() && (s.first() == ' ' || s.last() == ' '))
        return if (needs) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    /** Added after [CSV_HEADER] when rounding covers exports: each entry's minutes, rounded. */
    const val CSV_ROUNDED = "rounded_minutes"

    /** Added last when some path has a rate: the entry's rate per hour and its money (rounded time when rounding is on). */
    const val CSV_MONEY = "rate,amount"

    /**
     * One row per entry, CRLF line ends, UTF-8 with no BOM. The first 15 columns never change; rounding and
     * rates add columns at the end, only when they are in use, so other tools reading the file are not thrown.
     */
    fun csv(entries: List<Entry>, o: ExportOptions): String {
        val rounded = o.step > 1
        val money = Money.any(o.rows)
        val sb = StringBuilder(CSV_HEADER)
        if (rounded) sb.append(',').append(CSV_ROUNDED)
        if (money) sb.append(',').append(CSV_MONEY)
        sb.append("\r\n")
        for (e in sorted(entries)) {
            val path = TimePaths.cleanPath(o.resolve(e.path))
            val seg = TimePaths.segments(path)
            val zone = zoneOf(e.device, o)
            val end = endOf(e)
            val cells = listOf(
                e.date,
                TimeDates.hhmm(e.start),
                e.end?.let { TimeDates.hhmm(it) }.orEmpty(),
                e.end?.let { (it - e.start).toString() }.orEmpty(),
                path,
                seg.getOrElse(0) { "" },
                seg.getOrElse(1) { "" },
                // Deeper levels stay together, so nothing is lost.
                seg.drop(2).joinToString("/"),
                e.rating?.toString().orEmpty(),
                tagsIn(e.note).joinToString(", "),
                e.note,
                e.device,
                e.id,
                iso(startOf(e), zone),
                end?.let { iso(it, zone) }.orEmpty(),
            ).toMutableList()
            val min = e.end?.let { it - e.start }
            if (rounded) cells += min?.let { Rounding.round(it, o.step).toString() }.orEmpty()
            if (money) {
                val rate = Money.rateOf(path, o.rows)
                cells += rate?.let { Money.cell(it) }.orEmpty()
                cells += if (rate != null && min != null) Money.plain(Money.amount(mapOf(path to min), o.rows, o.step)) else ""
            }
            sb.append(cells.joinToString(",") { csvCell(it) }).append("\r\n")
        }
        return sb.toString()
    }

    // ------------------------------------------------------------ JSON

    private val pretty = Json { prettyPrint = true }

    /** A setting's value ([TimeShared.valueOf]) as JSON. */
    fun jsonOf(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is String -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Number -> JsonPrimitive(v)
        is List<*> -> JsonArray(v.map { jsonOf(it) })
        is Map<*, *> -> JsonObject(v.entries.associate { (k, x) -> k.toString() to jsonOf(x) })
        else -> JsonPrimitive(v.toString())
    }

    /** The settings under the keys ObsiTime.md uses. */
    fun settingsJson(s: TimeSettings): JsonObject = JsonObject(TimeShared.KEY_OF.entries.associate { (field, key) -> key to jsonOf(TimeShared.valueOf(s, field)) })

    fun rowJson(r: PathRow): JsonObject = buildJsonObject {
        put("path", r.path)
        put("colour", r.colour)
        put("goal", r.goal)
        put("keywords", JsonArray(r.keywords.map { JsonPrimitive(it) }))
        put("aliases", JsonArray(r.aliases.map { JsonPrimitive(it) }))
        put("archived", r.archived)
        // Written only when set, so older files stay the same.
        if (r.alongside) put("alongside", true)
        r.rate?.let { put("rate", it) }
        if (r.ask) put("ask", true)
        if (r.countsFor.isNotEmpty()) put("countsFor", JsonArray(r.countsFor.map { JsonPrimitive(it) }))
        // Off the clock: yes, no, or not written for an empty cell (it follows its parent).
        r.offClock?.let { put("offClock", it) }
    }

    fun entryJson(e: Entry, o: ExportOptions): JsonObject {
        val zone = zoneOf(e.device, o)
        return buildJsonObject {
            put("id", e.id)
            put("date", e.date)
            put("start", iso(startOf(e), zone))
            put("end", endOf(e)?.let { JsonPrimitive(iso(it, zone)) } ?: JsonNull)
            put("minutes", e.end?.let { JsonPrimitive(it - e.start) } ?: JsonNull)
            put("path", TimePaths.cleanPath(e.path))
            put("rating", e.rating?.let { JsonPrimitive(it) } ?: JsonNull)
            put("tags", buildJsonArray { tagsIn(e.note).forEach { add(JsonPrimitive(it)) } })
            put("note", e.note)
            put("device", e.device)
        }
    }

    /**
     * The JSON file, also the full backup: `{format, version, exported, settings, paths, entries}`. Paths are
     * written as stored (old names stay old names), so a restore gives back the same lines.
     */
    fun json(entries: List<Entry>, settings: TimeSettings?, rows: List<PathRow>, exported: String, o: ExportOptions): String {
        val root = buildJsonObject {
            put("format", JSON_FORMAT)
            put("version", JSON_VERSION)
            put("exported", exported)
            put("settings", settings?.let { settingsJson(it) } ?: JsonNull)
            put("paths", JsonArray(rows.map { rowJson(it) }))
            put("entries", JsonArray(sorted(entries).map { entryJson(it, o) }))
        }
        return pretty.encodeToString(JsonObject.serializer(), root) + "\n"
    }

    // ------------------------------------------------------------ Calendar

    /** Text in an iCalendar value: backslash, semicolon, comma and line breaks escaped (RFC 5545 3.3.11). */
    fun icsText(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            when (val c = s[i]) {
                '\\' -> append("\\\\")
                ';' -> append("\\;")
                ',' -> append("\\,")
                '\r' -> { append("\\n"); if (i + 1 < s.length && s[i + 1] == '\n') i++ }
                '\n' -> append("\\n")
                else -> append(c)
            }
            i++
        }
    }

    /** Folds a content line at 75 octets (UTF-8), never inside a character; each next part starts with a space. */
    fun icsFold(line: String): String {
        val out = StringBuilder()
        var used = 0
        var limit = 75
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            val chars = Character.charCount(cp)
            val bytes = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8).size
            if (used + bytes > limit) {
                out.append("\r\n ")
                used = 0
                // The space that starts a folded line counts toward its 75.
                limit = 74
            }
            out.appendCodePoint(cp)
            used += bytes
            i += chars
        }
        return out.toString()
    }

    /**
     * One VEVENT per finished entry, in UTC so every calendar places it right. SUMMARY is the path,
     * DESCRIPTION the note and the rating, CATEGORIES the tags. A running entry has no end yet and is left out.
     */
    fun ics(entries: List<Entry>, o: ExportOptions, stamp: LocalDateTime = LocalDateTime.now(ZoneOffset.UTC)): String {
        val lines = arrayListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//ObsiTime//ObsiTime//EN", "CALSCALE:GREGORIAN", "METHOD:PUBLISH", "X-WR-CALNAME:ObsiTime")
        val dtstamp = stamp.format(ICS_UTC)
        for (e in sorted(entries)) {
            val end = endOf(e) ?: continue
            val zone = zoneOf(e.device, o)
            fun utc(t: LocalDateTime) = t.atZone(zone).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime().format(ICS_UTC)
            val path = TimePaths.cleanPath(o.resolve(e.path))
            val desc = listOfNotNull(e.note.takeIf { it.isNotBlank() }, e.rating?.let { "Rating: ${ratingWord(it)}" }).joinToString("\n")
            lines += "BEGIN:VEVENT"
            lines += "UID:${e.date}-${e.id}@obsitime"
            lines += "DTSTAMP:$dtstamp"
            lines += "DTSTART:${utc(startOf(e))}"
            lines += "DTEND:${utc(end)}"
            lines += "SUMMARY:${icsText(path)}"
            if (desc.isNotEmpty()) lines += "DESCRIPTION:${icsText(desc)}"
            val tags = tagsIn(e.note)
            if (tags.isNotEmpty()) lines += "CATEGORIES:" + tags.joinToString(",") { icsText(it) }
            lines += "END:VEVENT"
        }
        lines += "END:VCALENDAR"
        return lines.joinToString("") { icsFold(it) + "\r\n" }
    }

    // ------------------------------------------------------------ Markdown

    /** The vault's own lines, under a heading per day, for pasting anywhere. */
    fun markdown(entries: List<Entry>): String {
        val sb = StringBuilder()
        for ((date, list) in sorted(entries).groupBy { it.date }) {
            if (sb.isNotEmpty()) sb.append("\n")
            sb.append("## ").append(date).append("\n")
            for (e in list) sb.append(TimeLine.formatLine(e)).append("\n")
        }
        return sb.toString()
    }

    /** "ObsiTime 2026-12-01 to 2026-12-19.csv", or "ObsiTime.csv" for everything. */
    fun fileName(from: String?, to: String?, format: ExportFormat): String = "${baseName(from, to)}.${format.ext}"

    /** The name before the ending: "ObsiTime 2026-12-01 to 2026-12-19", "ObsiTime report 2026-12-19" with [what]. */
    fun baseName(from: String?, to: String?, what: String = ""): String {
        val span = when {
            from == null || to == null -> ""
            from == to -> " $from"
            else -> " $from to $to"
        }
        return "ObsiTime" + (if (what.isBlank()) "" else " $what") + span
    }

    /** The text of [format]. */
    fun write(format: ExportFormat, entries: List<Entry>, settings: TimeSettings?, rows: List<PathRow>, exported: String, o: ExportOptions): String = when (format) {
        ExportFormat.Csv -> csv(entries, o)
        ExportFormat.Json -> json(entries, settings, rows, exported, o)
        ExportFormat.Ics -> ics(entries, o)
        ExportFormat.Markdown -> markdown(entries)
    }
}
