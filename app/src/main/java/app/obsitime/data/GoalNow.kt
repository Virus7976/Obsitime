package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import java.time.Instant
import java.time.ZoneId

/**
 * One goal cell of ObsiTime.md, read either way: a time goal ("≥ 1h day Mon-Fri", [Goals]) or a count goal
 * ("5 times a day", [Plan.parseCount]). The two never overlap: a count has no hours in it. Hours (the desktop
 * plugin) reads the same cell the same way.
 */
sealed class GoalCell {
    data class Time(val goal: Goal) : GoalCell()
    data class Count(val goal: Plan.CountGoal) : GoalCell()

    /** "1h a day, Mon to Fri", "5 times a day". */
    val words: String get() = when (this) {
        is Time -> goal.words
        is Count -> GoalNow.countWords(goal)
    }

    /** The text that goes into the Goal column. */
    val cell: String get() = when (this) {
        is Time -> Goals.format(goal)
        is Count -> Plan.formatCount(goal)
    }

    companion object {
        fun parse(cell: String?): GoalCell? {
            val t = cell?.trim().orEmpty()
            if (t.isEmpty()) return null
            Plan.parseCount(t)?.let { return Count(it) }
            return Goals.parse(t)?.let { Time(it) }
        }
    }
}

/** A goal as it stands now, time or count, over its own span (today, or this week so far). */
data class GoalNowItem(
    /** Where the goal lives (the path whose row holds it). */
    val path: String,
    val count: Boolean,
    val atLeast: Boolean,
    /** "day" or "week". */
    val per: String,
    val done: Int,
    val target: Int,
    val words: String,
) {
    val reached: Boolean get() = atLeast && done >= target
    val over: Boolean get() = !atLeast && done > target
    val left: Int get() = maxOf(0, target - done)
    val fill: Float get() = Goals.fill(done, target)

    /** "40m of 1h", "3 of 5". */
    val value: String get() = if (count) "$done of $target" else "${TimeDates.duration(done)} of ${TimeDates.duration(target)}"

    /** "40m to go", "2 more", "Done", "10m over", "20m left" (a limit). */
    val status: String get() = when {
        reached -> "Done"
        over -> (if (count) "${done - target}" else TimeDates.duration(done - target)) + " over"
        count -> "${target - done} more"
        !atLeast -> "${TimeDates.duration(target - done)} left"
        else -> "${TimeDates.duration(target - done)} to go"
    }
}

/** How much of a day's goal the plan covers: [planned] ahead of now, and what is still [short] of it. */
data class GoalCover(val path: String, val words: String, val target: Int, val done: Int, val planned: Int) {
    val short: Int get() = maxOf(0, target - done - planned)

    /** "Goal 1h a day · 30m more to plan", "Goal 1h a day · planned", "Goal 1h a day · done". */
    val line: String get() = "Goal $words · " + when {
        done >= target -> "done"
        short == 0 -> "planned"
        else -> "${TimeDates.duration(short)} more to plan"
    }
}

/**
 * Goals as they stand now, for every place that shows one: the running card and its notification, the time log
 * rows, today's card, the plan and the evening nudge. No Android in it.
 *
 * Week goals count from the shared `week-start` ([WeekRules]: 0 Sunday, 1 Monday, 6 Saturday, as core's
 * [TimeDates.weekStartOf] and Hours' goalStreak take it), and the whole target counts for the week so far. Days off
 * pause goals: no daily goal on one, and a week goal asks for less in a week with days off.
 */
object GoalNow {
    /**
     * True when saving [cell] over [before] changes the goal. The same goal (read back from the cell, so "≥ 1 hr day"
     * and "≥ 1h day" are the same) writes nothing, so Save on an untouched goal never rewrites Hours' cell.
     * A daily goal on all seven days is the same as one on every day.
     */
    fun changed(before: GoalCell?, cell: GoalCell?): Boolean {
        fun norm(c: GoalCell?): GoalCell? = (c as? GoalCell.Time)?.let { t -> if (t.goal.days.size == 7) GoalCell.Time(t.goal.copy(days = emptySet())) else t } ?: c
        return norm(before) != norm(cell)
    }

    fun countWords(g: Plan.CountGoal): String =
        (if (g.base == 1) "Once a day" else "${g.base} times a day") + (if (g.step != 0) ", +${g.step} a week" else "")

    /** The dates of [date]'s week up to and including it. */
    fun weekSoFar(date: String, weekStart: Int): List<String> {
        val first = TimeDates.weekStartOf(date, weekStart)
        val out = ArrayList<String>()
        var d = first
        while (d <= date) { out += d; d = TimeDates.addDays(d, 1) }
        return out
    }

