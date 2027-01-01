package app.obsitime.data

import app.obsi.core.time.DailyTask
import app.obsi.core.time.DailyTasks
import app.obsi.core.time.Day
import app.obsi.core.time.DaySpread
import app.obsi.core.time.DaySpreads
import app.obsi.core.time.PathRow
import app.obsi.core.time.Repeat
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * The learned-setup offers of the goal pyramid, as evidence functions for the offer engine: each returns a
 * [SetupOffer] only when the evidence holds today, else null. Ids are shared with Hours, so a "Not now" on either
 * side is never asked again: `daily-task:<path>` and `floor:<path>`. No Android in it.
 */
object PyramidOffers {
    const val DAILY_TASK = "daily-task"
    const val FLOOR = "floor"

    /** Days looked back for a daily habit, and how many of them it needs at the same part of the day. */
    const val HABIT_WINDOW = 7
    const val HABIT_DAYS = 4

    /** A day counts for a path when it has at least this much of it. */
    const val HABIT_MIN = 10

    /** The floor offer needs every one of the last [FLOOR_WEEKS] weeks kept, and a lowest week of at least [FLOOR_MIN] minutes. */
    const val FLOOR_WEEKS = 4
    const val FLOOR_MIN = 60

    /** The floor is offered in steps of this many minutes, rounded down, so it is a minimum you already beat. */
    const val FLOOR_STEP = 15

    enum class Part(val word: String) { MORNING("mornings"), AFTERNOON("afternoons"), EVENING("evenings") }

    fun partOf(minute: Int): Part {
        val m = Math.floorMod(minute, TimeDates.DAY)
        return when {
            m < 12 * 60 -> Part.MORNING
            m < 17 * 60 -> Part.AFTERNOON
            else -> Part.EVENING
        }
    }

    fun dailyTaskId(path: String) = "$DAILY_TASK:${TimePaths.cleanPath(path)}"
    fun floorId(path: String) = "$FLOOR:${TimePaths.cleanPath(path)}"

    /**
     * "Reading on 5 of 7 mornings. Make it a daily task?": a path done at the same part of the day on [HABIT_DAYS] of
     * the last [HABIT_WINDOW] days before [today], with no daily task on it yet. Off-the-clock paths and declined
     * offers never show. [days] are the days kept (any order); today is left out, it is not over.
     */
    fun dailyTask(
        days: List<Day>,
        today: String,
        tasks: List<DailyTask>,
        offClock: (String) -> Boolean,
        declined: (String) -> Boolean,
    ): SetupOffer? {
        val window = (1..HABIT_WINDOW).map { TimeDates.addDays(today, -it) }.toSet()
        // (path key, part) -> the dates it held, and the path as shown.
        val hits = HashMap<Pair<String, Part>, MutableSet<String>>()
        val shown = HashMap<String, String>()
        for (d in days) {
            if (d.date !in window) continue
            val byPath = d.entries.filter { it.shown.isNotBlank() }.groupBy { TimePaths.keyOf(it.shown) }
            for ((k, list) in byPath) {
                if (list.sumOf { it.min } < HABIT_MIN) continue
                shown.putIfAbsent(k, list.first().shown)
                hits.getOrPut(k to partOf(list.minOf { it.start })) { HashSet() } += d.date
            }
        }
        val best = hits.entries.filter { it.value.size >= HABIT_DAYS }
            .filter { (kp, _) ->
                val path = shown[kp.first] ?: return@filter false
                !offClock(path) && !declined(dailyTaskId(path)) &&
                    tasks.none { t -> (t.path.isNotEmpty() && TimePaths.keyOf(t.path) == kp.first) || DailyTasks.key(t.name) == DailyTasks.key(TimePaths.leafOf(path)) }
            }
            .maxWithOrNull(compareBy({ it.value.size }, { it.key.first }))
            ?: return null
        val path = shown[best.key.first]!!
        val n = best.value.size
        val weekdaysOnly = best.value.all { TimeDates.parseYmd(it)?.dayOfWeek?.let { w -> w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY } == true }
        val repeat = if (weekdaysOnly && n >= 5) Repeat.Weekdays(Repeat.WEEKDAYS) else Repeat.EVERY_DAY
        val leaf = TimePaths.leafOf(path).ifEmpty { path }
        return SetupOffer(
            id = dailyTaskId(path), kind = DAILY_TASK,
            text = "$leaf on $n of $HABIT_WINDOW ${best.key.second.word}. Make it a daily task?",
            path = path, target = repeat.text, days = n,
        )
    }

    /** The daily task Yes on [dailyTask] adds. */
    fun taskFor(o: SetupOffer): DailyTask =
        DailyTask(TimePaths.leafOf(o.path).ifEmpty { o.path }, o.path, DailyTasks.parseRepeat(o.target))

    // ------------------------------------------------------------ The floor

    /** The first day of the week holding [date]. */
    fun weekStartOf(date: LocalDate, weekStart: DayOfWeek): LocalDate = date.minusDays(Math.floorMod(date.dayOfWeek.value - weekStart.value, 7).toLong())

    /**
     * Floor, average and best week of [path] (and the paths under it) over the last [FLOOR_WEEKS] whole weeks before
     * the week of [today], through core's [DaySpreads]. A week with nothing tracked at all is left out. [day] gives a
     * kept day by date, null when there is none.
     */
    fun weekSpread(path: String, today: LocalDate, weekStart: DayOfWeek, day: (String) -> Day?): DaySpread? {
        val thisWeek = weekStartOf(today, weekStart)
        val k = TimePaths.keyOf(path)
        val lastDay = thisWeek.minusDays(1).dayOfWeek
        return DaySpreads.of(end = thisWeek.minusDays(1), days = FLOOR_WEEKS * 7, missingAsZero = false, skip = { it.dayOfWeek != lastDay }) { end ->
            val week = (0..6).mapNotNull { day(TimeDates.ymd(end.minusDays(it.toLong()))) }
            if (week.none { it.total > 0 }) null else week.sumOf { it.rolled[k] ?: 0 }
        }
    }

    /** "Floor 3h · average 5h · best 8h", a week. */
    fun spreadWords(s: DaySpread): String =
        "Floor ${TimeDates.duration(s.floor)} · average ${TimeDates.duration(s.average.toInt())} · best ${TimeDates.duration(s.best)}"

    /**
     * "Your lowest week was 3h. Make 3h your minimum?": when every one of the last [FLOOR_WEEKS] weeks was kept, the
     * lowest held at least [FLOOR_MIN] minutes, and the path has no goal of its own yet. Yes sets the goal
     * ([SetupOffer.target], "≥ 3h week").
     */
    fun floor(path: String, spread: DaySpread?, row: PathRow?, offClock: Boolean, declined: (String) -> Boolean): SetupOffer? {
        val s = spread ?: return null
        if (s.days < FLOOR_WEEKS || s.floor < FLOOR_MIN || offClock) return null
        if (!row?.goal.isNullOrBlank()) return null
        if (declined(floorId(path))) return null
        val m = s.floor / FLOOR_STEP * FLOOR_STEP
        val words = TimeDates.duration(m)
        return SetupOffer(
            id = floorId(path), kind = FLOOR,
            text = "Your lowest week was $words. Make $words your minimum?",
            path = path, target = Goals.format(Goal(atLeast = true, minutes = m, per = "week")), days = s.days * 7,
        )
    }
}
