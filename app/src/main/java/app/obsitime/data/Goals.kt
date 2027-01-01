package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import java.time.DayOfWeek

/**
 * A path's goal or limit, from the Goal column of ObsiTime.md (design §4.6): "≥ 4h day Mon-Fri", "≤ 1h day",
 * "≥ 10h week". [atLeast] true is a goal (reach it), false a limit (stay under it). [days] are the weekdays a
 * daily goal counts on; empty means every day.
 */
data class Goal(val atLeast: Boolean, val minutes: Int, val per: String, val days: Set<DayOfWeek> = emptySet()) {
    /** "4h a day, Mon to Fri", "Under 1h a day". */
    val words: String get() {
        val amount = TimeDates.duration(minutes)
        val each = when (per) { "week" -> "a week"; "month" -> "a month"; else -> "a day" }
        val on = if (days.isEmpty() || days.size == 7) "" else ", " + Goals.dayWords(days)
        return (if (atLeast) "$amount $each" else "Under $amount $each") + on
    }

    /** True when a daily goal counts on this date. */
    fun countsOn(date: String): Boolean {
        if (per != "day" || days.isEmpty()) return true
        return TimeDates.parseYmd(date)?.dayOfWeek in days
    }
}

/** Reads and writes the Goal column, and works out how far along a goal is. No Android in it. */
object Goals {
    private val ORDER = listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    private val SHORT = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
    private val AMOUNT = Regex("""(\d+(?:[.,]\d+)?)\s*(h|hr|hrs|hours?|m|min|mins|minutes?)(?![a-z])""")

    /** The goal in a Goal cell, or null when the cell is empty or says nothing we can read. */
    fun parse(text: String): Goal? {
        val t = text.trim().lowercase()
        if (t.isEmpty()) return null
        val atLeast = when {
            t.startsWith("≤") || t.startsWith("<=") || t.startsWith("<") || t.startsWith("max") || t.startsWith("at most") || t.startsWith("under") -> false
            else -> true
        }
        var minutes = 0
        for (m in AMOUNT.findAll(t)) {
            val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: continue
            minutes += if (m.groupValues[2].startsWith("h")) Math.round(n * 60).toInt() else Math.round(n).toInt()
        }
        if (minutes <= 0) return null
        val per = when {
            // "week", "weeks", "weekly", never "weekdays" or "weekends" (those are days of a daily goal).
            Regex("""\b(weeks?|weekly|wk)\b""").containsMatchIn(t) -> "week"
            Regex("""\b(months?|monthly|mo)\b""").containsMatchIn(t) -> "month"
            else -> "day"
        }
        // Weekdays belong to a daily goal only; "month" would otherwise read as Mon.
        return Goal(atLeast, minutes, per, if (per == "day") weekdays(t) else emptySet())
    }

    /** "mon-fri", "sat sun", "weekdays", "weekends" in a cell, as weekdays. */
    private fun weekdays(t: String): Set<DayOfWeek> {
        if ("weekdays" in t) return ORDER.take(5).toSet()
        if ("weekends" in t || "weekend" in t) return ORDER.drop(5).toSet()
        val out = LinkedHashSet<DayOfWeek>()
        Regex("""\b(mon|tue|wed|thu|fri|sat|sun)[a-z]*\s*-\s*(mon|tue|wed|thu|fri|sat|sun)[a-z]*""").findAll(t).forEach { m ->
            val a = SHORT.indexOf(m.groupValues[1])
            val b = SHORT.indexOf(m.groupValues[2])
            var i = a
            while (true) { out += ORDER[i]; if (i == b) break; i = (i + 1) % 7 }
        }
        val rest = Regex("""\b(mon|tue|wed|thu|fri|sat|sun)[a-z]*\s*-\s*(mon|tue|wed|thu|fri|sat|sun)[a-z]*""").replace(t, " ")
        Regex("""\b(mon|tue|wed|thu|fri|sat|sun)""").findAll(rest).forEach { out += ORDER[SHORT.indexOf(it.groupValues[1])] }
        return out
    }

    /** The cell text for a goal, in the column's own style: "≥ 4h day Mon-Fri". */
    fun format(g: Goal): String {
        val amount = TimeDates.duration(g.minutes).replace(" ", "")
        val on = if (g.days.isEmpty() || g.days.size == 7) "" else " " + dayWords(g.days, cell = true)
        return (if (g.atLeast) "≥ " else "≤ ") + amount + " " + g.per + on
    }

    /** The most hours the goal editor's wheel offers: a day has 24, a week or month up to a week's 168. */
    fun maxHours(per: String): Int = if (per == "day") 24 else 168

    /**
     * The minutes the goal editor saves. The wheels show [original] as hours ([h0]) and 5-minute steps ([m0]), so a
     * goal like 1h 32m from Hours shows as 1h 30m; until a wheel moves, [original] is kept exactly.
     */
    fun wheelMinutes(original: Int?, h0: Int, m0: Int, h: Int, m: Int): Int =
        if (original != null && original > 0 && h == h0 && m == m0) original else h * 60 + m * 5

