package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimePaths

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

    fun matches(e: DayEntry): Boolean {
        if (path != null && !TimePaths.isUnder(e.shown, path)) return false
        if (tag != null && !Tags.has(e.note, tag)) return false
        if (face != null && Faces.of(e.rating) != face) return false
        if (range != null && (e.date < range.from || e.date > range.to)) return false
        if (hour != null && ReviewMath.minutesInHour(e, hour) <= 0) return false
        return words(query).all { w -> wordMatches(e, w) }
    }

    /** Each day with only its entries that pass, days with none left out, in the order given. */
    fun apply(days: List<Day>): List<Pair<Day, List<DayEntry>>> =
        days.filter { range == null || (it.date >= range.from && it.date <= range.to) }
            .map { d -> d to d.entries.filter(::matches) }.filter { it.second.isNotEmpty() }

    companion object {
        fun words(q: String): List<String> = q.lowercase().split(Regex("""\s+""")).filter { it.isNotEmpty() }

        private fun wordMatches(e: DayEntry, w: String): Boolean {
            if (w.startsWith("#")) {
                val t = Tags.clean(w)
                return t.isEmpty() || Tags.inNote(e.note).any { it.lowercase().startsWith(t.lowercase()) }
            }
            val face = when (Faces.of(e.rating)) { Faces.BAD -> "bad"; Faces.OK -> "ok"; Faces.GOOD -> "good"; else -> "" }
            return w in (e.shown + " " + e.path + " " + e.note + " " + face).lowercase()
        }
    }
}
