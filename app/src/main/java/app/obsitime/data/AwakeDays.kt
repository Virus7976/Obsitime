package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Reminder hours per weekday (Settings › Notifications › Awake hours › Different on some days): core's
 * `awake-mon` … `awake-sun` keys over the usual `awake`. Every reminder asks core's TimeSettings.isAwake, which
 * already knows a Friday that runs past midnight. Pure, so tested.
 */
object AwakeDays {
    /** The seven days in the order the week starts (core `week-start`). */
    fun order(weekStart: DayOfWeek): List<DayOfWeek> = (0L until 7L).map { weekStart.plus(it) }

    fun name(day: DayOfWeek, locale: Locale = Locale.getDefault()): String = day.getDisplayName(TextStyle.FULL, locale)

    /** The row's value: "Off" with none set, else the days that differ ("Fri, Sat"), in week order. */
    fun summary(s: TimeSettings, locale: Locale = Locale.getDefault()): String {
        val set = order(s.weekStart).filter { !s.awakeDays[it].isNullOrBlank() }
        return if (set.isEmpty()) "Off" else set.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
    }

    /** The weekday hours with [day] set to [value] (a valid "HH:mm-HH:mm"), or cleared back to usual when null. */
    fun with(days: Map<DayOfWeek, String>, day: DayOfWeek, value: String?): Map<DayOfWeek, String> {
        val out = LinkedHashMap(days)
        if (value.isNullOrBlank()) out.remove(day) else out[day] = value
        return out
    }

    // ------------------------------------------------------------ Learned setup

    const val KIND = "awake-day"
    /** Look back this many days: six of each weekday, so a rotating shift (late on a weekday for 3 weeks, then not) is not a weekday rule. */
    const val WINDOW_DAYS = 42
    /** This weekday must have run late on at least this many of its days in the window… */
    const val MIN_DAYS = 3
    /** …and on at least this share of the days of that weekday that were tracked at all. */
    const val MIN_SHARE = 0.75
    /** "Late" is at least this many minutes past the day's awake end. */
    const val LATE_BY = 30
    /** Entries starting this early on the next day still belong to the night before. */
    const val NIGHT_UNTIL = 4 * 60

    /**
     * The latest minute tracked on the night of [date] (minutes from its midnight, so 01:00 after it is 1500), from
     * the entries of that day and the early hours of the next. Only entries [counts] (not off the clock: a night's
     * sleep is not tracking late). Null when nothing was tracked.
     */
    fun latest(day: Day?, next: Day?, counts: (DayEntry) -> Boolean): Int? {
        val a = day?.entries.orEmpty().filter(counts).maxOfOrNull { it.until }
        val b = next?.entries.orEmpty().filter { counts(it) && it.start < NIGHT_UNTIL }.maxOfOrNull { TimeDates.DAY + it.until }
        return listOfNotNull(a, b).maxOrNull()
    }

    /**
     * A weekday rule needs at least this many of that weekday tracked in the window (of six), not just [MIN_DAYS]:
     * early on, a rotating shift can look late on three of four Fridays by chance.
     */
    const val MIN_TRACKED = 5

    /** This many weekdays late the same way make one "every day" offer on the usual hours (`awake`), not one a day. */
    const val EVERY_DAY_MIN = 4
    /** The id of the "every day" offer. */
    const val EVERY_DAY = "all"
    /** The "every day" offer ends reminders this long after the usual latest time, so a late session is still reminded. */
    const val EVERY_DAY_MARGIN = 30

