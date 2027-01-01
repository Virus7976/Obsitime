package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths

/**
 * Two entries of one day that claim the same minutes: [from]..[to] (minutes of the day, past 1440 after
 * midnight). Mostly from two phones, or a phone and the desktop, tracking at once and syncing later; sometimes
 * from an import. Both count in the day's total until one gives way.
 */
data class Overlap(val a: DayEntry, val b: DayEntry, val from: Int, val to: Int) {
    val minutes: Int get() = to - from

    /** The same path on both: almost always one stretch tracked twice, so Join is the fix. */
    val samePath: Boolean get() = TimePaths.keyOf(a.shown) == TimePaths.keyOf(b.shown)
}

/** Finds overlapping entries and works out the fixes, with no Android in it. */
object Overlaps {
    /** A shared minute or two is a hand-typed end a little late, not worth asking about. */
    const val MIN_MINUTES = 2

    /**
     * Every pair of the day's own entries (not the ones spilling in from the night before) that share at least
     * [min] minutes, earliest first. [nowMin] lets a running entry count up to now. Minutes are from the day's
     * midnight: with Day starts at, the day's small hours are in the next date's note and sit past 1440 here.
     * Two different paths where one runs alongside ([alongside], the path table's Alongside) are meant to overlap,
     * so they are not listed; the same path twice still is.
     */
    fun find(day: Day, min: Int = MIN_MINUTES, nowMin: Int? = null, alongside: (String) -> Boolean = Alongside::isOn): List<Overlap> {
        fun off(e: DayEntry) = TimeDates.daysBetween(day.date, e.date) * TimeDates.DAY
        fun start(e: DayEntry) = e.start + off(e)
        fun until(e: DayEntry) = (if (e.running && nowMin != null) maxOf(e.until, nowMin - off(e)) else e.until) + off(e)
        val es = day.entries.filter { until(it) > start(it) }.sortedWith(compareBy<DayEntry> { start(it) }.thenBy { it.id })
        val out = ArrayList<Overlap>()
        for (i in es.indices) for (j in i + 1 until es.size) {
            val a = es[i]; val b = es[j]
            if (start(b) >= until(a)) break
            val from = maxOf(start(a), start(b))
            val to = minOf(until(a), until(b))
            if (to - from < min) continue
            val o = Overlap(a, b, from, to)
            if (!o.samePath && (alongside(a.shown) || alongside(b.shown))) continue
            out += o
        }
        return out
    }

    /** The minutes counted twice in a day: what the overlaps add to its total. */
    fun doubled(list: List<Overlap>): Int = list.sumOf { it.minutes }

    /**
     * What keeping [keep] whole does to [other]: the same trims the entry sheet shows when new times overlap
     * (ends earlier, starts later, goes, or is cut round it).
     */
    fun keep(keep: DayEntry, other: DayEntry): List<Trim> =
        EntryMath.overlaps(listOf(other), keep.id, keep.start, keep.until).filter { it.other.id == other.id }

    /**
     * The joined stretch of two overlapping entries: the earlier start, and the later end (null while either
     * runs). [first] and [second] by start; [keep] stays (its id and line), [drop] goes. [blocker]: another entry
     * that starts inside the stretch, so the join is refused.
     */
    data class Joined(
        val first: DayEntry,
        val second: DayEntry,
        val start: Int,
        val end: Int?,
        val rating: Int?,
        val note: String,
        val keep: DayEntry = first,
        val drop: DayEntry = second,
        val blocker: DayEntry? = null,
    )

    /**
     * Two entries as one, from the earlier start to the later end. The running one stays when one runs: it takes
     * the earlier start and keeps running (made the other way round, the earlier entry would run from its start,
     * a later entry in between would close it there, and the timer would stop). Else the earlier stays (it keeps
     * its id, so links to it still work). Notes are both kept, once each; a rating on either is kept, the first
     * one's when both have one. [day]: the day's entries, to find a [Joined.blocker]. (joinOf in overlaps.ts)
     */
    fun join(a: DayEntry, b: DayEntry, day: List<DayEntry> = emptyList()): Joined {
        val (first, second) = if (a.start <= b.start) a to b else b to a
        val running = if (second.running) second else if (first.running) first else null
        val keep = running ?: first
        val drop = if (keep === first) second else first
        val end = if (running != null) null else maxOf(first.until, second.until)
        val to = maxOf(first.until, second.until)
        val blocker = day.filter { it.id != a.id && it.id != b.id && it.date == first.date && it.start > first.start && it.start < to }.minByOrNull { it.start }
        val note = listOf(first.note.trim(), second.note.trim()).filter { it.isNotEmpty() }.distinct().joinToString(" ")
        return Joined(first, second, first.start, end, first.rating ?: second.rating, note, keep, drop, blocker)
    }

    /** Why a join is refused, or null: "Not joined: Lunch starts at 12:10, inside that stretch". */
    fun refusal(j: Joined): String? = j.blocker?.let { "Not joined: ${name(it)} starts at ${Hm.of(it.start)}, inside that stretch" }

    /** "School and Reading, 9:00 to 9:40" for a row. */
    fun words(o: Overlap): String {
        val a = name(o.a)
        val b = name(o.b)
        val who = if (o.samePath) "$a twice" else "$a and $b"
        return "$who, ${Hm.of(o.from)} to ${Hm.of(o.to)}"
    }

    /** Where each one came from, when the devices differ: "This phone and Desk". Null when it says nothing. */
    fun devices(o: Overlap): String? {
        val a = o.a.device.trim()
        val b = o.b.device.trim()
        if (a.isEmpty() || b.isEmpty() || a.equals(b, ignoreCase = true)) return null
        return "$a and $b"
    }

    fun name(e: DayEntry): String = TimePaths.leafOf(e.shown).ifEmpty { e.shown }
}
