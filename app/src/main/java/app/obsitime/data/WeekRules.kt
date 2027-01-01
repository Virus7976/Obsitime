package app.obsitime.data

import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeSettings
import app.obsi.core.time.TimeShared
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Where weeks begin and which days are off, from the shared settings (`week-start`, `days-off`), so the plan, goals,
 * streaks, Review and the report all agree with Hours on the computer. No Android in it.
 *
 * A day off pauses goals: a daily goal does not count on it (like a weekday it is not set for), and a week goal
 * asks for less in a week with days off (5 of 7 days on: 5/7 of the target). A whole week off is skipped.
 */
object WeekRules {
    /** The week start as core's [TimeDates.weekStartOf] takes it: 0 Sunday, 1 Monday, 6 Saturday. */
    fun jsDay(d: DayOfWeek): Int = d.value % 7

    data class Rules(val weekStart: Int = 1, val daysOff: List<String> = emptyList()) {
        private val spans = daysOff.mapNotNull { TimeShared.dayOffSpan(it) }
        private val plain = daysOff.map { it.trim() }.toSet()

        /** True when [date] ("YYYY-MM-DD") is a day off, single or inside a range. */
        fun isOff(date: String): Boolean {
            if (date in plain) return true
            val d = TimeDates.parseYmd(date) ?: return false
            return spans.any { (a, b) -> !d.isBefore(a) && !d.isAfter(b) }
        }

        /** The first day of [date]'s week. */
        fun weekOf(date: String): String = TimeDates.weekStartOf(date, weekStart)
    }

    /** The rules in force now, set by the tracker each time the settings are read. Tests pass their own. */
    @Volatile var current: Rules = Rules()

    fun of(s: TimeSettings): Rules = Rules(jsDay(s.weekStart), s.daysOff)

    /**
     * The week start to write once when moving off the old phone-only setting: Sunday for a phone that had "Week
     * starts on Sunday" while the shared file still says Monday (the default). Null when there is nothing to move:
     * already moved, the phone had Monday, or the shared file says Sunday or Saturday already (Hours set it).
     */
    fun moveFrom(planWeekMonday: Boolean, moved: Boolean, shared: DayOfWeek): DayOfWeek? =
        if (moved || planWeekMonday || shared != DayOfWeek.MONDAY) null else DayOfWeek.SUNDAY

    fun use(s: TimeSettings) {
        val r = of(s)
        if (r != current) current = r
    }

    /**
     * A week goal's target for the week starting [weekStartDate], with its days off taken out: a goal (at least)
     * shrinks by the share of days off, a limit stays as it is. Null for a week that is all days off (skipped).
     */
    fun weekTarget(g: Goal, weekStartDate: String, off: (String) -> Boolean): Int? {
        val offDays = (0..6).count { off(TimeDates.addDays(weekStartDate, it)) }
        if (offDays >= 7) return null
        if (!g.atLeast || offDays == 0) return g.minutes
        return maxOf(1, Math.round(g.minutes * (7 - offDays) / 7.0).toInt())
    }

    // ------------------------------------------------------------ Ranges of days off

    /**
     * The entries with every day from [from] to [to] (both in, either order) off, written as one range. Single dates
     * and ranges that sit wholly inside go; ranges that touch or overlap it join into it. Other entries stay, in order.
     */
    fun addRange(entries: List<String>, from: String, to: String): List<String> {
        var a = TimeDates.parseYmd(from) ?: return entries
        var b = TimeDates.parseYmd(to) ?: return entries
        if (b.isBefore(a)) a = b.also { b = a }
        val out = ArrayList<String>()
        for (e in entries) {
            val span = TimeShared.dayOffSpan(e)
            // Touching or overlapping (a day apart counts as touching): it joins the new range.
            if (span != null && !span.second.isBefore(a.minusDays(1)) && !span.first.isAfter(b.plusDays(1))) {
                if (span.first.isBefore(a)) a = span.first
                if (span.second.isAfter(b)) b = span.second
                continue
            }
            out += e
        }
        out += if (a == b) TimeDates.ymd(a) else TimeDates.ymd(a) + ".." + TimeDates.ymd(b)
        return out
    }

    /** The last day of the run of days off that holds [date], or null when [date] is not off. Joins touching entries. */
    fun offUntil(date: String, r: Rules, max: Int = 400): String? {
        if (!r.isOff(date)) return null
        var d = date
        var n = 0
        while (n < max && r.isOff(TimeDates.addDays(d, 1))) { d = TimeDates.addDays(d, 1); n++ }
        return d
    }

    /**
     * Start's words on a day off: "No reminders today", or "Off until Sun" for a run of days off that goes on
     * past today ("Off until 12 Jan" when it is more than a week away).
     */
    fun offWords(today: String, r: Rules, locale: Locale = Locale.getDefault()): String? {
        val end = offUntil(today, r) ?: return null
        if (end == today) return "No reminders today"
        return "Off until " + dayWords(today, end, locale)
    }

    /** [date] as a day after [today]: its weekday within a week ("Sun"), else the date ("12 Jan"). */
    fun dayWords(today: String, date: String, locale: Locale = Locale.getDefault()): String {
        val d = TimeDates.parseYmd(date) ?: return date
        return if (TimeDates.daysBetween(today, date) in 0..6) d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
        else "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, locale)}"
    }

    /** The last day of [date]'s week. */
    fun weekEnd(date: String, r: Rules): String = TimeDates.addDays(r.weekOf(date), 6)

    // ------------------------------------------------------------ Learned setup: days off in a row

    /** Days off in a row, today in, before the offer to mark the rest of the week. */
    const val OFF_RUN_DAYS = 3

    /**
     * Evidence for "You marked 3 days off in a row. Mark until Sunday?": today and the [OFF_RUN_DAYS] - 1 days before
     * it are days off, each marked as a single day (a range set by hand needs no offer), and the week goes on after
     * today with days still on. The offer's [SetupOffer.target] is the last day of the week. Null when it does not hold.
     */
    fun evidence(today: String, r: Rules, declined: (String) -> Boolean = { false }, locale: Locale = Locale.getDefault()): SetupOffer? {
        val run = (0 until OFF_RUN_DAYS).map { TimeDates.addDays(today, -it) }
        if (!run.all { r.isOff(it) }) return null
        if (run.any { d -> r.daysOff.none { it.trim() == d } }) return null
        val end = weekEnd(today, r)
        if (end <= today) return null
        val rest = generateSequence(TimeDates.addDays(today, 1)) { TimeDates.addDays(it, 1) }.takeWhile { it <= end }.toList()
        if (rest.all { r.isOff(it) }) return null
        val id = "days-off:$end"
        if (declined(id)) return null
        val day = LocalDate.parse(end).dayOfWeek.getDisplayName(TextStyle.FULL, locale)
        return SetupOffer(id, SetupOffer.DAYS_OFF, "You marked $OFF_RUN_DAYS days off in a row. Mark until $day?", target = end)
    }
}
