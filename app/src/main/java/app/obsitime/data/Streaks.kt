package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths

/**
 * How many days (or weeks) in a row a goal was reached or a limit kept, counted back from now. No Android in it.
 *
 * - Today (this week) counts once a goal is reached; until then it is still open and neither adds nor breaks.
 *   A limit already passed today breaks the run at once.
 * - A daily goal that counts only on some weekdays skips the others ("Mon to Fri" runs over the weekend).
 * - A past day with nothing tracked at all breaks a limit's run too: there is no telling it was kept.
 * - Only the days given are looked at, so a run can never be longer than the history read.
 */
object Streaks {
    /** [weekStart]: the first day of a week goal's week, 1 Monday or 0 Sunday (Settings › Plan). */
    fun of(g: Goal, path: String, days: List<Day>, today: String, weekStart: Int = 1): Int = when (g.per) {
        "day" -> daily(g, path, days, today)
        "week" -> weekly(g, path, days, today, weekStart)
        else -> 0
    }

    fun daily(g: Goal, path: String, days: List<Day>, today: String): Int {
        if (days.isEmpty()) return 0
        val key = TimePaths.keyOf(path)
        val by = days.associateBy { it.date }
        val first = days.minOf { it.date }
        var n = 0
        var d = today
        while (d >= first) {
            if (g.countsOn(d)) {
                val day = by[d]
                val done = day?.rolled?.get(key) ?: 0
                val tracked = (day?.total ?: 0) > 0
                val kept = if (g.atLeast) done >= g.minutes else tracked && done <= g.minutes
                if (d == today) {
                    if (!g.atLeast && done > g.minutes) return 0
                    if (g.atLeast && kept) n++
                } else if (kept) n++ else break
            }
            d = TimeDates.addDays(d, -1)
        }
        return n
    }

    fun weekly(g: Goal, path: String, days: List<Day>, today: String, weekStart: Int = 1): Int {
        if (days.isEmpty()) return 0
        val key = TimePaths.keyOf(path)
        val by = days.associateBy { it.date }
        val first = days.minOf { it.date }
        var n = 0
        val thisWeek = TimeDates.weekStartOf(today, weekStart)
        var start = thisWeek
        // This week always; an earlier week only when all of it was read.
        while (start == thisWeek || start >= first) {
            val week = (0..6).map { TimeDates.addDays(start, it) }.filter { it <= today }
            val done = week.sumOf { by[it]?.rolled?.get(key) ?: 0 }
            val tracked = week.any { (by[it]?.total ?: 0) > 0 }
            val current = start == thisWeek
            val kept = if (g.atLeast) done >= g.minutes else tracked && done <= g.minutes
            if (current) {
                if (!g.atLeast && done > g.minutes) return 0
                if (g.atLeast && kept) n++
            } else if (kept) n++ else break
            start = TimeDates.addDays(start, -7)
        }
        return n
    }

    /** "6 days in a row", "3 weeks in a row"; null under two (one is not a run yet). */
    fun words(g: Goal, n: Int): String? {
        if (n < 2) return null
        return if (g.per == "week") "$n weeks in a row" else "$n days in a row"
    }
}
