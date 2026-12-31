package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.Lines
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeShared

/**
 * "Off the clock": time that fills the day but never counts in totals, goals or reviews (sleep, a nap). Off-the-clock
 * time still shows on the time log, the day strip, the plan and the wallpaper, and it still covers the day: no gap,
 * no "nothing tracked" reminder while it runs.
 *
 * Where it is kept: an "Off the clock" column in the path table of `Obsi/ObsiTime/ObsiTime.md`, which both the
 * phone and Hours on the desktop read and write. A cell says `yes` (off the clock) or `no` (counts); an empty cell
 * follows the parent path, and a path named Sleep or Nap (at any level) is off the clock until it is switched.
 * Old versions of either app keep a column they do not know when they rewrite a row, and leave the cell empty on
 * a row they add, so nothing is lost. One entry is off the clock with `#off` in its note.
 *
 * No Android in it.
 */
object OffClock {
    /** The column's name as written in a new column. */
    const val COLUMN = "Off the clock"

    /** The tag that takes one entry off the clock. */
    const val TAG = "off"

    /** Path names that are off the clock until switched. */
    private val DEFAULT_OFF = setOf("sleep", "nap")

    private val HEAD = setOf("off the clock", "off-the-clock", "off clock", "off-clock", "offclock")
    private val YES = Regex("^(yes|true|on|x|off|✓)$", RegexOption.IGNORE_CASE)
    private val NO = Regex("^(no|false|counts|count)$", RegexOption.IGNORE_CASE)

    /** The paths switched by hand, by [TimePaths.keyOf]: true = off the clock, false = counts. */
    data class Clock(val set: Map<String, Boolean> = emptyMap()) {
        /** True when time on [path] is off the clock: its own switch, else the nearest parent's, else Sleep or Nap. */
        fun isOff(path: String): Boolean {
            var p = TimePaths.cleanPath(path)
            while (p.isNotEmpty()) {
                set[TimePaths.keyOf(p)]?.let { return it }
                if (TimePaths.leafOf(p).lowercase() in DEFAULT_OFF) return true
                p = TimePaths.parentOf(p)
            }
            return false
        }

        /** True when [path] has a switch of its own (not one it follows). */
        fun isSet(path: String): Boolean = TimePaths.keyOf(path) in set

        /** One entry: its path, or `#off` in its note. */
        fun isOff(e: DayEntry): Boolean = isOff(e.shown) || Tags.has(e.note, TAG)

        /** An entry by its (resolved) path and note. */
        fun isOff(path: String, note: String): Boolean = isOff(path) || Tags.has(note, TAG)

        /** True when [path] counts (it is not off the clock). */
        fun counts(path: String): Boolean = !isOff(path)

        /**
         * What to write for [path] to make it [off]: null (empty cell) when that is what it would be anyway from its
         * parent or the Sleep and Nap default, so the table only holds real choices.
         */
        fun switchFor(path: String, off: Boolean): Boolean? {
            val without = Clock(set - TimePaths.keyOf(path))
            return if (without.isOff(path) == off) null else off
        }
    }

    /** The switches in use, set by the tracker each time it reads the settings file. Screens read it from state. */
    @Volatile var current: Clock = Clock()

    // ------------------------------------------------------------ The table column

