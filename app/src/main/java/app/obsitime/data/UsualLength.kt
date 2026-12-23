package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.TimePaths

/**
 * How long a path usually runs, learned from its own finished entries, so "Still Math?" asks when Math has
 * gone on longer than Math ever does, not after the same three hours for everything. A nap and a night's sleep
 * get different questions; a path with too little history falls back to the hours set in Notifications.
 * No Android in it.
 */
object UsualLength {
    /** Fewer finished entries than this and the path has no "usual" yet. */
    const val MIN_SAMPLES = 4

    /** Entries shorter than this are mis-taps and quick switches, not how long the thing takes. */
    const val MIN_MINUTES = 3

    /** Never ask sooner than this, however short the path usually is. */
    const val FLOOR = 30

    /** Never wait longer than this before asking, even for a long sleep. */
    const val CEILING = 16 * 60

    /**
     * [median] is the typical length; [long] the length nine in ten entries stay under. [samples] is how many
     * finished entries they come from.
     */
    data class Usual(val median: Int, val long: Int, val samples: Int)

    /**
     * The usual length of [path] (that exact path, not the ones under it) over [days]. Running entries and
     * entries under [MIN_MINUTES] do not count. Null with fewer than [MIN_SAMPLES] entries.
     */
    fun of(days: List<Day>, path: String): Usual? {
        val key = TimePaths.keyOf(path)
        if (key.isEmpty()) return null
        val seen = HashSet<String>()
        val lengths = ArrayList<Int>()
        for (d in days) for (e in d.entries) {
            if (e.running || e.min < MIN_MINUTES) continue
            if (TimePaths.keyOf(e.shown) != key) continue
            // The same entry can come in twice when two reads overlap; count it once.
            if (!seen.add(e.date + "|" + e.id)) continue
            lengths += e.min
        }
        if (lengths.size < MIN_SAMPLES) return null
        lengths.sort()
        return Usual(percentile(lengths, 0.5), percentile(lengths, 0.9), lengths.size)
    }

    /** The value at share [p] (0..1) of a sorted list, nearest rank. */
    fun percentile(sorted: List<Int>, p: Double): Int {
        if (sorted.isEmpty()) return 0
        val i = Math.ceil(p * sorted.size).toInt().coerceIn(1, sorted.size) - 1
        return sorted[i]
    }

    /**
     * Minutes after the start when Left running asks. With a usual length: once the run is past nearly every
     * past run (its [Usual.long] plus a quarter of an hour) and at least half again its typical length, kept
     * between [FLOOR] and [CEILING]. Without one: [hours] as set.
     */
    fun askAfter(u: Usual?, hours: Int): Int {
        if (u == null) return hours.coerceIn(1, 12) * 60
        val past = maxOf(u.long + 15, u.median * 3 / 2)
        return past.coerceIn(FLOOR, CEILING)
    }

    /**
     * The stop time to offer when the screen gives none: the start plus the usual length, in minutes after the
     * start. Null when that is not before now (nothing better than Stop now) or there is no usual.
     */
    fun usualEnd(u: Usual?, ranMinutes: Int): Int? {
        val m = u?.median ?: return null
        return m.takeIf { it in 1 until ranMinutes }
    }
}
