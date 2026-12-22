package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates

/**
 * One stretch of a day's strip: an entry ([entry] set) or an untracked gap ([entry] null), in minutes of that
 * day, 0 to 1440. [spill] marks an entry that began the day before (a night's sleep); [continues] one that runs
 * on past midnight.
 */
data class Seg(
    val start: Int,
    val end: Int,
    val entry: DayEntry?,
    val spill: Boolean = false,
    val continues: Boolean = false,
) {
    val minutes: Int get() = end - start
}

/**
 * The 24-hour strip under a day in the time log, and the large one of the day view: where each entry sits in
 * the day, with no Android in it so it can be tested.
 */
object DayStrip {
    const val DAY = TimeDates.DAY

    /**
     * The day's stretches, in time order. Entries are cut at midnight; the part before midnight shows on its own
     * day, the part after on the next (from [Day.spill]). A running entry on this day reaches [nowMin] when given,
     * so the strip grows while you look. Gaps come from [Day.gaps] when [gaps] is true.
     */
    fun segments(day: Day, nowMin: Int? = null, gaps: Boolean = false): List<Seg> {
        val out = ArrayList<Seg>()
        for (e in day.spill) {
            val off = TimeDates.daysBetween(e.date, day.date) * DAY
            val end = minOf(DAY, untilOf(e, nowMin, off) - off)
            if (end > 0) out += Seg(0, end, e, spill = true, continues = e.until - off > DAY)
        }
        for (e in day.entries) {
            val s = e.start.coerceIn(0, DAY)
            val until = untilOf(e, nowMin, 0)
            val end = minOf(DAY, until)
            if (end > s || e.running) out += Seg(s, maxOf(s, end), e, continues = until > DAY)
        }
        if (gaps) for (g in day.gaps) {
            val s = g.start.coerceIn(0, DAY)
            val t = g.end.coerceIn(0, DAY)
            if (t > s) out += Seg(s, t, null)
        }
        return out.sortedWith(compareBy<Seg> { it.start }.thenBy { if (it.entry == null) 1 else 0 })
    }

    /** A running entry's end: now (given in minutes of the entry's own day after [off]), else its counted end. */
    private fun untilOf(e: DayEntry, nowMin: Int?, off: Int): Int =
        if (e.running && nowMin != null) maxOf(e.until, nowMin + off) else e.until

    /** A line between two entries that touch: [left] ends at [minute] exactly where [right] starts. */
    data class Join(val left: DayEntry, val right: DayEntry, val minute: Int)

    /**
     * The lines that can be dragged: where an ended entry of this day meets the next one at the same minute.
     * A running entry can be on the right (its start moves), never on the left.
     */
    fun joins(segs: List<Seg>): List<Join> {
        val es = segs.filter { it.entry != null && !it.spill }.sortedBy { it.start }
        val out = ArrayList<Join>()
        for (i in 0 until es.size - 1) {
            val a = es[i]; val b = es[i + 1]
            val l = a.entry!!; val r = b.entry!!
            if (l.running || l.date != r.date) continue
            if (l.until == r.start && a.end == b.start) out += Join(l, r, r.start)
        }
        return out
    }

    /** A dragged line's minute: on 5 minutes, and at least 1 minute inside each of the two entries. */
    fun snap(j: Join, minute: Int): Int {
        val lo = j.left.start + 1
        val hi = j.right.until - 1
        val five = Math.round(minute / 5f) * 5
        return five.coerceIn(lo, maxOf(lo, hi))
    }

    /** The segments as they look while a line is dragged to [minute]. */
    fun moved(segs: List<Seg>, j: Join, minute: Int): List<Seg> = segs.map { s ->
        when (s.entry?.id) {
            j.left.id -> if (s.entry.date == j.left.date) s.copy(end = minute) else s
            j.right.id -> if (s.entry.date == j.right.date) s.copy(start = minute) else s
            else -> s
        }
    }

    /** Where [minute] sits on a strip [width] wide, 0..width. */
    fun x(minute: Int, width: Float): Float = width * minute.coerceIn(0, DAY) / DAY

    /**
     * The stretch under a tap at [minute]. Entries win over gaps; a tap within [slop] minutes of a very short
     * entry still finds it, so a two-minute entry can be hit with a finger. Null when nothing is near.
     */
    fun hit(segs: List<Seg>, minute: Int, slop: Int = 0): Seg? {
        segs.lastOrNull { it.entry != null && minute >= it.start && minute < maxOf(it.end, it.start + 1) }?.let { return it }
        segs.firstOrNull { it.entry == null && minute >= it.start && minute < it.end }?.let { return it }
        if (slop <= 0) return null
        return segs.filter { it.entry != null }.minByOrNull { distance(it, minute) }?.takeIf { distance(it, minute) <= slop }
    }

    private fun distance(s: Seg, m: Int): Int = when {
        m < s.start -> s.start - m
        m >= s.end -> m - s.end + 1
        else -> 0
    }

    /** What TalkBack reads for a stretch: "School, Math, 9:00 to 10:30, Good" or "Untracked, 14:10 to 14:50". */
    fun spoken(s: Seg, rating: (Int?) -> String?): String {
        val e = s.entry ?: return "Untracked, ${TimeDates.hhmm(s.start)} to ${TimeDates.hhmm(s.end)}"
        val path = app.obsi.core.time.TimePaths.segments(e.shown).joinToString(", ")
        val end = if (e.running) "now" else TimeDates.hhmm(s.end)
        return listOfNotNull(path, "${TimeDates.hhmm(s.start)} to $end", rating(e.rating)).joinToString(", ")
    }
}
