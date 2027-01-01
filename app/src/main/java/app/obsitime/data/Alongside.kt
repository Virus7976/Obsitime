package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import java.time.LocalDate

/**
 * Alongside paths (the path page's "Runs alongside" switch, core PathRow.alongside, the path table's Alongside
 * column). A podcast or a commute can run at the same time as other paths without stopping them: starting one keeps
 * what runs, and starting a normal path keeps the alongside ones running. Each has its own Stop. Their time counts in
 * full (it is not taken off the other path), overlaps with them are not flagged, and Review shows it on its own line.
 *
 * Core reads the time log as one line of entries: an open entry ends at the next start (DayBuild.resolveEnds), and
 * TimeStore.start ends what runs. So a running alongside path is kept on this phone ([Run], in PhoneSettings) and
 * written as a finished entry, with its own end, when it stops. An ended entry never cuts another one short, except
 * an open one that started before it: while such an entry runs, the finished alongside entry waits ([Done]) and is
 * written as soon as that run ends ([writable]). Pure, so tested.
 */
object Alongside {
    /** One alongside run: its path, its calendar date and minute, and when it started (ms) for the live count. */
    data class Run(val path: String, val date: String, val start: Int, val startMs: Long)

    /**
     * A finished alongside run waiting to be written: [date] and [start]..[end] as the notes store them. [id] is the
     * entry id it is written with, fixed when it stops, so a write cut short by the app being killed is never
     * written twice (an entry with that id already there means it went in).
     */
    data class Done(val path: String, val date: String, val start: Int, val end: Int, val id: String = "")

    /** True when [path], or a path it sits under, runs alongside. */
    fun isOn(path: String, rows: Map<String, PathRow>): Boolean =
        TimePaths.ancestors(path).any { rows[TimePaths.keyOf(it)]?.alongside == true }

    /** The rows in use, set by the tracker each time it reads the settings. */
    @Volatile var rows: Map<String, PathRow> = emptyMap()

    fun isOn(path: String): Boolean = isOn(path, rows)

    // ------------------------------------------------------------ Phone storage

    private const val SEP = "\t"

    fun encodeRun(r: Run): String = listOf(r.path, r.date, r.start.toString(), r.startMs.toString()).joinToString(SEP)

    fun decodeRun(s: String): Run? = runCatching {
        val p = s.split(SEP)
        if (p.size != 4 || p[0].isBlank() || TimeDates.parseYmd(p[1]) == null) null else Run(p[0], p[1], p[2].toInt(), p[3].toLong())
    }.getOrNull()

    fun encodeDone(d: Done): String =
        (listOf(d.path, d.date, d.start.toString(), d.end.toString()) + listOfNotNull(d.id.ifBlank { null })).joinToString(SEP)

    fun decodeDone(s: String): Done? = runCatching {
        val p = s.split(SEP)
        if (p.size !in 4..5 || p[0].isBlank() || TimeDates.parseYmd(p[1]) == null) null
        else Done(p[0], p[1], p[2].toInt(), p[3].toInt(), p.getOrNull(4).orEmpty()).takeIf { it.end > it.start }
    }.getOrNull()

    fun runs(list: List<String>): List<Run> = list.mapNotNull(::decodeRun)

    fun dones(list: List<String>): List<Done> = list.mapNotNull(::decodeDone)

    /** The run of [path] among [runs], or null. */
    fun find(runs: List<Run>, path: String): Run? = runs.firstOrNull { TimePaths.keyOf(it.path) == TimePaths.keyOf(path) }

    // ------------------------------------------------------------ Stopping and writing

    /**
     * What stopping [run] at calendar [date]/[minute] leaves: the entry to keep, or null when it is too short to keep
     * (under a minute, or under Shortest entry to keep, [min]), as a normal stop.
     */
    fun stop(run: Run, date: String, minute: Int, min: Int): Done? {
        val end = TimeDates.daysBetween(run.date, date) * TimeDates.DAY + minute
        val length = end - run.start
        if (length < 1 || MinEntry.drops(length, min)) return null
        return Done(run.path, run.date, run.start, end)
    }

