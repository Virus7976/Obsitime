package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths

/**
 * The one quiet ping when what runs reaches today's goal ("Read: 1h today, goal reached") or its limit
 * ("Phone: 1h, at your limit"). The goal is the path's own daily goal or its nearest parent's, as on the running
 * dot's ring. No Android in it.
 */
object GoalPing {
    /** [path] is where the goal lives (the run's path or a parent); [atMs] when the run reaches it. */
    data class Ping(val path: String, val atMs: Long, val limit: Boolean, val target: Int, val words: String)

    /**
     * When the running entry [run] (started at [startMs]) reaches today's daily goal or limit. Minutes of other
     * entries today count toward it; the run's own minutes are counted from its start, not from the last read.
     * Null when there is no daily goal for today, or it was reached more than [lateMs] before [nowMs] (no ping
     * for a goal long passed; an alarm that fires a little late still finds its goal with a small [lateMs]).
     */
    fun next(run: DayEntry, rows: Map<String, PathRow>, today: Day?, startMs: Long, nowMs: Long, lateMs: Long = 0L, off: (String) -> Boolean = WeekRules.current::isOff): Ping? {
        val day = today ?: return null
        if (run.date != day.date) return null
        // A day off pauses daily goals (as Today and the goal rows show): no ping for one.
        if (off(day.date)) return null
        // Off the clock (sleep): never a goal ping while it runs.
        val clock = OffClock.current
        if (clock.isOff(run)) return null
        var p = TimePaths.cleanPath(run.shown)
        while (p.isNotEmpty()) {
            val g = rows[TimePaths.keyOf(p)]?.goal?.let(Goals::parse)
            if (g != null) {
                if (g.per != "day" || !g.countsOn(day.date)) return null
                val key = TimePaths.keyOf(p)
                val others = day.entries.filter { it.id != run.id && TimePaths.isUnder(it.shown, p) && (clock.isOff(p) || !clock.isOff(it)) }.sumOf { it.min }
                val left = g.minutes - others
                if (left <= 0) return null
                val at = startMs + left * 60_000L
                if (at <= nowMs - lateMs) return null
                return Ping(day.names[key] ?: p, at, !g.atLeast, g.minutes, g.words)
            }
            p = TimePaths.parentOf(p)
        }
        return null
    }

    /** "Read: 1h today" / "Phone: 1h today, at your limit". */
    fun title(p: Ping): String {
        val name = TimePaths.leafOf(p.path).ifEmpty { p.path }
        val amount = app.obsi.core.time.TimeDates.duration(p.target)
        return if (p.limit) "$name: $amount today, at your limit" else "$name: $amount today"
    }

    fun text(p: Ping): String = if (p.limit) "Stop now, or keep going." else "Goal reached. It keeps running until you stop it."
}
