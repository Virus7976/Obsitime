package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths

/**
 * One-tap guesses for the time log, with no AI: what you usually start about now, and what usually comes after
 * the task that runs. Both stay quiet unless your own days back them up. No Android in it.
 */
object SmartPick {
    /** "Straight after": a start within this many minutes of the end of the one before. */
    const val FOLLOWS = 30

    /** Times a path must have followed another before it is offered as what comes next. */
    const val MIN_FOLLOWS = 3

    /**
     * The usual task for [minute] today, from [slots] (see [UsualTimes.learn]): one whose usual time is within
     * [UsualTimes.WINDOW] minutes of now, that does not run now ([running]) and was not started near that time
     * today already. The most reliable slot wins; null when none fits.
     */
    fun usualNow(slots: List<UsualSlot>, minute: Int, today: Day?, running: String? = null): String? {
        val runKey = running?.let { TimePaths.keyOf(it) }
        return slots.asSequence()
            .filter { TimeOfDay.distance(it.minute, minute) <= UsualTimes.WINDOW }
            .filter { TimePaths.keyOf(it.path) != runKey }
            .filter { slot ->
                val k = TimePaths.keyOf(slot.path)
                today?.entries.orEmpty().none { e -> TimePaths.keyOf(e.shown) == k && TimeOfDay.distance(e.start, slot.minute) <= UsualTimes.WINDOW * 2 }
            }
            .maxByOrNull { if (it.seen == 0) 0.0 else it.hits.toDouble() / it.seen }
            ?.path
    }

    /**
     * What usually comes straight after [path] in [days]: the path started within [FOLLOWS] minutes of a [path]
     * entry ending, at least [MIN_FOLLOWS] times and on at least half of the times anything followed. A break
     * and back to the same path does not count. Archived paths are never offered. Null when nothing is clear.
     */
    fun follower(days: List<Day>, path: String, rows: Map<String, PathRow> = emptyMap()): String? {
        val key = TimePaths.keyOf(path)
        if (key.isEmpty()) return null
        val counts = LinkedHashMap<String, Int>()
        val shown = HashMap<String, String>()
        var followed = 0
        for (d in days) {
            val sorted = d.entries.sortedBy { it.start }
            for (i in 1 until sorted.size) {
                val prev = sorted[i - 1]
                val e = sorted[i]
                if (TimePaths.keyOf(prev.shown) != key || prev.running) continue
                if (e.start - prev.until !in 0..FOLLOWS) continue
                val k = TimePaths.keyOf(e.shown)
                if (k.isEmpty() || k == key) continue
                followed++
                if (rows[k]?.archived == true) continue
                counts[k] = (counts[k] ?: 0) + 1
                shown.putIfAbsent(k, e.shown)
            }
        }
        val best = counts.maxByOrNull { it.value } ?: return null
        if (best.value < MIN_FOLLOWS || best.value * 2 < followed) return null
        return shown[best.key]
    }
}
