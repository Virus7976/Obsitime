package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimePaths
import app.obsi.core.search.SearchQuery
import app.obsi.core.search.Words
import app.obsi.core.search.HintKey
import app.obsi.core.search.SearchHints

/** A rating read as one of the three faces. 0 stands for "not rated". */
object Faces {
    const val UNRATED = 0
    const val BAD = 1
    const val OK = 3
    const val GOOD = 5

    /** 1–2 Bad, 3 OK, 4–5 Good, null not rated. */
    fun of(r: Int?): Int = when { r == null -> UNRATED; r <= 2 -> BAD; r == 3 -> OK; else -> GOOD }

    fun name(face: Int): String = when (face) { BAD -> "Bad"; OK -> "OK"; GOOD -> "Good"; else -> "Not rated" }
}

/**
 * What the log shows: search words and the filter chips (path, tag, rating, range, hour of day). Review's numbers
 * open the log with one of these, so a number and the entries behind it always agree.
 * Search words match the path, the note and the rating's name; a word that starts with `#` matches a tag only.
 * Case and accents do not count, and a small slip in a longer word is forgiven ("worksheat").
 *
 * Hidden filters can be typed in the search too, the same as every Obsi search box (see [SearchQuery]):
 * `path:school`, `tag:focus`, `is:good` (also `ok`, `bad`, `rated`, `unrated`, `running`), `has:notes`,
 * `has:tags`, `after:7d`, `before:2026-12`, `>1h`, `<15m`, and `-word` to leave entries with a word out.
 */
data class LogFilter(
    val query: String = "",
    /** This path and everything under it. */
    val path: String? = null,
    val tag: String? = null,
    /** A [Faces] value; [Faces.UNRATED] for entries with no rating. */
    val face: Int? = null,
    val range: Range? = null,
    /** Entries that cover some of this hour of the day (0–23). */
    val hour: Int? = null,
) {
    val isEmpty: Boolean get() = query.isBlank() && path == null && tag == null && face == null && range == null && hour == null

    /** True when the filter narrows by more than the search words. */
    val hasChips: Boolean get() = path != null || tag != null || face != null || range != null || hour != null

    /** [query] with its filters read, once per filter. */
    private val parsed: SearchQuery by lazy { SearchQuery.parse(query, KEYS) }

    /** The words left once the filters are taken out of [query]. */
    val searchWords: String get() = parsed.text

    fun matches(e: DayEntry): Boolean {
        if (path != null && !TimePaths.isUnder(e.shown, path)) return false
        if (tag != null && !Tags.has(e.note, tag)) return false
        if (face != null && Faces.of(e.rating) != face) return false
        if (range != null && (e.date < range.from || e.date > range.to)) return false
        if (hour != null && ReviewMath.minutesInHour(e, hour) <= 0) return false
        val q = parsed
        if (q.hasFilters && !typedFilters(q, e)) return false
        return words(q.text).all { w -> wordMatches(e, w) }
    }

    /** Each day with only its entries that pass, days with none left out, in the order given. */
    fun apply(days: List<Day>): List<Pair<Day, List<DayEntry>>> =
        days.filter { range == null || (it.date >= range.from && it.date <= range.to) }
            .map { d -> d to d.entries.filter(::matches) }.filter { it.second.isNotEmpty() }

    companion object {
        /** The filters the log's search reads. `path:` is its own. */
        const val PATH = "path"
        val KEYS = setOf(PATH, SearchQuery.TAG, SearchQuery.IS, SearchQuery.HAS, SearchQuery.BEFORE, SearchQuery.AFTER, SearchQuery.LEN)

        /** The `is:` names the log knows, for the hints. */
        val STATES = listOf("good", "ok", "bad", "rated", "unrated", "running")

        /** The hints the log's search box offers after a colon, from the [entries] on screen: paths and tags used most first. */
        fun hintKeys(entries: List<DayEntry>): List<HintKey> {
            val dates = listOf("today", "yesterday", "7d", "30d", "week", "month", "year")
            return listOf(
                HintKey(PATH, "Path", SearchHints.byCount(entries.map { it.shown })),
                HintKey(SearchQuery.TAG, "Tag", SearchHints.byCount(entries.flatMap { Tags.inNote(it.note) })),
                HintKey(SearchQuery.IS, "Rating or state", STATES),
                HintKey(SearchQuery.HAS, "Has", listOf(SearchQuery.NOTES, SearchQuery.TAGS)),
                HintKey(SearchQuery.AFTER, "After", dates),
                HintKey(SearchQuery.BEFORE, "Before", dates),
                HintKey(SearchQuery.LEN, "Length", listOf(">15m", ">30m", ">1h", ">2h", "<15m", "<5m")),
            )
        }

        fun words(q: String): List<String> = q.lowercase().split(Regex("""\s+""")).filter { it.isNotEmpty() }

        private fun typedFilters(q: SearchQuery, e: DayEntry): Boolean {
            if (q.values(PATH).any { !TimePaths.isUnder(e.shown, it) && !Words.has(e.shown, Words.queryWords(it).joinToString(" ")) }) return false
            if (q.notValues(PATH).any { TimePaths.isUnder(e.shown, it) }) return false
            val tags = Tags.inNote(e.note)
            if (!q.tagsOk(tags)) return false
            val face = Faces.of(e.rating)
            if (!q.isOk(mapOf(
                    "good" to (face == Faces.GOOD), "ok" to (face == Faces.OK), "bad" to (face == Faces.BAD),
                    "rated" to (face != Faces.UNRATED), "unrated" to (face == Faces.UNRATED), "running" to e.running,
                ))) return false
            if (!q.hasOk(mapOf(SearchQuery.NOTES to Tags.words(e.note).isNotBlank(), SearchQuery.TAGS to tags.isNotEmpty()))) return false
            val day = runCatching { java.time.LocalDate.parse(e.date).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrDefault(0L)
            if (!q.timeOk(day)) return false
            if (!q.lengthOk(e.min * 60)) return false
            return q.notWordsOk(e.shown, e.path, e.note)
        }

        private fun wordMatches(e: DayEntry, w: String): Boolean {
            if (w.startsWith("#")) {
                val t = Tags.clean(w)
                return t.isEmpty() || Tags.inNote(e.note).any { it.lowercase().startsWith(t.lowercase()) }
            }
            val face = when (Faces.of(e.rating)) { Faces.BAD -> "bad"; Faces.OK -> "ok"; Faces.GOOD -> "good"; else -> "" }
            val all = e.shown + " " + e.path + " " + e.note + " " + face
            if (w in all.lowercase()) return true
            // Accents and marks do not count ("cafe" finds "Café"), and a long word may have one slip.
            val folded = Words.queryWords(w).joinToString(" ")
            if (folded.isEmpty()) return false
            if (Words.has(all, folded)) return true
            return folded.length >= 5 && Words.matchWord(folded, Words.fold(all).text)?.let { it.score >= 5 } == true
        }
    }
}
