package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeOffClock
import app.obsi.core.time.TimePaths

/**
 * "Off the clock": time that fills the day but never counts in totals, goals or reviews (sleep, a nap). Off-the-clock
 * time still shows on the time log, the day strip, the plan and the wallpaper, and it still covers the day: no gap,
 * no "nothing tracked" reminder while it runs.
 *
 * The column, the `#off` tag and the counting are core's ([TimeOffClock], the path table's [app.obsi.core.time.PathRow.offClock]),
 * so Hours and core's own daily-note totals give the same numbers. What stays here is the phone's part: the switches
 * in use now ([current], for screens that have no state at hand), how quiet off time is drawn, and when an off path
 * may be offered as a chip.
 *
 * No Android in it.
 */
object OffClock {
    /** The switches in use, set by the tracker each time it reads the settings file. Screens read it from state. */
    @Volatile var current: TimeOffClock.Clock = TimeOffClock.Clock()

    // ------------------------------------------------------------ Counting (core's, with the switches in use)

    /** [TimeOffClock.count] with [current] by default. */
    fun count(day: Day, clock: TimeOffClock.Clock = current): Day = TimeOffClock.count(day, clock)

    fun countAll(days: List<Day>, clock: TimeOffClock.Clock = current): List<Day> = TimeOffClock.countAll(days, clock)

    /** The entries that count (for sums made from entries rather than from [Day.rolled]). */
    fun counted(entries: List<DayEntry>, clock: TimeOffClock.Clock = current): List<DayEntry> = TimeOffClock.counted(entries, clock)

    /** Rolled-up minutes without the paths that are off the clock: for lists of where time went. */
    fun countedRolled(rolled: Map<String, Int>, names: Map<String, String> = emptyMap(), clock: TimeOffClock.Clock = current): Map<String, Int> =
        TimeOffClock.countedRolled(rolled, names, clock)

    // ------------------------------------------------------------ Colour

    /** How strongly off-the-clock time is drawn: its path colour at this much, so a night reads quieter than a day. */
    const val QUIET = 0.45f

    /** [argb] made quieter: blended toward [bg] when given (the wallpaper), else see-through (over a track). */
    fun quiet(argb: Int, bg: Int? = null): Int {
        if (bg == null) return (Math.round(((argb ushr 24) and 0xFF) * QUIET) shl 24) or (argb and 0xFFFFFF)
        fun mix(shift: Int): Int {
            val a = (argb shr shift) and 0xFF
            val b = (bg shr shift) and 0xFF
            return Math.round(b + (a - b) * QUIET) and 0xFF
        }
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    // ------------------------------------------------------------ Suggestions

    /**
     * True when an off-the-clock path may be offered at [minute]: near one of its usual times (from [slots]), or
     * in the night outside the [awake] hours ("06:30-22:30", an hour into them either side). A path that counts is
     * always offered. So Sleep is not the first chip at noon, and a nap shows when you usually nap.
     */
    fun offerable(path: String, minute: Int, slots: List<UsualSlot>, awake: String, clock: TimeOffClock.Clock = current): Boolean {
        if (!clock.isOff(path)) return true
        val k = TimePaths.keyOf(path)
        if (slots.any { TimePaths.keyOf(it.path) == k && TimeOfDay.distance(it.minute, minute) <= 60 }) return true
        val (from, to) = awakeRange(awake) ?: return true
        val m = ((minute % 1440) + 1440) % 1440
        return if (from < to) m < from + 60 || m >= to - 60 else m in (to - 60)..(from + 59)
    }

    /** Leaves out off-the-clock paths that are not [offerable] now. */
    fun offered(paths: List<String>, minute: Int, slots: List<UsualSlot>, awake: String, clock: TimeOffClock.Clock = current): List<String> =
        paths.filter { offerable(it, minute, slots, awake, clock) }

    private val RANGE = Regex("""^\s*(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})\s*$""")

    internal fun awakeRange(awake: String): Pair<Int, Int>? {
        val m = RANGE.find(awake) ?: return null
        val (a, b, c, d) = m.destructured
        val from = a.toInt() * 60 + b.toInt()
        val to = c.toInt() * 60 + d.toInt()
        if (from !in 0..1439 || to !in 0..1440 || from == to) return null
        return from to to
    }
}
