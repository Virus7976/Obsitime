package app.obsitime.data

import app.obsi.core.data.Omni
import app.obsi.core.time.Aim
import app.obsi.core.time.Aims
import app.obsi.core.time.DailyTask
import app.obsi.core.time.DailyTasks
import app.obsi.core.time.Day
import app.obsi.core.time.Lines
import app.obsi.core.time.OneThing
import app.obsi.core.time.OneThingDone
import app.obsi.core.time.OneThings
import app.obsi.core.time.TaskBlock
import app.obsi.core.time.TaskFormat
import app.obsi.core.time.TaskMark
import app.obsi.core.time.TaskOp
import app.obsi.core.time.TaskState
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow

/**
 * The goal pyramid, as the app shows it: an aim on top, the paths that serve it in the middle, the daily tasks that
 * make up the bottom. Core reads and writes every line (DailyTasks, TaskBlock, Aims, OneThings); this only puts them
 * together for the screens. No Android in it, so it is tested.
 */
object Pyramid {
    /** Where the Tasks plugin keeps its settings, read once per vault for [TaskFormat.fromTasksPlugin]. */
    const val TASKS_PLUGIN_JSON = ".obsidian/plugins/obsidian-tasks-plugin/data.json"

    /** Rows the Today card shows before "4 more". */
    const val SHOWN = 5

    /** A daily task due today and where it stands. [auto]: done by tracked time, not ticked in the note yet. */
    data class TodayTask(val task: DailyTask, val state: TaskState, val auto: Boolean = false) {
        val done: Boolean get() = state == TaskState.Done
        val open: Boolean get() = state == TaskState.Open
        val key: String get() = DailyTasks.key(task.name)
    }

    /**
     * Today's tasks: those due on [date] (the logical date, never a wall-clock one), each with its state in the note.
     * A task with `⏱ 20m` and a path counts as done once that much time is tracked on its path ([minutesOn]), unless
     * you unticked it by hand today ([untickedAuto] holds its key).
     */
    fun today(
        tasks: List<DailyTask>,
        date: LocalDate,
        isDayOff: (LocalDate) -> Boolean,
        marks: Map<String, TaskMark>,
        minutesOn: (String) -> Int,
        untickedAuto: Set<String> = emptySet(),
    ): List<TodayTask> = DailyTasks.dueOn(tasks, date, isDayOff).map { t ->
        val k = DailyTasks.key(t.name)
        val state = marks[k]?.state ?: TaskState.Open
        val auto = state == TaskState.Open && t.minutes > 0 && t.path.isNotEmpty() && k !in untickedAuto && minutesOn(t.path) >= t.minutes
        TodayTask(t, if (auto) TaskState.Done else state, auto)
    }

    /**
     * The Today card's order: tasks of the running path first, then those of the block planned now, then the rest in
     * list order. Done and skipped ones go to the fold at the end.
     */
    fun order(list: List<TodayTask>, running: String?, blockNow: String?): List<TodayTask> {
        fun rank(t: TodayTask): Int = when {
            running != null && t.task.path.isNotEmpty() && TimePaths.isUnder(t.task.path, running) -> 0
            running != null && t.task.path.isNotEmpty() && TimePaths.isUnder(running, t.task.path) -> 0
            blockNow != null && t.task.path.isNotEmpty() && (TimePaths.isUnder(t.task.path, blockNow) || TimePaths.isUnder(blockNow, t.task.path)) -> 1
            else -> 2
        }
        val (open, closed) = list.partition { it.open }
        return open.withIndex().sortedWith(compareBy({ rank(it.value) }, { it.index })).map { it.value } + closed
    }

    /** "3 done", "3 done, 1 not today": the fold's words. Null when nothing is closed. */
    fun foldWords(list: List<TodayTask>): String? {
        val done = list.count { it.done }
        val skipped = list.count { it.state == TaskState.Skipped }
        if (done + skipped == 0) return null
        return listOfNotNull(done.takeIf { it > 0 }?.let { "$it done" }, skipped.takeIf { it > 0 }?.let { "$it not today" }).joinToString(", ")
    }

    /** The open daily task of the running path, for the notice's and the widget's "Done: Read". */
    fun forRunning(list: List<TodayTask>, running: String?): TodayTask? {
        if (running.isNullOrBlank()) return null
        return list.firstOrNull { it.open && it.task.path.isNotEmpty() && (TimePaths.isUnder(running, it.task.path) || TimePaths.isUnder(it.task.path, running)) }
    }

