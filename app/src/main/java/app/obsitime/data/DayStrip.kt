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
    fun segments(day: Day, nowMin: Int? = null, gaps: Boolean = false, from: Int = DayStart.current): List<Seg> {
        // The day's window: midnight to midnight, or from the day start (Day starts at) to the same time next day.
        // Minutes are counted from the day's own midnight, so an entry of the next calendar date sits past 1440.
        val lo = from
        val hi = from + DAY
        val out = ArrayList<Seg>()
        for (e in day.spill) {
            val off = TimeDates.daysBetween(day.date, e.date) * DAY
            val end = minOf(hi, untilOf(e, nowMin, -off) + off)
            if (end > lo) out += Seg(lo, end, e, spill = true, continues = e.until + off > hi)
        }
        for (e in day.entries) {
            val off = TimeDates.daysBetween(day.date, e.date) * DAY
            val s = (e.start + off).coerceIn(lo, hi)
            val until = untilOf(e, nowMin, -off) + off
            val end = minOf(hi, until)
            if (end > s || e.running) out += Seg(s, maxOf(s, end), e, continues = until > hi)
        }
        if (gaps) for (g in day.gaps) {
            val s = g.start.coerceIn(lo, hi)
            val t = g.end.coerceIn(lo, hi)
            if (t > s) out += Seg(s, t, null)
        }
        return out.sortedWith(compareBy<Seg> { it.start }.thenBy { if (it.entry == null) 1 else 0 })
    }

    /** A running entry's end: now (given in minutes of the entry's own day after [off]), else its counted end. */
    private fun untilOf(e: DayEntry, nowMin: Int?, off: Int): Int =
        if (e.running && nowMin != null) maxOf(e.until, nowMin + off) else e.until

    /** A line between two entries that touch: [left] ends at [minute] exactly where [right] starts. */
    data class Join(val left: DayEntry, val right: DayEntry, val minute: Int, val off: Int = 0) {
        /** [minute] on the strip: an entry of the next calendar date sits [off] (1440) further on. */
        val at: Int get() = minute + off
    }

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
            if (l.until == r.start && a.end == b.start) out += Join(l, r, r.start, b.start - r.start)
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
            j.left.id -> if (s.entry.date == j.left.date) s.copy(end = minute + j.off) else s
            j.right.id -> if (s.entry.date == j.right.date) s.copy(start = minute + j.off) else s
            else -> s
        }
    }

    /** Where [minute] sits on a strip [width] wide, 0..width. */
    fun x(minute: Int, width: Float, from: Int = DayStart.current): Float = width * (minute - from).coerceIn(0, DAY) / DAY

    /** The minute (of the day's window from [from]) at [x] on a strip [width] wide. */
    fun minuteAt(x: Float, width: Float, from: Int = DayStart.current): Int = from + (x / width * DAY).toInt()

    /** The hour labels under a strip: "00 06 12 18 24", or from the day start ("04 10 16 22 04"). */
    fun labels(from: Int = DayStart.current): List<String> =
        (0..4).map { i -> (((from / 60) + i * 6) % 24).let { h -> if (from == 0 && i == 4) "24" else h.toString().padStart(2, '0') } }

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
        val e = s.entry ?: return "Untracked, ${Hm.of(s.start)} to ${Hm.of(s.end)}"
        val path = app.obsi.core.time.TimePaths.segments(e.shown).joinToString(", ")
        val end = if (e.running) "now" else Hm.of(s.end)
        return listOfNotNull(path, "${Hm.of(s.start)} to $end", rating(e.rating)).joinToString(", ")
    }
}
