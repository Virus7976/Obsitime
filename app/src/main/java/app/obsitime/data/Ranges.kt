package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** A stretch of days: a day, a week, a month, a year, or any two dates ("custom"). */
data class Range(val kind: String, val from: String, val to: String) {
    /** "Fri 19 Dec", "15–21 Dec", "December 2026", "2026", "3 Dec – 19 Dec". */
    val title: String get() {
        val a = LocalDate.parse(from)
        val b = LocalDate.parse(to)
        fun mon(d: LocalDate) = d.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        return when (kind) {
            "day" -> "${a.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${a.dayOfMonth} ${mon(a)}"
            "week" -> if (a.month == b.month) "${a.dayOfMonth}–${b.dayOfMonth} ${mon(b)}" else "${a.dayOfMonth} ${mon(a)} – ${b.dayOfMonth} ${mon(b)}"
            "year" -> a.year.toString()
            "custom" -> if (a == b) "${a.dayOfMonth} ${mon(a)} ${a.year}"
                else if (a.year == b.year) "${a.dayOfMonth} ${mon(a)} – ${b.dayOfMonth} ${mon(b)} ${b.year}"
                else "${a.dayOfMonth} ${mon(a)} ${a.year} – ${b.dayOfMonth} ${mon(b)} ${b.year}"
            else -> "${a.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${a.year}"
        }
    }
}

/** The ranges of Log and Review, and the search over a diary, with no Android in them. */
object Ranges {
    /** [weekStart]: where weeks begin (the shared `week-start`: 0 Sunday, 1 Monday, 6 Saturday). */
    fun of(kind: String, date: String, weekStart: Int = WeekRules.current.weekStart): Range = when (kind) {
        "day" -> Range(kind, date, date)
        "week" -> TimeDates.weekStartOf(date, weekStart).let { Range(kind, it, TimeDates.addDays(it, 6)) }
        "year" -> Range(kind, date.take(4) + "-01-01", date.take(4) + "-12-31")
        else -> Range("month", TimeDates.monthStartOf(date), TimeDates.monthEndOf(date))
    }

    /** Any two dates, in either order. */
    fun custom(a: String, b: String): Range = if (a <= b) Range("custom", a, b) else Range("custom", b, a)

    /** How many days a range holds. */
    fun length(r: Range): Int = TimeDates.daysBetween(r.from, r.to) + 1

    /** The range before (-1) or after (+1). */
    fun step(r: Range, by: Int): Range = when (r.kind) {
        "day" -> of("day", TimeDates.addDays(r.from, by))
        "week" -> Range("week", TimeDates.addDays(r.from, 7 * by), TimeDates.addDays(r.to, 7 * by))
        "year" -> of("year", LocalDate.parse(r.from).plusYears(by.toLong()).toString())
        // A custom range steps by its own length: 10 days back, 10 days on.
        "custom" -> length(r).let { n -> Range("custom", TimeDates.addDays(r.from, n * by), TimeDates.addDays(r.to, n * by)) }
        else -> of("month", LocalDate.parse(r.from).plusMonths(by.toLong()).toString())
    }

    /**
     * A month named in a search ("march", "march 2025"): that month, the most recent one up to [today].
     * Null when the search names no month.
     */
    fun monthIn(query: String, today: String): Range? {
        val words = query.lowercase().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val t = LocalDate.parse(today)
        for (m in 1..12) {
            val month = java.time.Month.of(m)
            val names = listOf(month.getDisplayName(TextStyle.FULL, Locale.ENGLISH), month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                month.getDisplayName(TextStyle.FULL, Locale.getDefault())).map { it.lowercase().trimEnd('.') }
            if (words.none { it in names }) continue
            val year = words.firstNotNullOfOrNull { it.toIntOrNull()?.takeIf { y -> y in 1970..2200 } }
                ?: if (m <= t.monthValue) t.year else t.year - 1
            return of("month", LocalDate.of(year, m, 1).toString())
        }
        return null
    }

    /** The words of a search without the month and year in it. */
    fun wordsOf(query: String, today: String): List<String> {
        val r = monthIn(query, today)
        return query.lowercase().split(Regex("""\s+""")).filter { w ->
            w.isNotEmpty() && !(r != null && (w.toIntOrNull() != null || java.time.Month.values().any { m ->
                m.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase() == w || m.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).lowercase() == w
            }))
        }
    }

    /** True when every word is in the entry's path or note (or names its rating: "good", "bad"). */
    fun matches(e: DayEntry, words: List<String>): Boolean {
        if (words.isEmpty()) return true
        val face = when (e.rating) { null -> ""; 1, 2 -> "bad"; 3 -> "ok"; else -> "good" }
        val text = (e.shown + " " + e.path + " " + e.note + " " + face).lowercase()
        return words.all { it in text }
    }

    /** Good hours against tracked hours: "4h 10m of 6h good" as the share 0..1, or null when nothing was rated. */
    fun worth(days: List<Day>): Pair<Int, Int> = days.sumOf { it.good } to days.sumOf { it.total }

    /** Totals per path one level under [parent] ("" = top level), biggest first. */
    fun whereItWent(days: List<Day>, parent: String): List<Pair<String, Int>> {
        val out = LinkedHashMap<String, Int>()
        val names = HashMap<String, String>()
        val depth = TimePaths.segments(parent).size + 1
        for (d in days) for ((k, min) in d.rolled) {
            val name = d.names[k] ?: k
            if (TimePaths.segments(name).size != depth) continue
            if (parent.isNotEmpty() && !TimePaths.isUnder(name, parent)) continue
            // Off the clock (sleep): it fills the day but is not where time went.
            if (OffClock.current.isOff(name)) continue
            out[k] = (out[k] ?: 0) + min
            names.putIfAbsent(k, name)
        }
        return out.entries.sortedByDescending { it.value }.map { (names[it.key] ?: it.key) to it.value }
    }

    /** The average rating per top-level path, for "School ★4.1 · Phone ★1.6". Time-weighted, like the plugin. */
    fun ratings(days: List<Day>): List<Pair<String, Double>> {
        val sum = HashMap<String, Double>()
        val min = HashMap<String, Int>()
        val names = HashMap<String, String>()
        for (d in days) for (e in d.entries) {
            val r = e.rating ?: continue
            if (e.min <= 0 || OffClock.current.isOff(e)) continue
            val top = TimePaths.atDepth(e.shown, 1)
            val k = TimePaths.keyOf(top)
            sum[k] = (sum[k] ?: 0.0) + r * e.min
            min[k] = (min[k] ?: 0) + e.min
            names.putIfAbsent(k, top)
        }
        return min.entries.sortedByDescending { it.value }.map { (names[it.key] ?: it.key) to sum.getValue(it.key) / it.value }
    }
}
