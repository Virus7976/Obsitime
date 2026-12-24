package app.obsitime.data

import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates

/** What saving new times does to another entry it overlaps. Minutes are of the entry's own day. */
sealed class Trim {
    abstract val other: DayEntry

    /** The other one ends earlier, at [end]. */
    data class End(override val other: DayEntry, val end: Int) : Trim()

    /** The other one starts later, at [start]. */
    data class Start(override val other: DayEntry, val start: Int) : Trim()

    /** The other one is covered whole and goes (Undo puts it back). */
    data class Remove(override val other: DayEntry) : Trim()

    /** The new times sit inside the other one: it keeps up to [cutFrom], and a copy runs again from [cutTo]. */
    data class Cut(override val other: DayEntry, val cutFrom: Int, val cutTo: Int) : Trim()
}

/** The times arithmetic of the entry sheet, with no Android in it. */
object EntryMath {
    const val DAY = TimeDates.DAY

    /**
     * The end to save for an end of day [clock] (0..1439): the same day when it is after [start], else the next
     * day ("+1"). [nextDay] forces the next day, for a stretch over 24 hours' worth of wheel turns.
     */
    fun endFrom(start: Int, clock: Int, nextDay: Boolean = false): Int {
        val c = Math.floorMod(clock, DAY)
        return if (nextDay || c <= Math.floorMod(start, DAY)) c + DAY else c
    }

    /** True when an end of [end] minutes reads "+1 day". */
    fun isNextDay(end: Int): Boolean = end >= DAY

    /**
     * Where to split an entry that runs [start]..[until] for a time of day [clock]: the minute of its own day,
     * after midnight when needed. Null when the time is not strictly inside the entry.
     */
    fun splitAt(start: Int, until: Int, clock: Int): Int? {
        val c = Math.floorMod(clock, DAY)
        return listOf(c, c + DAY).firstOrNull { it in (start + 1) until until }
    }

    /** The middle of an entry, rounded to 5 minutes, as the first time the split wheel shows. */
    fun middle(start: Int, until: Int): Int = ((start + until) / 2 / 5) * 5

    /**
     * What saving [start]..[end] for the entry [selfId] (null for a new one) would do to the other entries of the
     * same day. Nothing is changed silently: the sheet shows [words] for each before you save.
     */
    fun overlaps(others: List<DayEntry>, selfId: String?, start: Int, end: Int): List<Trim> {
        if (end <= start) return emptyList()
        val out = ArrayList<Trim>()
        for (o in others) {
            if (o.id == selfId) continue
            val oEnd = o.until
            if (oEnd <= start || o.start >= end) continue
            out += when {
                o.start >= start && oEnd <= end && !o.running -> Trim.Remove(o)
                o.start < start && oEnd <= end -> Trim.End(o, start)
                o.start >= start -> Trim.Start(o, end)
                o.running -> Trim.End(o, start)
                else -> Trim.Cut(o, start, end)
            }
        }
        return out
    }

    /** One plain line per trim: "Reading ends at 14:10", "Reading 14:00–14:20 goes". */
    fun words(t: Trim): String {
        val o = t.other
        val name = app.obsi.core.time.TimePaths.leafOf(o.shown).ifEmpty { o.shown }
        return when (t) {
            is Trim.End -> "$name ends at ${TimeDates.hhmm(t.end)}"
            is Trim.Start -> "$name starts at ${TimeDates.hhmm(t.start)}"
            is Trim.Remove -> "$name ${TimeDates.hhmm(o.start)}–${TimeDates.hhmm(o.until)} goes"
            is Trim.Cut -> "$name is cut in two around it"
        }
    }

    /** "Under a minute": a stop this short is not kept unless you say Keep. */
    fun keptEnd(start: Int): Int = start + 1

    /** The farthest a one-tap snap reaches, in minutes: past that it is a different stretch of the day. */
    const val SNAP_REACH = 120

    /**
     * Where one tap moves the entry's times to meet its neighbours: [from] is the end of the entry before it,
     * [to] the start of the one after. Each is null when it is already there, too far away (over [SNAP_REACH]),
     * or would leave the entry with no time. [end] null: a running entry, so no [to].
     */
    data class Snaps(val from: Int?, val to: Int?)

    fun snaps(others: List<DayEntry>, selfId: String?, start: Int, end: Int?): Snaps {
        val rest = others.filter { it.id != selfId }
        val before = rest.filter { it.start < start && !it.running }.maxByOrNull { it.start }
        val after = rest.filter { it.start > start }.minByOrNull { it.start }
        val from = before?.until?.takeIf { it != start && Math.abs(it - start) <= SNAP_REACH && (end == null || it < end) }
        val to = if (end == null) null else after?.start?.takeIf { it != end && Math.abs(it - end) <= SNAP_REACH && it > start }
        return Snaps(from, to)
    }
}