    /**
     * The tasks of [date] that tracked time must never tick again, from [entries] ("date|key", kept on the phone so
     * a restart does not forget them): one you unticked by hand in the app, and one the app ticked once already
     * (open again means you unticked it, here or in Obsidian). Other days' entries are ignored.
     */
    fun held(entries: List<String>, date: String): Set<String> =
        entries.mapNotNull { e -> e.substringBefore('|').takeIf { it == date }?.let { e.substringAfter('|', "") } }.filter { it.isNotEmpty() }.toSet()

    /** [entries] with [keys] held on [date]; only [date]'s entries are kept, so the list never grows. */
    fun hold(entries: List<String>, date: String, keys: Collection<String>): List<String> {
        val have = held(entries, date)
        val add = keys.filter { it.isNotEmpty() && it !in have }
        if (add.isEmpty() && entries.all { it.substringBefore('|') == date }) return entries
        return (have + add).map { "$date|$it" }
    }

    /**
     * A day's note with its tasks written because the note is being written anyway: an open line for each task due,
     * and the ones done by tracked time ticked. Only task lines change ([TaskBlock.onlyTaskLinesChanged]).
     */
    fun writeAlong(text: String, list: List<TodayTask>, date: LocalDate, fmt: TaskFormat): String {
        if (list.isEmpty()) return text
        val due = list.map { it.task }
        var t = TaskBlock.ensure(text, due, date, fmt)
        for (a in list.filter { it.auto }) t = TaskBlock.apply(t, a.task, TaskOp.Tick, date, fmt, due)
        return t
    }

    // ------------------------------------------------------------ The tree

    /** One aim and the paths it lists, in its order. */
    data class AimNode(val aim: Aim, val paths: List<String>)

    /** The Paths page: aims with their paths, then the other paths; tasks by path key, and tasks with no shown path. */
    data class Tree(val aims: List<AimNode>, val other: List<String>, val tasksByPath: Map<String, List<DailyTask>>, val loose: List<DailyTask>)

    /**
     * Puts [all] paths (every path and parent known, sorted) under the aims that list them. A path listed by an aim
     * takes the paths under it along. Tasks sit under the path row they name; a task on a path that is not shown, or
     * on none, is loose.
     */
    fun tree(aims: List<Aim>, all: List<String>, tasks: List<DailyTask>): Tree {
        val used = HashSet<String>()
        val nodes = aims.map { a ->
            val mine = all.filter { p -> a.paths.any { TimePaths.isUnder(p, it) } && used.add(TimePaths.keyOf(p)) }
            // A listed path that was never tracked still shows, so a new aim is not empty.
            val extra = a.paths.filter { p -> mine.none { TimePaths.keyOf(it) == TimePaths.keyOf(p) } && used.add(TimePaths.keyOf(p)) }
            AimNode(a, (mine + extra).sortedBy { it.lowercase() })
        }
        val other = all.filter { TimePaths.keyOf(it) !in used }
        val shown = (nodes.flatMap { it.paths } + other).map { TimePaths.keyOf(it) }.toSet()
        val byPath = tasks.filter { it.path.isNotEmpty() && TimePaths.keyOf(it.path) in shown }.groupBy { TimePaths.keyOf(it.path) }
        val loose = tasks.filter { it.path.isEmpty() || TimePaths.keyOf(it.path) !in shown }
        return Tree(nodes, other, byPath, loose)
    }

    /** The depth to indent [path] under an aim: 0 for a path the aim lists, 1 for one under it, and so on. */
    fun depthUnder(aim: Aim, path: String): Int {
        val top = aim.paths.filter { TimePaths.isUnder(path, it) }.maxByOrNull { TimePaths.segments(it).size } ?: return 0
        return (TimePaths.segments(path).size - TimePaths.segments(top).size).coerceAtLeast(0)
    }

    /** Search over every level: true when [query] matches the text (fuzzy, as the omni pickers do). */
    fun matches(query: String, vararg texts: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return texts.any { t -> t.isNotBlank() && q.split(Regex("""\s+""")).all { w -> Omni.fuzzy(t, w) != null } }
    }