    /** A table row's cells, trimmed, "\|" read as "|" (as core's path table reads them). */
    internal fun cells(line: String): List<String> {
        var t = line.trim()
        if (t.startsWith("|")) t = t.substring(1)
        if (t.endsWith("|") && !t.endsWith("\\|")) t = t.substring(0, t.length - 1)
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < t.length) {
            if (t[i] == '\\' && i + 1 < t.length && t[i + 1] == '|') { cur.append('|'); i++ }
            else if (t[i] == '|') { out += cur.toString().trim(); cur.setLength(0) }
            else cur.append(t[i])
            i++
        }
        out += cur.toString().trim()
        return out
    }

    private fun rowText(c: List<String>) = "| " + c.joinToString(" | ") { it.replace("|", "\\|") } + " |"

    private val ROW = Regex("""^\s*\|""")
    private val RULE = Regex("""^\s*\|?\s*:?-{2,}""")

    private class Table(val head: Int, val pathCol: Int, val clockCol: Int, val first: Int, val last: Int)

    /** The path table: the first table whose header has a Path cell (the one core reads). */
    private fun table(l: Lines): Table? {
        for (i in 0 until l.length - 1) {
            if (!ROW.containsMatchIn(l[i])) continue
            val head = cells(l[i]).map { it.lowercase() }
            val pathCol = head.indexOf("path")
            if (pathCol < 0 || !RULE.containsMatchIn(l[i + 1])) continue
            var last = i + 1
            while (last + 1 < l.length && ROW.containsMatchIn(l[last + 1])) last++
            return Table(i, pathCol, head.indexOfFirst { it in HEAD }, i + 2, last)
        }
        return null
    }

    /** The switches in a settings file's text. A missing column or file means none (Sleep and Nap still default). */
    fun read(text: String?): Clock {
        if (text.isNullOrEmpty()) return Clock()
        return runCatching {
            val l = Lines(text)
            val t = table(l) ?: return Clock()
            if (t.clockCol < 0) return Clock()
            val out = LinkedHashMap<String, Boolean>()
            for (i in t.first..t.last) {
                val c = cells(l[i])
                val path = TimePaths.cleanPath(c.getOrElse(t.pathCol) { "" })
                if (path.isEmpty()) continue
                val v = c.getOrElse(t.clockCol) { "" }.trim()
                val k = TimePaths.keyOf(path)
                if (k in out) continue
                when {
                    YES.matches(v) -> out[k] = true
                    NO.matches(v) -> out[k] = false
                }
            }
            Clock(out)
        }.getOrDefault(Clock())
    }

    /**
     * Sets [path]'s switch in the settings file, by line: true = off the clock, false = counts, null = follow the
     * parent (or the Sleep and Nap default). Adds the row and the column when missing; every other cell stays.
     */
    fun write(l: Lines, path: String, off: Boolean?) {
        val clean = TimePaths.cleanPath(path)
        if (clean.isEmpty()) return
        var t = table(l)
        if (t == null || findRow(l, t, clean) < 0) {
            if (off == null) return
            TimeShared.setRow(l, PathRow.empty(clean))
            t = table(l) ?: return
        }
        if (t.clockCol < 0) {
            if (off == null) return
            l[t.head] = rowText(cells(l[t.head]) + COLUMN)
            l[t.head + 1] = rowText(cells(l[t.head + 1]) + "---")
            for (i in t.first..t.last) {
                val c = cells(l[i])
                if (c.any { it.isNotEmpty() }) l[i] = rowText(c + "")
            }
            t = table(l) ?: return
        }
        val i = findRow(l, t, clean)
        if (i < 0) return
        val c = cells(l[i]).toMutableList()
        while (c.size <= t.clockCol) c += ""
        c[t.clockCol] = when (off) { true -> "yes"; false -> "no"; null -> "" }
        val next = rowText(c)
        if (next != l[i]) l[i] = next
    }

    private fun findRow(l: Lines, t: Table, path: String): Int {
        val k = TimePaths.keyOf(path)
        for (i in t.first..t.last) if (TimePaths.keyOf(TimePaths.cleanPath(cells(l[i]).getOrElse(t.pathCol) { "" })) == k) return i
        return -1
    }

    // ------------------------------------------------------------ Counting

    /**
     * The day as it counts: off-the-clock entries stay in [Day.entries] (the time log and strip draw them) and its
     * gaps and untracked minutes stay as they were (the time is covered), but they leave the total, the good and
     * rated minutes and the rating. In [Day.rolled] an off entry counts only toward paths that are off the clock
     * themselves (so a goal on Sleep still sees its minutes; Life above Life/Sleep does not). Worked out from the
     * entries every time, so it is safe to run on a day that was counted already.
     */
    fun count(day: Day, clock: Clock = current): Day {
        // Nothing off and nothing taken out before: the day as core built it.
        if (day.entries.none { clock.isOff(it) } && day.total == day.entries.sumOf { it.min }) return day
        return recount(day, clock)
    }

    private fun recount(day: Day, clock: Clock): Day {
        val rolled = LinkedHashMap<String, Int>()
        val names = LinkedHashMap<String, String>()
        var total = 0
        var good = 0
        var rated = 0
        var sum = 0.0
        for (e in day.entries) {
            val off = clock.isOff(e)
            if (!off) {
                total += e.min
                e.rating?.let { r ->
                    rated += e.min
                    sum += r.toDouble() * e.min
                    if (r >= 4) good += e.min
                }
            }
            for (p in TimePaths.ancestors(e.shown)) {
                val k = p.lowercase()
                if (k !in names) names[k] = p
                if (off && !clock.isOff(p)) continue
                rolled[k] = (rolled[k] ?: 0) + e.min
            }
        }
        return day.copy(
            total = total, good = good, rated = rated,
            rating = if (rated > 0) Math.round(sum / rated * 10) / 10.0 else null,
            rolled = rolled, names = names,
        )
    }

    fun countAll(days: List<Day>, clock: Clock = current): List<Day> = days.map { count(it, clock) }

    /** The entries that count (for sums made from entries rather than from [Day.rolled]). */
    fun counted(entries: List<DayEntry>, clock: Clock = current): List<DayEntry> = entries.filterNot { clock.isOff(it) }

    /** Rolled-up minutes without the paths that are off the clock: for lists of where time went. */
    fun countedRolled(rolled: Map<String, Int>, names: Map<String, String> = emptyMap(), clock: Clock = current): Map<String, Int> =
        rolled.filterKeys { k -> clock.counts(names[k] ?: k) }

    // ------------------------------------------------------------ Colour

    /** How strongly off-the-clock time is drawn: its path colour at this much, so a night reads quieter than a day. */
    const val QUIET = 0.45f

    /** [argb] made quieter: blended toward [bg] when given (the wallpaper), else see-through (over a track). */
    fun quiet(argb: Int, bg: Int? = null): Int {
        if (bg == null) return (Math.round(((argb ushr 24) and 0xFF) * QUIET) shl 24) or (argb and 0xFFFFFF)
        fun mix(shift: Int): Int {
            val a = (argb shr shift) and 0xFF
            val b = (bg shr shift) and 0xFF
            return Math.round(b + (a - b) * QUIET) and 0xFF
        }
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    // ------------------------------------------------------------ Suggestions

    /**
     * True when an off-the-clock path may be offered at [minute]: near one of its usual times (from [slots]), or
     * in the night outside the [awake] hours ("06:30-22:30", an hour into them either side). A path that counts is
     * always offered. So Sleep is not the first chip at noon, and a nap shows when you usually nap.
     */
    fun offerable(path: String, minute: Int, slots: List<UsualSlot>, awake: String, clock: Clock = current): Boolean {
        if (!clock.isOff(path)) return true
        val k = TimePaths.keyOf(path)
        if (slots.any { TimePaths.keyOf(it.path) == k && TimeOfDay.distance(it.minute, minute) <= 60 }) return true
        val (from, to) = awakeRange(awake) ?: return true
        val m = ((minute % 1440) + 1440) % 1440
        return if (from < to) m < from + 60 || m >= to - 60 else m in (to - 60)..(from + 59)
    }

    /** Leaves out off-the-clock paths that are not [offerable] now. */
    fun offered(paths: List<String>, minute: Int, slots: List<UsualSlot>, awake: String, clock: Clock = current): List<String> =
        paths.filter { offerable(it, minute, slots, awake, clock) }

    private val RANGE = Regex("""^\s*(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})\s*$""")

    internal fun awakeRange(awake: String): Pair<Int, Int>? {
        val m = RANGE.find(awake) ?: return null
        val (a, b, c, d) = m.destructured
        val from = a.toInt() * 60 + b.toInt()
        val to = c.toInt() * 60 + d.toInt()
        if (from !in 0..1439 || to !in 0..1440 || from == to) return null
        return from to to
    }
}