    /** "Mon to Fri", "Sat, Sun"; in a cell "Mon-Fri", "Sat Sun". */
    fun dayWords(days: Set<DayOfWeek>, cell: Boolean = false): String {
        val idx = ORDER.indices.filter { ORDER[it] in days }
        fun name(i: Int) = SHORT[i].replaceFirstChar { it.uppercase() }
        val run = idx.size > 2 && idx.last() - idx.first() == idx.size - 1
        return if (run) name(idx.first()) + (if (cell) "-" else " to ") + name(idx.last())
        else idx.joinToString(if (cell) " " else ", ") { name(it) }
    }

    /**
     * Minutes toward [g] for [path] (and everything under it) over [days], and the target for those days: a daily
     * goal over a week counts only its weekdays. Null target when the goal does not count in these days.
     */
    fun progress(g: Goal, path: String, days: List<Day>): Pair<Int, Int>? {
        val key = TimePaths.keyOf(path)
        val counted = if (g.per == "day") days.filter { g.countsOn(it.date) } else days
        if (counted.isEmpty()) return null
        val done = counted.sumOf { it.rolled[key] ?: 0 }
        val target = when (g.per) {
            "day" -> g.minutes * counted.size
            "week" -> Math.round(g.minutes * counted.size / 7.0).toInt().coerceAtLeast(1)
            else -> Math.round(g.minutes * counted.size / 30.0).toInt().coerceAtLeast(1)
        }
        return done to target
    }

    /**
     * "1h 20m left today" for a daily goal (or limit) that counts on [today] and is not reached (or used up) yet.
     * Null for weekly and monthly goals, a day it does not count on, or once it is met.
     */
    fun leftToday(g: Goal, path: String, today: Day?): String? {
        if (today == null || g.per != "day" || !g.countsOn(today.date)) return null
        val left = g.minutes - (today.rolled[TimePaths.keyOf(path)] ?: 0)
        if (left <= 0) return null
        return "${TimeDates.duration(left)} left today"
    }

    /** The ring's fill: done over target, 0..1. A limit fills the same way and is over when it passes 1. */
    fun fill(done: Int, target: Int): Float = if (target <= 0) 0f else (done.toFloat() / target).coerceIn(0f, 1f)

    /** True when a limit has been passed. */
    fun over(g: Goal, done: Int, target: Int): Boolean = !g.atLeast && done > target

    /**
     * How many of the days (or weeks) in [days] reached [g] for [path]: the monthly report's "Hit 18 of 22 days".
     * - Daily goals count only their weekdays. Today counts once reached; until then it is still open and left out
     *   (a limit already passed today counts as missed at once).
     * - A limit counts only days with something tracked: there is no telling an empty day was kept.
     * - Weekly goals count the weeks that start inside [days]; the week still running only once reached.
     * Null for a monthly goal, or when nothing counts.
     */
    fun hits(g: Goal, path: String, days: List<Day>, today: String, weekStart: Int = WeekRules.current.weekStart, off: (String) -> Boolean = WeekRules.current::isOff): GoalHits? {
        val key = TimePaths.keyOf(path)
        val list = days.filter { it.date <= today }
        if (list.isEmpty()) return null
        fun kept(done: Int, tracked: Boolean, target: Int = g.minutes) = if (g.atLeast) done >= target else tracked && done <= target
        var hit = 0
        var of = 0
        when (g.per) {
            "day" -> for (d in list) {
                // Days off pause a goal, like a weekday it is not set for.
                if (!g.countsOn(d.date) || off(d.date)) continue
                val done = d.rolled[key] ?: 0
                val tracked = d.total > 0
                if (!g.atLeast && !tracked) continue
                val ok = kept(done, tracked)
                if (d.date == today && !ok && (g.atLeast || done <= g.minutes)) continue
                of++
                if (ok) hit++
            }
            "week" -> {
                val by = list.associateBy { it.date }
                val first = list.minOf { it.date }
                val last = list.maxOf { it.date }
                val starts = list.map { TimeDates.weekStartOf(it.date, weekStart) }.distinct().filter { it >= first }
                for (w in starts) {
                    // A whole week off is not judged; a week with days off asks for less.
                    val target = WeekRules.weekTarget(g, w, off) ?: continue
                    val week = (0..6).map { TimeDates.addDays(w, it) }.filter { it <= today }
                    val done = week.sumOf { by[it]?.rolled?.get(key) ?: 0 }
                    val tracked = week.any { (by[it]?.total ?: 0) > 0 }
                    if (!g.atLeast && !tracked) continue
                    val ok = kept(done, tracked, target)
                    val current = TimeDates.addDays(w, 6) >= today
                    // A week cut off by the end of the range is not judged on half its days.
                    if (!current && TimeDates.addDays(w, 6) > last) continue
                    if (current && !ok && (g.atLeast || done <= target)) continue
                    of++
                    if (ok) hit++
                }
            }
            else -> return null
        }
        return if (of == 0) null else GoalHits(hit, of, g.per, g.atLeast)
    }
}

/** [hit] of [of] days (or weeks) reached a goal or kept a limit. */
data class GoalHits(val hit: Int, val of: Int, val per: String, val atLeast: Boolean) {
    /** "Hit 18 of 22 days", "Kept on 20 of 22 days", "Hit 3 of 4 weeks". */
    val words: String get() {
        val unit = if (per == "week") (if (of == 1) "week" else "weeks") else (if (of == 1) "day" else "days")
        return (if (atLeast) "Hit $hit of $of " else "Kept on $hit of $of ") + unit
    }
}
