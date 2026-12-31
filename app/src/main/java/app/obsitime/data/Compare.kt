package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths

/** One path's minutes now and in the range compared with. */
data class Change(val path: String, val now: Int, val before: Int) {
    val delta: Int get() = now - before
}

/**
 * A range against the one before it, fairly: a week still running is compared with last week up to the same
 * weekday and minute, today with yesterday up to this time of day. [now] and [before] are the two totals;
 * [changes] the paths that moved most.
 */
data class Comparison(val prior: Range, val now: Int, val before: Int, val partial: Boolean, val changes: List<Change>) {
    val delta: Int get() = now - before
}

/** Review's "than last week", with no Android in it. */
object Compare {
    private const val DAY = TimeDates.DAY

    /** Smaller moves than this are "about the same", and a path needs this much change to be listed. */
    const val SAME_MINUTES = 15
    const val CHANGE_MINUTES = 30

    /** Where the range before [r] stops being counted: a date and a minute of it. Null when all of it counts. */
    data class Cut(val date: String, val minute: Int)

    /**
     * The range to compare [r] with and where to stop counting in it. A range that is over compares with the
     * whole one before. One that runs through [today] compares with the same number of days, and on its last day
     * only up to [nowMin], so Wednesday noon is held against last Wednesday noon, not all of last week.
     */
    fun prior(r: Range, today: String, nowMin: Int): Pair<Range, Cut?> {
        val prev = Ranges.step(r, -1)
        if (r.to < today || r.from > today) return prev to null
        val ran = TimeDates.daysBetween(r.from, today)
        val cutDate = TimeDates.addDays(prev.from, ran)
        if (cutDate > prev.to) return prev to null
        return Range(prev.kind, prev.from, cutDate) to Cut(cutDate, nowMin.coerceIn(0, DAY))
    }

    /**
     * Minutes per exact path over [days] (key to display name and minutes). On the [cut] day an entry counts
     * only up to the cut minute; days after it do not count.
     */
    fun byPath(days: List<Day>, cut: Cut? = null): Map<String, Pair<String, Int>> {
        val out = LinkedHashMap<String, Pair<String, Int>>()
        for (d in days) {
            if (cut != null && d.date > cut.date) continue
            for (e in d.entries) {
                if (OffClock.current.isOff(e)) continue
                val m = if (cut != null && d.date == cut.date) (minOf(e.until, cut.minute) - e.start).coerceAtLeast(0) else e.min
                if (m <= 0) continue
                val k = TimePaths.keyOf(e.shown)
                val was = out[k]
                out[k] = (was?.first ?: e.shown) to ((was?.second ?: 0) + m)
            }
        }
        return out
    }

    /** The whole comparison. [current] are the days of [r] so far, [before] the days of the prior range. */
    fun compare(r: Range, current: List<Day>, before: List<Day>, today: String, nowMin: Int): Comparison {
        val (prior, cut) = prior(r, today, nowMin)
        val now = byPath(current)
        val was = byPath(before.filter { it.date >= prior.from && it.date <= prior.to }, cut)
        val keys = LinkedHashSet<String>().apply { addAll(now.keys); addAll(was.keys) }
        val changes = keys.map { k ->
            Change((now[k] ?: was[k])!!.first, now[k]?.second ?: 0, was[k]?.second ?: 0)
        }.filter { Math.abs(it.delta) >= CHANGE_MINUTES }
            .sortedWith(compareByDescending<Change> { Math.abs(it.delta) }.thenBy { it.path.lowercase() })
        return Comparison(prior, now.values.sumOf { it.second }, was.values.sumOf { it.second }, cut != null, changes)
    }

    /** "last week", "yesterday", "last month", "the 14 days before". */
    fun priorName(r: Range, today: String): String = when (r.kind) {
        "day" -> if (r.from == today) "yesterday" else "the day before"
        "week" -> if (r.to >= today) "last week" else "the week before"
        "month" -> if (r.to >= today) "last month" else "the month before"
        "year" -> if (r.to >= today) "last year" else "the year before"
        else -> "the ${Ranges.length(r)} days before"
    }

    /**
     * The line under the total: "1h 20m more than last week by now", "40m less than yesterday at this time",
     * "About the same as last week". Null when the range before has nothing tracked (nothing to say).
     */
    fun words(c: Comparison, r: Range, today: String): String? {
        if (c.before <= 0) return null
        val name = priorName(r, today)
        val tail = if (!c.partial) "" else if (r.kind == "day") " at this time" else " by now"
        val d = c.delta
        if (Math.abs(d) < maxOf(SAME_MINUTES, c.before / 20)) return "About the same as $name$tail"
        return TimeDates.duration(Math.abs(d)) + (if (d > 0) " more than " else " less than ") + name + tail
    }

    /** Minutes of [path] and everything under it, from a [byPath] map. */
    fun under(by: Map<String, Pair<String, Int>>, path: String): Int {
        val k = TimePaths.keyOf(path)
        if (k.isEmpty()) return by.values.sumOf { it.second }
        return by.entries.sumOf { (key, v) -> if (key == k || key.startsWith("$k/")) v.second else 0 }
    }

    /** Minutes per exact path in the range before [r], cut fairly as [compare] does. */
    fun priorByPath(r: Range, before: List<Day>, today: String, nowMin: Int): Map<String, Pair<String, Int>> {
        val (prior, cut) = prior(r, today, nowMin)
        return byPath(before.filter { it.date >= prior.from && it.date <= prior.to }, cut)
    }

    /** A path row's second line against the range before: "+2h vs last week". Null for a move under [SAME_MINUTES]. */
    fun pathWords(now: Int, before: Int, r: Range, today: String): String? {
        val d = now - before
        if (Math.abs(d) < SAME_MINUTES) return null
        return signed(d) + " vs " + priorName(r, today)
    }

    /** "+2h 10m", "-40m" for a change's value. */
    fun signed(delta: Int): String = (if (delta >= 0) "+" else "-") + TimeDates.duration(Math.abs(delta))
}
