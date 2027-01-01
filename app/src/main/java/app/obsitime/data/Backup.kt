package app.obsitime.data

import app.obsi.core.time.Entry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeFrontmatter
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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.time.Duration
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZonedDateTime

/** A backup (or an ObsiTime JSON export) as read. [settings] is null when the file has none. */
data class BackupFile(
    val version: Int,
    val exported: String,
    val settings: TimeSettings?,
    val rows: List<PathRow>,
    val entries: List<Entry>,
)

/** What the restore summary says before anything is written. */
data class RestoreSummary(val count: Int, val first: String, val last: String, val paths: Int, val already: Int) {
    /** New entries the restore will add. */
    val adding: Int get() = count - already
}

/**
 * The full backup: one JSON file with the settings (ObsiTime.md's fields), the path rows (colours, goals,
 * keywords, old names) and every entry. Written by [Export.json]; read here.
 *
 * Restore merges by entry: an entry is the same when its date and id match (ids made from start and path
 * repeat on other days, so the date is part of it). Nothing is ever doubled, and a second restore adds nothing.
 */
object Backup {
    class NotOurs(message: String) : IllegalArgumentException(message)

    /** The key an entry is matched by. */
    fun keyOf(date: String, id: String) = "$date|$id"

    fun keyOf(e: Entry) = keyOf(e.date, e.id)

    /** True when [text] looks like a JSON object (an ObsiTime file, not a CSV). */
    fun looksLikeJson(text: String): Boolean = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("{")

    /** Reads a backup. Throws [NotOurs] with a plain sentence when it is not one this app can read. */
    fun read(text: String): BackupFile {
        val root = runCatching { Json.parseToJsonElement(text.removePrefix("\uFEFF")).jsonObject }.getOrNull()
            ?: throw NotOurs("That file is not JSON.")
        if (str(root["format"]) != Export.JSON_FORMAT) throw NotOurs("That file is not an ObsiTime backup.")
        val version = (root["version"] as? JsonPrimitive)?.intOrNull ?: 1
        if (version > Export.JSON_VERSION) throw NotOurs("That file is from a newer ObsiTime. Update the app, then try again.")
        val settings = (root["settings"] as? JsonObject)?.let { settingsOf(it) }
        val rows = (root["paths"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::rowOf) }
        val entries = (root["entries"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::entryOf) }
            .distinctBy { keyOf(it) }
        return BackupFile(version, str(root["exported"]).orEmpty(), settings, rows, entries)
    }