    /** [week] with [today] in place of its own copy (the cached days can be a read behind). */
    fun withToday(week: List<Day>, today: Day?): List<Day> {
        if (today == null) return week
        return week.filter { it.date != today.date && it.date < today.date } + today
    }

    /** The time goal for [path]: its own, or its nearest parent's. The path the goal lives on comes first. */
    fun goalFor(path: String, rows: Map<String, PathRow>): Pair<String, Goal>? {
        var p = TimePaths.cleanPath(path)
        while (p.isNotEmpty()) {
            val row = rows[TimePaths.keyOf(p)]
            val g = row?.goal?.let(Goals::parse)
            if (g != null) return (row.path.ifEmpty { p }) to g
            p = TimePaths.parentOf(p)
        }
        return null
    }

    /**
     * Minutes done toward [g] (on [path] and under it) over its own span, and its target: a daily goal on [today]
     * (null on a weekday it does not count on), a week goal over [week] (this week so far; null while it is not
     * all in memory). Null for month goals.
     */
    fun progress(g: Goal, path: String, today: Day?, week: List<Day>?, rules: WeekRules.Rules = WeekRules.current): Pair<Int, Int>? {
        val key = TimePaths.keyOf(path)
        return when (g.per) {
            "day" -> {
                val d = today ?: return null
                // A day off pauses a daily goal, like a weekday it is not set for.
                if (!g.countsOn(d.date) || rules.isOff(d.date)) return null
                (d.rolled[key] ?: 0) to g.minutes
            }
            "week" -> week?.let { w ->
                // A week with days off asks for less; a whole week off shows no goal.
                val first = w.minOfOrNull { it.date } ?: today?.date ?: return null
                val target = WeekRules.weekTarget(g, rules.weekOf(first), rules::isOff) ?: return null
                w.sumOf { it.rolled[key] ?: 0 } to target
            }
            else -> null
        }
    }

    /** The goal state for [path] (its own goal or its nearest parent's), as on its rows and the running card. */
    fun forPath(path: String, rows: Map<String, PathRow>, today: Day?, week: List<Day>?): GoalNowItem? {
        val (at, g) = goalFor(path, rows) ?: return null
        val (done, target) = progress(g, at, today, week) ?: return null
        return GoalNowItem(at, false, g.atLeast, g.per, done, target, g.words)
    }

    /**
     * Every goal set, time and count, as it stands now. Daily goals that do not count today and month goals are
     * left out. Goals first, then limits; within each, the ones still open first, nearest to done first (as Hours'
     * Today pane orders them).
     */
    fun all(rows: Map<String, PathRow>, today: Day?, week: List<Day>?, counts: List<DayNote.Count>): List<GoalNowItem> {
        val out = ArrayList<GoalNowItem>()
        for (row in rows.values) {
            if (row.archived) continue
            when (val c = GoalCell.parse(row.goal)) {
                is GoalCell.Time -> {
                    val (done, target) = progress(c.goal, row.path, today, week) ?: continue
                    out += GoalNowItem(row.path, false, c.goal.atLeast, c.goal.per, done, target, c.goal.words)
                }
                is GoalCell.Count -> {
                    val n = counts.firstOrNull { TimePaths.keyOf(it.path) == TimePaths.keyOf(row.path) }
                    val target = n?.target ?: Plan.countTarget(c.goal, today?.date ?: "")
                    out += GoalNowItem(row.path, true, true, "day", n?.done ?: 0, target, countWords(c.goal))
                }
                null -> {}
            }
        }
        return out.sortedWith(
            compareByDescending<GoalNowItem> { it.atLeast }
                .thenBy { it.reached }
                .thenByDescending { it.fill }
                .thenBy { it.path.lowercase() },
        )
    }

