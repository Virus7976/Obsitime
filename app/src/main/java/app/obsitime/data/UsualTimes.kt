package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import java.time.DayOfWeek

/**
 * A time of day a path usually starts on this weekday: "Reading around 19:30 on Tuesdays". [hits] of the [seen]
 * days looked at had it start within [UsualTimes.WINDOW] minutes of [minute]. [pooled]: learned from every
 * weekday (or every weekend day) rather than this weekday alone.
 */
data class UsualSlot(val path: String, val minute: Int, val hits: Int, val seen: Int, val pooled: Boolean = false)

/**
 * "Usually Reading now. Start?" without any AI: what you start at about this time, learned from your own days.
 * No Android in it.
 *
 * - Same weekday first: the last [WEEKS] of this weekday that had anything tracked. A path counts when it started
 *   within [WINDOW] minutes of one time on at least 3 of them and on 60% or more.
 * - Then the weekday pool (Mon to Fri together, or Sat and Sun together) over the last three weeks, at 70% or more,
 *   for habits that are daily rather than weekly.
 * - A path can be usual twice a day (reading at 7:00 and at 21:30). A resume (the same path started again within
 *   ten minutes of it ending) is one start, not two. One-minute taps do not count.
 * - Archived paths and the paths turned off ([off], by [TimePaths.keyOf]) are never offered.
 */
object UsualTimes {
    /** Minutes either side of a usual time that still count as "at that time". */
    const val WINDOW = 25
    const val WEEKS = 6
    private const val POOL_DAYS = 21
    private const val MIN_HITS = 3

    fun learn(days: List<Day>, date: String, rows: Map<String, PathRow> = emptyMap(), off: Set<String> = emptySet()): List<UsualSlot> {
        val wd = TimeDates.parseYmd(date)?.dayOfWeek ?: return emptyList()
        val past = days.filter { it.date < date && TimeDates.daysBetween(it.date, date) <= WEEKS * 7 && it.total > 0 }
        val same = past.filter { TimeDates.parseYmd(it.date)?.dayOfWeek == wd }
        val weekend = wd == DayOfWeek.SATURDAY || wd == DayOfWeek.SUNDAY
        val pool = past.filter { d ->
            TimeDates.daysBetween(d.date, date) <= POOL_DAYS &&
                TimeDates.parseYmd(d.date)?.dayOfWeek.let { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY } == weekend
        }
        val skip = off + rows.filterValues { it.archived }.keys
        val out = ArrayList<UsualSlot>()
        out += slots(same, skip, 0.6, pooled = false, minSeen = 3)
        // The pool adds habits the weekday alone cannot show yet; never a second copy of a time already found.
        for (p in slots(pool, skip, 0.7, pooled = true, minSeen = 5)) {
            if (out.none { TimePaths.keyOf(it.path) == TimePaths.keyOf(p.path) && TimeOfDay.distance(it.minute, p.minute) <= WINDOW * 2 }) out += p
        }
        return out.sortedBy { it.minute }
    }

    /** Each day's starts per path key, resumes and taps left out. */
    internal fun starts(d: Day): Map<String, List<Int>> {
        val by = LinkedHashMap<String, MutableList<Int>>()
        val lastEnd = HashMap<String, Int>()
        val shown = HashMap<String, String>()
        for (e in d.entries.sortedBy { it.start }) {
            val k = TimePaths.keyOf(e.shown)
            if (k.isEmpty()) continue
            shown.putIfAbsent(k, e.shown)
            val prev = lastEnd[k]
            lastEnd[k] = e.until
            if (!e.running && e.min < 2) continue
            if (prev != null && e.start - prev in 0..10) continue
            by.getOrPut(k) { ArrayList() } += e.start
        }
        return by
    }

