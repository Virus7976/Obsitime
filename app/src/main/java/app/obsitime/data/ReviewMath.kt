package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths

/** One path in Where it went: its name, its minutes (rolled up) and whether it has paths under it to open. */
data class PathShare(val path: String, val minutes: Int, val hasKids: Boolean)

/** One day of the Year of worth it: its date, and its share of Good minutes (null when nothing was rated). */
data class YearCell(val date: String, val good: Float?, val tracked: Int)

/** Review's numbers (design §9), worked out from days, with no Android in them. */
object ReviewMath {
    private const val DAY = TimeDates.DAY

    /** Minutes of [e] inside hour [hour] of the day (0–23), counting the part after midnight on the next day's clock. */
    fun minutesInHour(e: DayEntry, hour: Int): Int {
        var n = 0
        var base = 0
        while (base < e.until) {
            val a = base + hour * 60
            n += maxOf(0, minOf(e.until, a + 60) - maxOf(e.start, a))
            base += DAY
        }
        return n
    }

    /** Where it went, one level under [parent] ("" = top level): biggest first. */
    fun where(days: List<Day>, parent: String): List<PathShare> {
        val rows = Ranges.whereItWent(days, parent)
        val keys = days.flatMap { it.rolled.keys }.toSet()
        return rows.map { (p, m) -> PathShare(p, m, keys.any { it.startsWith(TimePaths.keyOf(p) + "/") }) }
    }

    /** Minutes rated Good, and minutes tracked. */
    fun worth(days: List<Day>): Pair<Int, Int> = days.sumOf { it.good } to days.sumOf { it.total }

    /** Minutes rated at all. */
    fun rated(days: List<Day>): Int = days.sumOf { it.rated }

    /** Minutes per tag, biggest first. An entry with two tags counts for both. */
    fun byTag(days: List<Day>): List<Pair<String, Int>> {
        val min = LinkedHashMap<String, Int>()
        val names = HashMap<String, String>()
        for (d in days) for (e in d.entries) for (t in Tags.inNote(e.note)) {
            if (OffClock.current.isOff(e)) continue
            val k = t.lowercase()
            min[k] = (min[k] ?: 0) + e.min
            names.putIfAbsent(k, t)
        }
        return min.entries.filter { it.value > 0 }.sortedByDescending { it.value }.map { names.getValue(it.key) to it.value }
    }

    /**
     * The average rating (1–5) in each hour of the day, weighted by the minutes rated in that hour. Null for an
     * hour with nothing rated.
     */
    fun ratingByHour(days: List<Day>): List<Double?> {
        val sum = DoubleArray(24)
        val min = IntArray(24)
        for (d in days) for (e in d.entries) {
            val r = e.rating ?: continue
            if (OffClock.current.isOff(e)) continue
            for (h in 0 until 24) {
                val m = minutesInHour(e, h)
                if (m > 0) { sum[h] += r.toDouble() * m; min[h] += m }
            }
        }
        return (0 until 24).map { h -> if (min[h] > 0) sum[h] / min[h] else null }
    }

    /** The untracked minutes of each day that has some, newest first. */
    fun gaps(days: List<Day>): List<Pair<String, Int>> = days.filter { it.untracked > 0 }.sortedByDescending { it.date }.map { it.date to it.untracked }

    /**
     * One cell per date of [year] (Jan 1 to Dec 31, or to [today] in the current year): the share of its rated
     * minutes that were Good. Days missing from [days] are cells with nothing in them.
     */
    fun year(days: List<Day>, year: Int, today: String): List<YearCell> {
        val by = days.associateBy { it.date }
        val first = "%04d-01-01".format(year)
        val last = minOf("%04d-12-31".format(year), today)
        if (last < first) return emptyList()
        return TimeDates.dateRange(first, last).map { d ->
            val day = by[d]
            YearCell(d, day?.takeIf { it.rated > 0 }?.let { it.good.toFloat() / it.rated }, day?.total ?: 0)
        }
    }

    /** A share as a whole percent, 0..100: 0 for nothing tracked. */
    fun percent(part: Int, whole: Int): Int = if (whole <= 0) 0 else Math.round(part * 100.0 / whole).toInt().coerceIn(0, 100)

    /** "4.1" for a rating average. */
    fun stars(x: Double): String = "%.1f".format(java.util.Locale.ROOT, x)
}