    /** Fuzzy-ranked [names] for an omni picker: best first, all when [query] is blank. */
    fun rank(names: List<String>, query: String): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return names
        return names.mapNotNull { n -> Omni.fuzzy(n, q)?.let { n to it.score } }.sortedByDescending { it.second }.map { it.first }
    }

    /** The aims with [path] moved under [to] (null = under no aim): it leaves every other aim's list. */
    fun movePath(aims: List<Aim>, path: String, to: String?): List<Aim> {
        val k = TimePaths.keyOf(path)
        return aims.map { a ->
            val kept = a.paths.filter { TimePaths.keyOf(it) != k }
            if (to != null && Aims.key(a.name) == Aims.key(to)) a.copy(paths = kept + TimePaths.cleanPath(path)) else a.copy(paths = kept)
        }
    }

    /** The aims whose list changed between [before] and [after], to write one at a time. */
    fun changed(before: List<Aim>, after: List<Aim>): List<Aim> = after.filter { a -> before.firstOrNull { Aims.key(it.name) == Aims.key(a.name) } != a }

    // ------------------------------------------------------------ The aim's ring and header

    /** Loop Habit Tracker's daily multiplier: a day's weight halves over about two weeks. */
    private val LOOP_M = 0.5.pow(1.0 / 13.0)

    /** The window the aim's ring looks at. */
    const val STRENGTH_DAYS = 28

    /**
     * An aim's strength, 0..1, as Loop Habit Tracker scores a habit, over [STRENGTH_DAYS] days ending on [end]: each
     * day a path under the aim was tracked (or one of its daily tasks done, [doneOn]) pulls it up, each day without
     * pulls it down, recent days weigh most. Days off are left out. Scaled so every day kept is 1.
     */
    fun strength(aim: Aim, days: Map<String, Day>, end: LocalDate, isDayOff: (LocalDate) -> Boolean, doneOn: (LocalDate) -> Boolean = { false }): Double {
        if (aim.paths.isEmpty()) return 0.0
        var score = 0.0
        var counted = 0
        for (i in STRENGTH_DAYS - 1 downTo 0) {
            val d = end.minusDays(i.toLong())
            if (isDayOff(d)) continue
            val day = days[TimeDates.ymd(d)]
            val hit = doneOn(d) || (day != null && aim.paths.any { p -> (day.rolled[TimePaths.keyOf(p)] ?: 0) > 0 })
            score = score * LOOP_M + (if (hit) 1.0 else 0.0) * (1 - LOOP_M)
            counted++
        }
        if (counted == 0) return 0.0
        return (score / (1 - LOOP_M.pow(counted))).coerceIn(0.0, 1.0)
    }

    /** "8 months left", "3 weeks left", "5 days left", "Today", "2 days over"; null with no date. */
    fun timeLeft(by: LocalDate?, today: LocalDate): String? {
        by ?: return null
        val days = ChronoUnit.DAYS.between(today, by)
        return when {
            days < 0 -> if (days == -1L) "1 day over" else "${-days} days over"
            days == 0L -> "Today"
            days == 1L -> "1 day left"
            days < 14 -> "$days days left"
            days < 60 -> "${days / 7} weeks left"
            else -> ChronoUnit.MONTHS.between(today, by).let { m -> if (m >= 24) "${m / 12} years left" else "$m months left" }
        }
    }

    /** "Step 7 of 23: Apply to the U of A", or null with no steps left. */
    fun stepLine(aim: Aim): String? = Aims.nextStep(aim)?.let { (n, of, s) -> "Step $n of $of: ${s.text}" }

    // ------------------------------------------------------------ The one thing

    /** The path the one thing is about: its own `one-thing-path`, else the path of the daily task it names. */
    fun oneThingPath(o: OneThing, list: List<TodayTask>): String =
        o.path.ifBlank { list.firstOrNull { it.key == DailyTasks.key(o.text) }?.task?.path.orEmpty() }

    /** The daily task the one thing names, when it names one. */
    fun oneThingTask(o: OneThing, list: List<TodayTask>): TodayTask? =
        if (!o.isSet) null else list.firstOrNull { it.key == DailyTasks.key(o.text) }

    /**
     * The one thing as the wallpaper, screen saver and alarm screen show it ("★ Finish the lab"), or null when none
     * is set, it is done, or [on] is off (Settings › Screens, or a private lock screen).
     */
    fun screenLine(o: OneThing, auto: OneThingDone?, on: Boolean): String? =
        if (!on || !o.isSet || (o.done ?: auto) == OneThingDone.Yes) null else "\u2605 ${o.text.trim()}"

    /**
     * A plan block's daily tasks: how many of those under its path are done, of those due (Not today leaves the
     * count). Null when none are due under it. The block's thin line.
     */
    fun blockProgress(list: List<TodayTask>, blockPath: String): Pair<Int, Int>? {
        val under = list.filter { it.task.path.isNotEmpty() && TimePaths.isUnder(it.task.path, blockPath) && it.state != TaskState.Skipped }
        if (under.isEmpty()) return null
        return under.count { it.done } to under.size
    }

    /** Morning ends here for the one thing's question on Today (logical minutes). */
    const val MORNING_END = 12 * 60

    /**
     * Whether Today asks for the one thing: in the morning, and only for someone who uses the pyramid (aims or daily
     * tasks) or set one yesterday, so a stranger who never does is never asked.
     */
    fun asksOneThing(nowMinute: Int, aims: Int, tasks: Int, yesterdaySet: Boolean, todaySet: Boolean): Boolean =
        !todaySet && nowMinute < MORNING_END && (aims > 0 || tasks > 0 || yesterdaySet)

    /** The share of the one thing's critical blocks kept, 0..1, or null when it has none. */
    fun criticalShare(plan: List<Plan.Item>, day: Day?, path: String): Double? {
        if (path.isBlank()) return null
        val mine = plan.filter { it.critical && TimePaths.isUnder(it.path, path) }
        if (mine.isEmpty()) return null
        val sc = Plan.score(mine, day)
        return if (sc.critical <= 0) null else sc.criticalDone.toDouble() / sc.critical
    }

    /** Whether the one thing counts as done by itself today ([OneThings.autoDone] with today's facts). */
    fun autoDone(o: OneThing, list: List<TodayTask>, plan: List<Plan.Item>, day: Day?, counts: List<DayNote.Count>): OneThingDone? {
        val ticked = list.filter { it.done }.map { it.key }.toSet()
        val reached = o.path.isNotBlank() && counts.any { TimePaths.isUnder(it.path, o.path) && it.target > 0 && it.done >= it.target }
        return OneThings.autoDone(o, ticked, criticalShare(plan, day, o.path), reached)
    }

    /** What to offer as the one thing, best first, at most three: the critical block, yesterday's undone one, the weakest path of the nearest aim. */
    fun suggestions(plan: List<Plan.Item>, yesterday: OneThing, aims: List<Aim>, week: Map<String, Int>, today: LocalDate): List<OneThing> {
        val out = ArrayList<OneThing>()
        plan.firstOrNull { it.critical }?.let { out += OneThing(TimePaths.leafOf(it.path).ifEmpty { it.path }, it.path) }
        if (yesterday.isSet && yesterday.done != OneThingDone.Yes) out += OneThing(yesterday.text, yesterday.path)
        val near = aims.filter { it.paths.isNotEmpty() }.sortedBy { it.byDate ?: LocalDate.MAX }.firstOrNull()
        near?.paths?.minByOrNull { week[TimePaths.keyOf(it)] ?: 0 }?.let { out += OneThing(TimePaths.leafOf(it).ifEmpty { it }, it) }
        return out.distinctBy { DailyTasks.key(it.text) }.take(3)
    }

    /** The first "What to improve" line of [date]'s note: the Try next line the day after. Blank when none. */
    fun tryNext(yesterdayNote: String?): String =
        yesterdayNote?.let { runCatching { DayNote.rating(it) }.getOrNull() }?.improve?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()

    // ------------------------------------------------------------ Guards for the settings note

    private fun outside(t: String, region: (Lines) -> IntArray?): List<String> {
        val l = Lines(t)
        val r = region(l)
        return l.lines.filterIndexed { i, _ -> r == null || i < r[0] || i > r[1] }.map { it.removeSuffix("\r") }.filter { it.isNotBlank() }
    }

    /** True when only the "## Daily tasks" section changed (or was added). */
    fun onlyTasksChanged(old: String, next: String): Boolean = outside(old, DailyTasks::region) == outside(next, DailyTasks::region)

    /** True when only the "## Aims" section changed (or was added). */
    fun onlyAimsChanged(old: String, next: String): Boolean = outside(old, Aims::region) == outside(next, Aims::region)
}