    /**
     * The running notification's goal words for [run], true for as long as it runs (the notification never ticks
     * a number): "1h goal at 10:35" (when it will be reached, counting from the run's start), "1h goal reached",
     * "30m limit at 10:35", "Over the 30m limit". A week goal shows only when it is reached today. Null with no
     * goal for its path, or a daily goal that does not count today.
     */
    fun runningLine(run: DayEntry, rows: Map<String, PathRow>, today: Day?, week: List<Day>?, startMs: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        val day = today ?: return null
        // Off the clock (sleep): no goal words while it runs.
        val offClock = OffClock.current
        if (offClock.isOff(run)) return null
        val (at, g) = goalFor(run.shown, rows) ?: return null
        val key = TimePaths.keyOf(at)
        val todayOthers = day.entries.filter { it.id != run.id && TimePaths.isUnder(it.shown, at) && (offClock.isOff(at) || !offClock.isOff(it)) }.sumOf { it.min }
        val others = when (g.per) {
            "day" -> if (g.countsOn(day.date) && !WeekRules.current.isOff(day.date)) todayOthers else return null
            "week" -> (week ?: return null).filter { it.date < day.date }.sumOf { it.rolled[key] ?: 0 } + todayOthers
            else -> return null
        }
        val amount = TimeDates.duration(g.minutes)
        val name = if (g.per == "week") "week goal" else "goal"
        val left = g.minutes - others
        if (left <= 0) return if (g.atLeast) "$amount $name reached" else "Over the $amount limit"
        val atMs = startMs + left * 60_000L
        val t = Instant.ofEpochMilli(atMs).atZone(zone)
        val startDay = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate()
        // A week goal that cannot be reached today says nothing rather than a far-off time.
        if (g.per == "week" && t.toLocalDate() != startDay) return null
        val clock = Hm.of(t.hour * 60 + t.minute)
        return if (g.atLeast) "$amount $name at $clock" else "$amount limit at $clock"
    }

    /** The goals still to reach today, for the evening nudge: daily goals only (time and count), never limits. */
    fun behind(items: List<GoalNowItem>): List<GoalNowItem> = items.filter { it.per == "day" && it.atLeast && !it.reached }

    /** The evening nudge's title and text for [behind]; null when nothing is behind. */
    fun nudgeWords(behind: List<GoalNowItem>): Pair<String, String>? {
        if (behind.isEmpty()) return null
        fun leaf(p: String) = TimePaths.leafOf(p).ifEmpty { p }
        fun what(i: GoalNowItem) = if (i.count) "${i.left} more" else "${TimeDates.duration(i.left)} to go"
        if (behind.size == 1) {
            val i = behind.single()
            return "${leaf(i.path)}: ${what(i)} today" to "Your goal is ${i.words.replaceFirstChar { it.lowercase() }}."
        }
        return "${behind.size} goals to go today" to behind.joinToString(", ") { "${leaf(it.path)} ${what(it)}" }
    }

    /**
     * How the plan of [date] covers each daily time goal that counts that day (never limits): what is done
     * ([day]'s minutes), and the minutes planned from [nowMinute] on (the whole plan when null, a day ahead).
     */
    fun cover(rows: Map<String, PathRow>, date: String, plan: List<Plan.Item>, day: Day?, nowMinute: Int?): List<GoalCover> {
        val out = ArrayList<GoalCover>()
        for (row in rows.values) {
            if (row.archived) continue
            val g = Goals.parse(row.goal) ?: continue
            if (g.per != "day" || !g.atLeast || !g.countsOn(date)) continue
            val done = day?.takeIf { it.date == date }?.rolled?.get(TimePaths.keyOf(row.path)) ?: 0
            val planned = plan.filter { TimePaths.isUnder(it.path, row.path) }.sumOf { p ->
                val from = if (nowMinute == null) p.start else maxOf(p.start, nowMinute)
                maxOf(0, p.end - from)
            }
            out += GoalCover(row.path, g.words, g.minutes, done, planned)
        }
        return out.sortedBy { it.path.lowercase() }
    }

    /** The plan page's word on goals: "Reading needs 30m more", "2 goals need 1h 10m more"; null when covered. */
    fun coverWords(covers: List<GoalCover>): String? {
        val short = covers.filter { it.short > 0 }
        if (short.isEmpty()) return null
        if (short.size == 1) return "${TimePaths.leafOf(short[0].path).ifEmpty { short[0].path }} needs ${TimeDates.duration(short[0].short)} more"
        return "${short.size} goals need ${TimeDates.duration(short.sumOf { it.short })} more"
    }

    /** The cover for a block of [path]: the goal of it or of its nearest parent with one. */
    fun coverFor(path: String, covers: List<GoalCover>): GoalCover? {
        var p = TimePaths.cleanPath(path)
        while (p.isNotEmpty()) {
            covers.firstOrNull { TimePaths.keyOf(it.path) == TimePaths.keyOf(p) }?.let { return it }
            p = TimePaths.parentOf(p)
        }
        return null
    }

    /** [paths] with the goals still short of the plan first, most short first: what "Plan …" offers on top. */
    fun suggestFirst(paths: List<String>, covers: List<GoalCover>): List<String> {
        val first = covers.filter { it.short > 0 }.sortedByDescending { it.short }.map { it.path }
        return (first + paths).distinctBy { TimePaths.keyOf(it) }
    }
}