    /**
     * Stopping [path] on the phone's lists in one step, so the app killed in between never loses the run: the
     * [runs] without it, the [dones] with its finished entry (given [id]) when long enough to keep, and that entry.
     * Nothing changes when [path] does not run.
     */
    fun stopIn(runs: List<String>, dones: List<String>, path: String, date: String, minute: Int, min: Int, id: String): Triple<List<String>, List<String>, Done?> {
        val r = find(runs(runs), path) ?: return Triple(runs, dones, null)
        val key = TimePaths.keyOf(r.path)
        val left = runs.filter { s -> decodeRun(s)?.let { TimePaths.keyOf(it.path) != key } ?: false }
        val d = stop(r, date, minute, min)?.copy(id = id)
        return Triple(left, if (d == null) dones else dones + encodeDone(d), d)
    }

    /** Minutes [run] has run at calendar [date]/[minute]. */
    fun minutes(run: Run, date: String, minute: Int): Int = maxOf(0, TimeDates.daysBetween(run.date, date) * TimeDates.DAY + minute - run.start)

    /**
     * True when [d] may go in the notes now: nothing runs in the log, or what runs started at or after it. (An open
     * entry that started before it would end where it starts.) [runDate]/[runStart]: the log's running entry.
     */
    fun writable(d: Done, runDate: String?, runStart: Int?): Boolean {
        if (runDate == null || runStart == null) return true
        return TimeDates.daysBetween(d.date, runDate) * TimeDates.DAY + runStart >= d.start
    }

    // ------------------------------------------------------------ Review

    /** Minutes of [days] on alongside paths: counted in full in the totals, shown on their own line in Review. */
    fun minutes(days: List<Day>, on: (String) -> Boolean = ::isOn): Int =
        days.sumOf { d -> d.entries.filter { on(it.shown) }.sumOf { it.min } }

    /** "1h 20m alongside" for Review, or null with none. */
    fun line(days: List<Day>, on: (String) -> Boolean = ::isOn): String? =
        minutes(days, on).takeIf { it > 0 }?.let { "${TimeDates.duration(it)} alongside other paths" }

    // ------------------------------------------------------------ Learned setup

    const val KIND = "alongside"
    const val WINDOW_DAYS = 21
    /** The same two paths must overlap at least this many times… */
    const val MIN_TIMES = 3
    /** …on at least this many separate days. */
    const val MIN_DAYS = 3

    /**
     * "Podcast overlapped Driving 4 times. Let it run alongside?" when the same two different paths claim the same
     * minutes [MIN_TIMES] times on [MIN_DAYS] days of the last [WINDOW_DAYS]. The one offered is the one that is
     * usually the shorter of the two (the podcast, not the drive). Null with too little evidence, when either already
     * runs alongside, an off-the-clock path is involved ([counts] false), or when declined.
     */
    fun evidence(days: List<Day>, s: TimeSettings, today: LocalDate, rows: Map<String, PathRow>, counts: (DayEntry) -> Boolean): SetupOffer? {
        val from = today.minusDays(WINDOW_DAYS.toLong())
        data class Pair2(var times: Int = 0, val days: HashSet<String> = HashSet(), var aMin: Int = 0, var bMin: Int = 0, var a: String = "", var b: String = "")
        val pairs = LinkedHashMap<String, Pair2>()
        for (d in days) {
            val date = runCatching { LocalDate.parse(d.date) }.getOrNull() ?: continue
            if (!date.isAfter(from) || date.isAfter(today) || !s.learnsFrom(date)) continue
            for (o in Overlaps.find(d, alongside = { false })) {
                if (o.samePath || !counts(o.a) || !counts(o.b)) continue
                if (isOn(o.a.shown, rows) || isOn(o.b.shown, rows)) continue
                val (x, y) = listOf(o.a, o.b).sortedBy { TimePaths.keyOf(it.shown) }
                val k = TimePaths.keyOf(x.shown) + "|" + TimePaths.keyOf(y.shown)
                val p = pairs.getOrPut(k) { Pair2(a = x.shown, b = y.shown) }
                p.times++; p.days += d.date; p.aMin += x.min; p.bMin += y.min
            }
        }
        val best = pairs.values.filter { it.times >= MIN_TIMES && it.days.size >= MIN_DAYS }.maxByOrNull { it.times } ?: return null
        val (path, other) = if (best.aMin <= best.bMin) best.a to best.b else best.b to best.a
        val id = "$KIND:${TimePaths.keyOf(path)}"
        if (s.hasDeclined(id)) return null
        val name = TimePaths.leafOf(path).ifEmpty { path }
        val with = TimePaths.leafOf(other).ifEmpty { other }
        return SetupOffer(id, KIND, "$name overlapped $with ${best.times} times. Let it run alongside?", path = path, target = other, days = best.days.size)
    }
}
