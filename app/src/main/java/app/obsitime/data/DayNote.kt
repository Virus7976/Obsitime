package app.obsitime.data

import app.obsi.core.time.Lines
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeFrontmatter

/**
 * What Hours keeps in a daily note's properties besides time: the day's rating and how the plan went (Rate the
 * day: `day-rating`, `plan-kept`, `critical-minutes`, `improve`) and count goals (`outreach: 3`). Hours writes them
 * with Obsidian's processFrontMatter (main.ts saveDayRating, addCount); the phone changes only those keys' lines, so
 * every other property stays byte for byte. No Android in it.
 */
object DayNote {
    const val RATING = "day-rating"
    const val PLAN_KEPT = "plan-kept"
    const val CRITICAL = "critical-minutes"
    const val IMPROVE = "improve"

    /** A day's rating and its "How could I improve?" lines, as main.ts dayRating reads them. */
    data class Rating(val rating: Int, val improve: List<String>)

    private fun number(v: Any?): Double? = (v as? String)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }

    fun rating(text: String): Rating? {
        val fm = TimeFrontmatter.read(text)
        val r = number(fm[RATING]) ?: return null
        val improve = when (val imp = fm[IMPROVE]) {
            is List<*> -> imp.filterIsInstance<String>()
            is String -> listOf(imp)
            else -> emptyList()
        }.filter { it.isNotBlank() }
        return Rating(r.toInt(), improve)
    }

    /**
     * The note with the rating saved (saveDayRating): `day-rating` always, `plan-kept` and `critical-minutes` when
     * known, `improve` as a list when there are lines, taken away when there are none.
     */
    fun writeRating(text: String, rating: Int, improve: List<String>, planKept: Int?, critical: Int?): String {
        val l = Lines(text)
        TimeFrontmatter.setKey(l, RATING, rating.toString())
        if (planKept != null) TimeFrontmatter.setKey(l, PLAN_KEPT, planKept.toString())
        if (critical != null) TimeFrontmatter.setKey(l, CRITICAL, critical.toString())
        val lines = improve.map { it.trim() }.filter { it.isNotEmpty() }.take(3)
        if (lines.isEmpty()) TimeFrontmatter.removeKey(l, IMPROVE) else setList(l, IMPROVE, lines)
        return l.toString()
    }

    /** The note with only the "improve" lines changed: a list when there are lines, taken away when there are none. */
    fun writeImprove(text: String, improve: List<String>): String {
        val l = Lines(text)
        val lines = clean(improve)
        if (lines.isEmpty()) TimeFrontmatter.removeKey(l, IMPROVE) else setList(l, IMPROVE, lines)
        return l.toString()
    }

    /** Improve lines as they are saved: trimmed, no empty ones, three at most. */
    fun clean(improve: List<String>): List<String> = improve.map { it.trim() }.filter { it.isNotEmpty() }.take(3)

    /**
     * Sets [key] to a block list, the way Obsidian writes one ("improve:" then "  - line" each). The key keeps its
     * place; a new key goes at the end of the front matter.
     */
    private fun setList(l: Lines, key: String, items: List<String>) {
        val mark = "\u0001list\u0001"
        TimeFrontmatter.setKey(l, key, mark)
        val r = TimeFrontmatter.fmRange(l) ?: return
        val i = (r[0] + 1 until r[1]).firstOrNull { l[it].contains(": $mark") } ?: return
        l[i] = l[i].substringBefore(" $mark")
        l.insert(i + 1, items.map { "  - " + yamlItem(it) })
    }

    private val PLAIN = Regex("""^[^\s\-?:,\[\]{}#&*!|>'"%@`][^#]*$""")
    private val RESERVED = Regex("""^(true|false|yes|no|on|off|null|~|-?\d+(\.\d+)?)$""", RegexOption.IGNORE_CASE)

    /** A list item as YAML: plain when it can be, else in single quotes (as Obsidian quotes). */
    fun yamlItem(s: String): String {
        val plain = PLAIN.matches(s) && !s.contains(": ") && !s.endsWith(":") && !s.endsWith(" ") && !RESERVED.matches(s)
        return if (plain) s else "'" + s.replace("'", "''") + "'"
    }

    /** A count kept in the note (`outreach: 3`), 0 when missing or not a number. */
    fun count(text: String, key: String): Int = number(TimeFrontmatter.read(text)[key])?.toInt() ?: 0

    /** The note with [by] added to a count, never below 0 (main.ts addCount). */
    fun addCount(text: String, key: String, by: Int): String {
        val l = Lines(text)
        val v = number(TimeFrontmatter.read(l)[key])?.toInt() ?: 0
        TimeFrontmatter.setKey(l, key, maxOf(0, v + by).toString())
        return l.toString()
    }

    /** One count goal of today: the path, its key in the note, how many so far and how many it asks for. */
    data class Count(val path: String, val key: String, val done: Int, val target: Int)

    /** Count goals ("5 times a day +1 a week") with [date]'s counts from its note (main.ts counts). */
    fun counts(rows: Collection<PathRow>, text: String?, date: String): List<Count> {
        val fm = text?.let { TimeFrontmatter.read(it) }.orEmpty()
        return rows.filter { !it.archived }.mapNotNull { row ->
            val g = Plan.parseCount(row.goal) ?: return@mapNotNull null
            val key = Plan.countKey(row.path)
            Count(row.path, key, number(fm[key])?.toInt() ?: 0, Plan.countTarget(g, date))
        }
    }

    /**
     * True when [next] differs from [old] only in the front matter keys [keys] (added, changed or taken away):
     * every other key keeps its value and every line after the front matter stays as it was.
     */
    fun onlyKeysChanged(old: String, next: String, keys: Set<String>): Boolean {
        fun body(t: String): List<String> {
            val l = Lines(t)
            val r = TimeFrontmatter.fmRange(l)
            return l.lines.drop(if (r == null) 0 else r[1] + 1).map { it.removeSuffix("\r") }
        }
        fun others(t: String) = TimeFrontmatter.read(t).filterKeys { it !in keys }
        return body(old) == body(next) && others(old) == others(next)
    }

    private val NUMBER = Regex("""^-?\d+(\.\d+)?$""")

    /** [into] with [keys] set as they are in [from] (or taken away where [from] has none): Undo of a save. */
    fun copyKeys(from: String, into: String, keys: Set<String>): String {
        val src = TimeFrontmatter.read(from)
        val l = Lines(into)
        for (k in keys) {
            when (val v = src[k]) {
                null -> TimeFrontmatter.removeKey(l, k)
                is List<*> -> v.filterIsInstance<String>().let { if (it.isEmpty()) TimeFrontmatter.removeKey(l, k) else setList(l, k, it) }
                is String -> TimeFrontmatter.setKey(l, k, if (NUMBER.matches(v.trim())) v.trim() else TimeFrontmatter.yamlText(v))
                else -> {}
            }
        }
        return l.toString()
    }

    private val HHMM = Regex("""^([01]?\d|2[0-3]):[0-5]\d$""")

    /** The shared `rate-at` ("20:00" default) as a minute of the day, from the shared settings file's text. */
    fun rateMinute(sharedText: String?): Int {
        val v = (sharedText?.let { TimeFrontmatter.read(it)["rate-at"] } as? String)?.trim().orEmpty()
        val at = if (HHMM.matches(v)) v else "20:00"
        val (h, m) = at.split(":").map { it.toInt() }
        return h * 60 + m
    }
}
