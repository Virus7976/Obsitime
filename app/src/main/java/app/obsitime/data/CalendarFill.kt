package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.Now
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import java.time.ZoneId

/** One calendar event as read from the phone's calendar (read only). Times are real moments, in ms. */
data class CalEvent(val id: Long, val title: String, val startMs: Long, val endMs: Long, val allDay: Boolean = false, val calendar: Long = 0L)

/** A stretch of a day to fill from an event: [path] is null until you say which path that title means. */
data class CalFill(val date: String, val start: Int, val end: Int, val title: String, val eventId: Long, val path: String?) {
    val minutes: Int get() = end - start
}

/**
 * Filling untracked time from calendar events. No Android in it.
 *
 * - Only time nothing covers is filled: an event over a tracked stretch fills just the free parts round it, so a
 *   fill never overlaps an entry. Two events at once fill one after the other, never on top of each other.
 * - All-day events are left out (they say nothing about the hours), and so is anything after now.
 * - An event over midnight is two pieces, one per day, at the wall-clock times of the phone's zone.
 * - Bits under [MIN] minutes are left out: a 2-minute sliver between entries is not a meeting.
 * - Which path a title means is remembered per title ([titleKey]); a new title is guessed from your paths when
 *   one is named in it, else left for you to pick.
 */
object CalendarFill {
    const val MIN = 5

    fun titleKey(title: String): String = title.trim().lowercase().replace(Regex("""\s+"""), " ")

    /** The event as (date, start, end) wall-clock pieces, one per day it touches. */
    fun pieces(ev: CalEvent, zone: ZoneId): List<Triple<String, Int, Int>> {
        if (ev.allDay || ev.endMs <= ev.startMs) return emptyList()
        val (d0, m0) = WallClock.pointOf(ev.startMs, zone)
        val (d1, m1) = WallClock.pointOf(ev.endMs, zone)
        if (d0 == d1) return if (m1 > m0) listOf(Triple(d0, m0, m1)) else emptyList()
        val out = ArrayList<Triple<String, Int, Int>>()
        var d = d0
        var guard = 0
        while (d <= d1 && guard++ < 14) {
            val a = if (d == d0) m0 else 0
            val b = if (d == d1) m1 else TimeDates.DAY
            if (b > a) out += Triple(d, a, b)
            d = TimeDates.addDays(d, 1)
        }
        return out
    }

    /** The stretches of [day] something covers (its entries, and a night spilling in from the day before). */
    fun covered(day: Day): List<IntRange> {
        val out = ArrayList<IntRange>()
        for (e in day.entries) out += e.start until maxOf(e.start, minOf(TimeDates.DAY, e.until))
        for (e in day.spill) {
            val off = TimeDates.daysBetween(e.date, day.date) * TimeDates.DAY
            val end = minOf(TimeDates.DAY, e.until - off)
            if (end > 0) out += 0 until end
        }
        return out
    }

    /** [a, b) less every covered stretch: the free parts, in order. */
    fun free(a: Int, b: Int, covered: List<IntRange>): List<Pair<Int, Int>> {
        var parts = listOf(a to b)
        for (c in covered.sortedBy { it.first }) {
            val cs = c.first
            val ce = c.last + 1
            if (ce <= cs) continue
            parts = parts.flatMap { (s, e) ->
                if (ce <= s || cs >= e) listOf(s to e)
                else listOfNotNull((s to cs).takeIf { cs > s }, (ce to e).takeIf { e > ce })
            }
        }
        return parts
    }

    /**
     * What [events] can fill on the given days, earliest first. [days] are the days as read (with "now" for today);
     * [nowDate]/[nowMinute] stop a fill from reaching past now. [paths] is the remembered path per [titleKey].
     */
    fun plan(
        events: List<CalEvent>,
        days: List<Day>,
        zone: ZoneId,
        paths: Map<String, String> = emptyMap(),
        known: List<String> = emptyList(),
        nowDate: String = "9999-12-31",
        nowMinute: Int = TimeDates.DAY,
    ): List<CalFill> {
        val byDate = days.associateBy { it.date }
        val taken = HashMap<String, MutableList<IntRange>>()
        val out = ArrayList<CalFill>()
        val pieces = events.flatMap { ev -> pieces(ev, zone).map { ev to it } }
            .sortedWith(compareBy({ it.second.first }, { it.second.second }, { -(it.second.third - it.second.second) }))
        for ((ev, p) in pieces) {
            val (date, s0, e0) = p
            if (date > nowDate) continue
            val day = byDate[date] ?: continue
            val end = if (date == nowDate) minOf(e0, nowMinute) else e0
            if (end - s0 < MIN) continue
            val cover = taken.getOrPut(date) { covered(day).toMutableList() }
            val path = paths[titleKey(ev.title)] ?: guessPath(ev.title, known)
            for ((a, b) in free(s0, end, cover)) {
                if (b - a < MIN) continue
                out += CalFill(date, a, b, ev.title.trim().ifEmpty { "Event" }, ev.id, path)
                cover += a until b
            }
        }
        return out.sortedWith(compareBy({ it.date }, { it.start }))
    }

    /**
     * [f] fitted to [day] as it is now: only the parts nothing covers, each [MIN] minutes or more, and nothing at or
     * after [running]'s start (a fill there would close the running entry and stop the timer). A plan made from an
     * older read of the day goes through this before it is written.
     */
    fun fit(f: CalFill, day: Day, running: Now?): List<CalFill> {
        var end = f.end
        if (running != null) {
            if (running.date < f.date) return emptyList()
            if (running.date == f.date) end = minOf(end, running.minute)
        }
        if (end - f.start < MIN) return emptyList()
        return free(f.start, end, covered(day)).filter { (a, b) -> b - a >= MIN }.map { (a, b) -> f.copy(start = a, end = b) }
    }

    /** The fills that fall inside one gap [start, end) of [date]. */
    fun forGap(events: List<CalEvent>, day: Day, start: Int, end: Int, zone: ZoneId, paths: Map<String, String> = emptyMap(), known: List<String> = emptyList()): List<CalFill> =
        plan(events, listOf(day), zone, paths, known).mapNotNull { f ->
            val a = maxOf(f.start, start)
            val b = minOf(f.end, end)
            if (b - a >= MIN) f.copy(start = a, end = b) else null
        }

    /**
     * A path the title names: a path whose last part is the whole title, else the longest last part (4 letters or
     * more) that appears in the title as a word. "Math class" is School/Math when you have School/Math.
     */
    fun guessPath(title: String, known: List<String>): String? {
        val t = titleKey(title)
        if (t.isEmpty()) return null
        known.firstOrNull { TimePaths.leafOf(it).lowercase() == t }?.let { return it }
        val words = t.split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }.toSet()
        return known.filter { p ->
            val leaf = TimePaths.leafOf(p).lowercase()
            leaf.length >= 4 && (leaf in words || (leaf.contains(' ') && t.contains(leaf)))
        }.maxByOrNull { TimePaths.leafOf(it).length }
    }
}
