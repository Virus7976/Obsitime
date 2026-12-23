package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths

/** One day of a path's year: its minutes on the path (and everything under it), and how full its cell is, 0..1. */
data class PathCell(val date: String, val minutes: Int, val fill: Float)

/** A path's year in numbers: days done, the total, the longest run of days in a row, and the run going now. */
data class PathYear(val cells: List<PathCell>, val days: Int, val minutes: Int, val longest: Int, val current: Int) {
    /** "142 days · 96h · best run 12 days". */
    val words: String get() = listOfNotNull(
        if (days == 1) "1 day" else "$days days",
        TimeDates.duration(minutes),
        longest.takeIf { it >= 2 }?.let { "best run $it days" },
        current.takeIf { it >= 2 && it != longest }?.let { "$it in a row now" },
    ).joinToString(" · ")
}

/**
 * The year heatmap for one path (Review, "a cell a day"). No Android in it.
 * - A cell is fuller for more time; with a daily goal a cell is full once the goal is reached, so a glance shows the
 *   days that made it. Without one, the fullest cell is the year's busiest day (the top 5% are all full, so one
 *   marathon day does not wash the rest out).
 * - A run is days in a row with any time on the path. The current run counts today only once it has some, so a
 *   morning before the habit does not show the run broken.
 */
object YearMath {
    fun pathYear(days: List<Day>, year: Int, today: String, path: String, dailyGoal: Int? = null): PathYear {
        val key = TimePaths.keyOf(path)
        val by = days.associateBy { it.date }
        val first = "%04d-01-01".format(year)
        val last = minOf("%04d-12-31".format(year), today)
        if (last < first) return PathYear(emptyList(), 0, 0, 0, 0)
        val dates = TimeDates.dateRange(first, last)
        val mins = dates.map { by[it]?.rolled?.get(key) ?: 0 }
        val top = dailyGoal?.takeIf { it > 0 } ?: run {
            val done = mins.filter { it > 0 }.sorted()
            if (done.isEmpty()) 1 else done[((done.size - 1) * 0.95).toInt()].coerceAtLeast(1)
        }
        val cells = dates.mapIndexed { i, d -> PathCell(d, mins[i], if (mins[i] <= 0) 0f else (0.2f + 0.8f * mins[i] / top).coerceIn(0.2f, 1f)) }
        var longest = 0
        var run = 0
        for (m in mins) { run = if (m > 0) run + 1 else 0; longest = maxOf(longest, run) }
        var current = 0
        for (i in mins.indices.reversed()) {
            if (mins[i] > 0) current++
            else if (dates[i] == today && current == 0) continue
            else break
        }
        return PathYear(cells, mins.count { it > 0 }, mins.sum(), longest, current)
    }
}