    private fun slots(days: List<Day>, skip: Set<String>, share: Double, pooled: Boolean, minSeen: Int): List<UsualSlot> {
        val seen = days.size
        if (seen < minSeen) return emptyList()
        val need = maxOf(MIN_HITS, Math.ceil(share * seen).toInt())
        // Per path: (day index, start) for every start.
        val per = LinkedHashMap<String, MutableList<Pair<Int, Int>>>()
        val names = HashMap<String, String>()
        days.forEachIndexed { i, d ->
            d.entries.forEach { e -> names.putIfAbsent(TimePaths.keyOf(e.shown), e.shown) }
            starts(d).forEach { (k, list) -> if (k !in skip) list.forEach { per.getOrPut(k) { ArrayList() } += i to it } }
        }
        val out = ArrayList<UsualSlot>()
        for ((k, all) in per) {
            val left = all.toMutableList()
            while (left.isNotEmpty()) {
                // The start with the most days near it, then the middle of those starts.
                val best = left.maxByOrNull { s -> left.filter { TimeOfDay.distance(it.second, s.second) <= WINDOW }.map { it.first }.distinct().size } ?: break
                val near = left.filter { TimeOfDay.distance(it.second, best.second) <= WINDOW }
                val hits = near.map { it.first }.distinct().size
                if (hits < need) break
                val mid = TimeOfDay.median(near.map { it.second })
                out += UsualSlot(names[k] ?: k, mid, hits, seen, pooled)
                left.removeAll(near.toSet())
            }
        }
        return out
    }

    /**
     * The slot to offer at [minute] today, if any: within [WINDOW] of it, not what runs, not already done today
     * near that time, not asked about already today ([asked] holds [askKey]s).
     */
    fun due(slots: List<UsualSlot>, minute: Int, today: Day?, running: String?, asked: Set<String>): UsualSlot? {
        val runKey = running?.let { TimePaths.keyOf(it) }
        return slots.filter { s ->
            val k = TimePaths.keyOf(s.path)
            k != runKey && askKey(s) !in asked && minute - s.minute in -5..WINDOW &&
                today?.entries?.none { TimePaths.keyOf(it.shown) == k && it.start >= s.minute - 60 && it.start <= minute } != false
        }.maxByOrNull { it.hits.toDouble() / it.seen }
    }

    /** The next usual time after [minute] today, for the alarm. Null when none is left today. */
    fun nextAt(slots: List<UsualSlot>, minute: Int, asked: Set<String>): Int? =
        slots.filter { askKey(it) !in asked && it.minute > minute }.minOfOrNull { it.minute }

    /**
     * When to look again at [pending], a slot due now that could not be offered yet: at [settleAt] (the minute the
     * running entry has run half an hour) when given, else [laterMin] minutes on (Do Not Disturb, awake hours), but
     * never past the end of the slot's window. Null when the window closes before then.
     */
    fun retryAt(pending: UsualSlot, minute: Int, settleAt: Int?, laterMin: Int = 10): Int? {
        val want = settleAt ?: (minute + laterMin)
        val at = minOf(want, pending.minute + WINDOW)
        return at.takeIf { it > minute }
    }

    fun askKey(s: UsualSlot): String = TimePaths.keyOf(s.path) + "@" + s.minute / 30

    /** "On 5 of the last 6 Tuesdays, around 19:30." / "Most weekdays, around 7:00." */
    fun why(s: UsualSlot, date: String): String {
        val wd = TimeDates.parseYmd(date)?.dayOfWeek
        if (Plan.isPlanned(s)) return "Planned at ${TimeDates.hhmm(s.minute)}"
        val at = "around ${TimeDates.hhmm(s.minute)}"
        if (s.pooled) return (if (wd == DayOfWeek.SATURDAY || wd == DayOfWeek.SUNDAY) "Most weekends, " else "Most weekdays, ") + at
        val name = wd?.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()) ?: "days"
        return "On ${s.hits} of the last ${s.seen} ${name}s, $at"
    }
}

/** Minutes of the day on a clock face: 23:50 and 00:10 are 20 minutes apart. */
object TimeOfDay {
    fun distance(a: Int, b: Int): Int {
        val d = Math.floorMod(a - b, TimeDates.DAY)
        return minOf(d, TimeDates.DAY - d)
    }

    /** The middle of a few times that sit close together, safe across midnight. */
    fun median(list: List<Int>): Int {
        if (list.isEmpty()) return 0
        val pivot = list.first()
        val rel = list.map { pivot + signed(it - pivot) }.sorted()
        return Math.floorMod(rel[rel.size / 2], TimeDates.DAY)
    }

    private fun signed(d: Int): Int {
        val m = Math.floorMod(d, TimeDates.DAY)
        return if (m > TimeDates.DAY / 2) m - TimeDates.DAY else m
    }
}