    /**
     * "4 Fridays ran to 01:00. Move Friday's hours?": one weekday where tracking keeps going well past its
     * awake end on most of the last six of it, so reminders stop too early there. Yes sets that day's hours to end
     * at the usual latest time, rounded up to the half hour. When [EVERY_DAY_MIN] or more weekdays run late like
     * that, one offer on the usual hours instead: "You track until 00:50 most nights. Remind until 01:30?". Null
     * without strong evidence, when that day already ends that late, or when declined.
     */
    fun evidence(days: List<Day>, s: TimeSettings, today: LocalDate, counts: (DayEntry) -> Boolean, locale: Locale = Locale.getDefault()): SetupOffer? {
        val byDate = days.associateBy { it.date }
        // Each weekday that runs late: its late nights (latest minute each).
        val late = LinkedHashMap<DayOfWeek, List<Int>>()
        for (dow in DayOfWeek.entries) {
            val lates = ArrayList<Int>()
            var tracked = 0
            for (back in 1..WINDOW_DAYS) {
                val d = today.minusDays(back.toLong())
                if (d.dayOfWeek != dow || !s.learnsFrom(d)) continue
                val last = latest(byDate[d.toString()], byDate[d.plusDays(1).toString()], counts) ?: continue
                tracked++
                if (last >= endOf(s, d) + LATE_BY) lates += last
            }
            if (tracked < MIN_TRACKED || lates.size < MIN_DAYS || lates.size < tracked * MIN_SHARE) continue
            late[dow] = lates
        }
        if (late.size >= EVERY_DAY_MIN) everyDay(late, s, today)?.let { return it }
        var best: SetupOffer? = null
        var bestDays = 0
        for ((dow, lates) in late) {
            val id = "$KIND:${dow.getDisplayName(TextStyle.SHORT, Locale.ROOT).lowercase()}"
            if (s.hasDeclined(id) || lates.size <= bestDays) continue
            val until = roundUp(lates.sorted()[lates.size / 2])
            val (start, _) = s.awakeRange(today.with(java.time.temporal.TemporalAdjusters.nextOrSame(dow)))
            val clock = TimeDates.hhmm(until)
            val shown = Hm.of(until)
            val dayName = dow.getDisplayName(TextStyle.FULL, locale)
            best = SetupOffer(
                id, KIND, "${lates.size} ${dayName}s ran to $shown. Move $dayName's hours?",
                key = app.obsi.core.time.TimeShared.AWAKE_KEY_OF.getValue(dow), value = "${TimeDates.hhmm(start)}-$clock", days = lates.size,
            )
            bestDays = lates.size
        }
        return best
    }

    /** The one offer for many late weekdays: the usual `awake` hours end [EVERY_DAY_MARGIN] after the usual latest time. */
    private fun everyDay(late: Map<DayOfWeek, List<Int>>, s: TimeSettings, today: LocalDate): SetupOffer? {
        val id = "$KIND:$EVERY_DAY"
        if (s.hasDeclined(id)) return null
        val all = late.values.flatten().sorted()
        val usual = all[all.size / 2]
        val until = (roundUp(usual) + EVERY_DAY_MARGIN).coerceAtMost(TimeDates.DAY + 210)
        val (start, end) = app.obsi.core.time.TimeShared.awakeMinutes(s.awake)
        val endNow = if (end < start) TimeDates.DAY + end else end
        if (endNow >= until) return null
        // Evidence: the late nights of the weekdays that ran late, at most the window's days.
        val n = late.values.sumOf { it.size }
        return SetupOffer(
            id, KIND, "You track until ${Hm.of(usual)} most nights. Remind until ${Hm.of(until)}?",
            key = "awake", value = "${TimeDates.hhmm(start)}-${TimeDates.hhmm(until)}", days = n,
        )
    }

    /** The awake end of [date] in minutes from its midnight; past midnight (a wrapped range) it is over 1440. */
    fun endOf(s: TimeSettings, date: LocalDate): Int {
        val (a, b) = s.awakeRange(date)
        return if (b < a) TimeDates.DAY + b else b
    }

    /** Up to the next half hour, at most 03:30 the next morning. */
    private fun roundUp(m: Int): Int = (((m + 29) / 30) * 30).coerceAtMost(TimeDates.DAY + 210)
}
