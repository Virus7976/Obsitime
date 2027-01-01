package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import java.time.LocalDate

/**
 * Break reminders (core `break-after`: off, 60, 90 or 120 minutes; Settings › Notifications › Break reminders).
 * After that long tracking with no gap, the running card itself says "2h without a break" with Break 10 min and
 * Snooze 15. Once per stretch (Snooze brings it back once). Never outside awake hours, in Do Not Disturb or in a
 * critical block. A gap of [GAP_MIN] minutes or more, an off-the-clock entry (Sleep) or a Break path ends a
 * stretch; Alongside paths (a podcast on the commute) neither end one nor fill a gap. Pure, so tested.
 */
object BreakNudge {
    val CHOICES = listOf(60, 90, 120)

    /** (value, words) for the choice row; "off" first. */
    val ROWS: List<Pair<String, String>> = listOf("off" to "Off", "60" to "After 1h", "90" to "After 1h 30m", "120" to "After 2h")

    /** A gap this long between entries is a break. */
    const val GAP_MIN = 5
    /** Break 10 min: how long the break runs. */
    const val BREAK_MIN = 10
    /** Snooze 15. */
    const val SNOOZE_MIN = 15
    /** Held back by Do Not Disturb or a critical block: look again this much later. */
    const val RETRY_MIN = 15

    /** Path names (last level) that are a break: starting one ends the stretch, and Break 10 min starts it. */
    val BREAK_NAMES = setOf("break", "breaks", "rest", "pause")

    fun isBreakPath(path: String): Boolean = TimePaths.leafOf(path).trim().lowercase() in BREAK_NAMES

    /** The first known path that is a break ("Break", "Body/Rest"), shortest first, or null: then Break pauses. */
    fun breakPath(known: Collection<String>): String? = known.filter { isBreakPath(it) }.minByOrNull { it.length }

    /** One stretch of tracked time, in ms. [off]: off the clock; [alongside]: runs alongside others. */
    data class Span(val startMs: Long, val endMs: Long, val path: String, val off: Boolean = false, val alongside: Boolean = false)

    /**
     * When the stretch running at [nowMs] began, or null when nothing runs, or what runs is off the clock or a break.
     * Walks back through entries that end within [GAP_MIN] of the stretch, stopping at a longer gap, an off-the-clock
     * entry or a break. Alongside entries are left out.
     */
    fun stretchStart(spans: List<Span>, nowMs: Long, gapMin: Int = GAP_MIN): Long? {
        val gap = gapMin * 60_000L
        val main = spans.filter { !it.alongside && it.startMs <= nowMs }.sortedByDescending { it.endMs }
        val cur = main.firstOrNull { it.endMs >= nowMs - 60_000L } ?: return null
        if (cur.off || isBreakPath(cur.path)) return null
        var from = cur.startMs
        for (s in main) {
            if (s === cur) continue
            if (s.endMs < from - gap) break
            if (s.off || isBreakPath(s.path)) {
                // A break that ended inside the stretch: the stretch starts after it.
                if (s.endMs > from) from = s.endMs
                break
            }
            from = minOf(from, s.startMs)
        }
        return from
    }

    /** When the line is due for a stretch from [stretchMs], or null with break reminders off. */
    fun dueAt(stretchMs: Long?, breakAfter: Int?): Long? =
        if (stretchMs == null || breakAfter == null || breakAfter <= 0) null else stretchMs + breakAfter * 60_000L

    /**
     * Why the line must not show now, or null when it may. [shownFor]: the stretch it was shown for already;
     * [snooze]: Snooze 15's end (0 = none), which lets it come back once for the same stretch.
     */
    fun block(
        breakAfter: Int?, stretchMs: Long?, nowMs: Long, awake: Boolean, dnd: Boolean, critical: Boolean,
        shownFor: Long, snooze: Long,
    ): String? {
        val due = dueAt(stretchMs, breakAfter) ?: return if (breakAfter == null) "off" else "not tracking"
        return when {
            nowMs < due -> "early"
            snooze > nowMs -> "snoozed"
            shownFor == stretchMs && snooze == 0L -> "shown"
            !awake -> "asleep"
            critical -> "critical block"
            dnd -> "do not disturb"
            else -> null
        }
    }

    /** Held back for a while only (not asleep, not shown): worth another look [RETRY_MIN] later. */
    fun retries(reason: String?): Boolean = reason == "critical block" || reason == "do not disturb"

    /** "2h", "1h 30m": how long the stretch has run. */
    fun long(minutes: Int): String = app.obsi.core.time.TimeDates.duration(minutes.coerceAtLeast(1))

    // ------------------------------------------------------------ Learned setup

    const val KIND = "break-after"
    const val WINDOW_DAYS = 21
    /** A stretch this long counts as going without a break. */
    const val LONG_MIN = 120
    const val MIN_DAYS = 5
    const val MIN_SHARE = 0.6

    /** The longest no-gap stretch of [day] in minutes, from entries [off] does not mark off the clock. */
    fun longest(day: Day, off: (DayEntry) -> Boolean, alongside: (String) -> Boolean): Int {
        val spans = day.entries.map { Span(it.start * 60_000L, it.until * 60_000L, it.shown, off(it), alongside(it.shown)) }
        var best = 0
        for (s in spans) {
            if (s.alongside || s.off || isBreakPath(s.path)) continue
            val from = stretchStart(spans, s.endMs) ?: continue
            best = maxOf(best, ((s.endMs - from) / 60_000L).toInt())
        }
        return best
    }

    /**
     * "6 days had 2h+ without a break. Remind at 90 min?" when most tracked days hold a long stretch. Null when break
     * reminders are on already, with too little evidence, or when declined.
     */
    fun evidence(days: List<Day>, s: TimeSettings, today: LocalDate, off: (DayEntry) -> Boolean, alongside: (String) -> Boolean): SetupOffer? {
        val id = "$KIND:90"
        if (s.breakAfter > 0 || s.hasDeclined(id)) return null
        val from = today.minusDays(WINDOW_DAYS.toLong())
        val window = days.filter { d ->
            val ld = runCatching { LocalDate.parse(d.date) }.getOrNull() ?: return@filter false
            ld.isAfter(from) && ld.isBefore(today) && s.learnsFrom(ld) && d.entries.isNotEmpty()
        }
        val long = window.count { longest(it, off, alongside) >= LONG_MIN }
        if (long < MIN_DAYS || long < window.size * MIN_SHARE) return null
        return SetupOffer(id, KIND, "$long days had 2h+ without a break. Remind at 90 min?", key = "break-after", value = "90", days = long)
    }
}