    private fun str(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    private fun strings(e: JsonElement?): List<String> = when (e) {
        is JsonArray -> e.mapNotNull { str(it) }.filter { it.isNotBlank() }
        is JsonPrimitive -> str(e)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        else -> emptyList()
    }

    /** The settings, read back through ObsiTime.md's own reader, so a wrong value falls back like it does there. */
    fun settingsOf(o: JsonObject): TimeSettings {
        val lines = arrayListOf("---")
        for ((key, v) in o) {
            val value: Any = when (v) {
                is JsonNull -> continue
                is JsonPrimitive -> v.booleanOrNull ?: v.intOrNull ?: v.contentOrNull ?: continue
                is JsonArray -> v.mapNotNull { str(it) }
                is JsonObject -> v.entries.associate { (k, x) -> k to str(x).orEmpty() }
            }
            if (key.isBlank() || key.any { it == ':' || it == '\n' }) continue
            lines += "$key: ${TimeFrontmatter.yamlText(value)}"
        }
        lines += "---"
        return TimeShared.readShared(lines.joinToString("\n") + "\n")
    }

    fun rowOf(o: JsonObject): PathRow? {
        val path = TimePaths.cleanPath(str(o["path"]).orEmpty())
        if (path.isEmpty()) return null
        return PathRow(
            path = path,
            colour = str(o["colour"] ?: o["color"]).orEmpty(),
            goal = str(o["goal"]).orEmpty(),
            keywords = strings(o["keywords"]),
            aliases = strings(o["aliases"]),
            archived = (o["archived"] as? JsonPrimitive)?.booleanOrNull ?: false,
            alongside = (o["alongside"] as? JsonPrimitive)?.booleanOrNull ?: false,
            rate = (o["rate"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.let { Money.parse(it) }?.takeIf { it.first }?.second,
            ask = (o["ask"] as? JsonPrimitive)?.booleanOrNull ?: false,
            countsFor = strings(o["countsFor"]).map { TimePaths.cleanPath(it) }.filter { it.isNotEmpty() },
            offClock = (o["offClock"] as? JsonPrimitive)?.booleanOrNull,
        )
    }

    /** A date-time as written ("2026-12-19T07:05:00-07:00"), taken as the wall clock it shows. */
    private fun wall(s: String): LocalDateTime? {
        val t = s.trim()
        if (t.isEmpty()) return null
        runCatching { return OffsetDateTime.parse(t).toLocalDateTime() }
        runCatching { return ZonedDateTime.parse(t).toLocalDateTime() }
        runCatching { return LocalDateTime.parse(t) }
        return null
    }

    /**
     * One entry. `start` and `end` are ISO date-times (or "HH:mm" with `date`); the day is `date`, else the
     * start's. Tags in `tags` that the note lacks are added to it as #tags, since the note is where tags live.
     */
    fun entryOf(o: JsonObject): Entry? {
        val startText = str(o["start"]).orEmpty()
        val dateText = str(o["date"]).orEmpty()
        val startAt = wall(startText) ?: run {
            val d = TimeDates.parseYmd(dateText) ?: return null
            val m = TimeDates.parseHhmm(startText) ?: return null
            d.atStartOfDay().plusMinutes(m.toLong())
        }
        val date = TimeDates.parseYmd(dateText) ?: startAt.toLocalDate()
        val midnight = date.atStartOfDay()
        val start = Duration.between(midnight, startAt).toMinutes().toInt()
        if (start < 0 || start >= TimeDates.DAY) return null
        val endText = str(o["end"]).orEmpty()
        val end = when {
            endText.isEmpty() -> str(o["minutes"])?.toIntOrNull()?.takeIf { it > 0 }?.let { start + it }
            else -> (wall(endText)?.let { Duration.between(midnight, it).toMinutes().toInt() }
                ?: TimeDates.parseHhmm(endText)?.let { if (it <= start) it + TimeDates.DAY else it })
        }
        if (end != null && end <= start) return null
        val path = TimePaths.cleanPath(str(o["path"]).orEmpty())
        if (path.isEmpty()) return null
        var note = str(o["note"]).orEmpty().replace(Regex("[\r\n]+"), " ").trim()
        val have = Export.tagsIn(note).map { it.lowercase() }.toSet()
        val extra = strings(o["tags"]).map { it.removePrefix("#").replace(' ', '-') }.filter { it.isNotEmpty() && it.lowercase() !in have }
        if (extra.isNotEmpty()) note = (listOf(note) + extra.map { "#$it" }).filter { it.isNotEmpty() }.joinToString(" ")
        val rating = (o["rating"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..5 }
        val id = str(o["id"]).orEmpty().filter { it.isLetterOrDigit() || it == '-' }.ifEmpty { TimeLine.derivedId(start, path) }
        return Entry(id, start, end, path, rating, note, hasId = true, device = str(o["device"]).orEmpty(), date = TimeDates.ymd(date))
    }

    /** The summary before a restore: how many, from when to when, how many paths, how many are here already. */
    fun summary(file: BackupFile, here: Set<String>): RestoreSummary {
        val dates = file.entries.map { it.date }.sorted()
        val paths = (file.entries.map { TimePaths.keyOf(it.path) } + file.rows.map { TimePaths.keyOf(it.path) }).distinct().size
        return RestoreSummary(file.entries.size, dates.firstOrNull().orEmpty(), dates.lastOrNull().orEmpty(), paths, file.entries.count { keyOf(it) in here })
    }

    /** "1,284 entries, 2025-03-02 to 2026-12-19, 14 paths, 37 already here". Parts with nothing to say are left out. */
    fun summaryText(s: RestoreSummary): String {
        val parts = ArrayList<String>()
        parts += if (s.count == 1) "1 entry" else "%,d entries".format(java.util.Locale.US, s.count)
        if (s.first.isNotEmpty()) parts += if (s.first == s.last) s.first else "${s.first} to ${s.last}"
        if (s.paths > 0) parts += if (s.paths == 1) "1 path" else "${s.paths} paths"
        if (s.already > 0) parts += "${"%,d".format(java.util.Locale.US, s.already)} already here"
        return parts.joinToString(", ")
    }

    /** The entries a restore writes: the ones not here yet. */
    fun toAdd(file: BackupFile, here: Set<String>): List<Entry> = file.entries.filter { keyOf(it) !in here }

    /**
     * A path row merged into the one here: what is set here stays; what is empty here is filled from the
     * backup; keywords and old names are joined. Null when nothing would change.
     */
    fun mergeRow(here: PathRow?, from: PathRow): PathRow? {
        if (here == null) return from
        val next = here.copy(
            colour = here.colour.ifEmpty { from.colour },
            goal = here.goal.ifEmpty { from.goal },
            keywords = (here.keywords + from.keywords).distinctBy { it.lowercase() },
            aliases = (here.aliases + from.aliases).distinctBy { it.lowercase() },
            rate = here.rate ?: from.rate,
            alongside = here.alongside || from.alongside,
            ask = here.ask || from.ask,
            countsFor = (here.countsFor + from.countsFor).distinctBy { it.lowercase() },
            offClock = here.offClock ?: from.offClock,
        )
        return next.takeIf { it != here }
    }
}
