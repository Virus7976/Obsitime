package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.Gap
import app.obsi.core.time.Now
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Day starts at (Settings › Plan, core `day-starts`, "00:00" by default). A night owl sets 04:00: then 01:30 is still
 * the day before, for everything that decides "which day" (today's screen, the time log's days, the day view, Review
 * the day, goals and streaks, the plan, the evening notice, widgets and the wallpaper).
 *
 * The notes do not move: core writes every entry under the calendar date it started on (TimeStore.start), and
 * builds calendar days (DayBuild). This turns those calendar days into the days as the person sees them, for the
 * screens. A logical day D runs from D at [TimeSettings.dayStartMinute] to D+1 at the same time, so its minutes are
 * counted from D's midnight and go past 1440 (01:30 after it is 1530). Its entries keep their own date and start,
 * so an edit still finds them in their note. With 00:00 nothing changes: every function hands back what it got.
 * Pure, so tested.
 */
object DayStart {
    const val DAY = TimeDates.DAY

    /** The choices Settings offers first; any other time can be picked too. */
    val CHOICES = listOf("00:00", "03:00", "04:00", "05:00")

    /** The start in use ([TimeSettings.dayStartMinute]), set by the tracker each time it reads the settings. */
    @Volatile var current: Int = 0

    fun use(s: TimeSettings) { val m = s.dayStartMinute.coerceIn(0, DAY - 1); if (m != current) current = m }

    /** The setting's words: "Midnight" for 00:00, else the time ("4:00 AM" or "04:00"). */
    fun words(minute: Int): String = if (minute <= 0) "Midnight" else Hm.of(minute)

    /** The latest start allowed: a day that starts after noon would put the afternoon in the day before. */
    const val LATEST = 12 * 60

    /** A typed time as the setting's "HH:MM" ("4" and "4:30" work too), or null when it is not a time before noon. */
    fun clean(text: String): String? {
        val t = text.trim()
        val m = Regex("""^(\d{1,2})(?:[:.h](\d{2}))?$""").find(t) ?: return null
        val h = m.groupValues[1].toInt()
        val mm = m.groupValues[2].ifEmpty { "0" }.toInt()
        if (h > 23 || mm > 59) return null
        val minute = h * 60 + mm
        if (minute >= LATEST) return null
        return TimeDates.hhmm(minute)
    }

    /** The choice row's answers: the usual ones, the one set when it is another time, and Other time. */
    fun choices(current: String): List<Pair<String, String>> {
        val base = CHOICES.map { it to words(TimeDates.parseHhmm(it) ?: 0) }
        val own = if (current in CHOICES) emptyList() else listOf(current to words(TimeDates.parseHhmm(current) ?: 0))
        return base + own + (OTHER to "Other time…")
    }

    const val OTHER = "other"

    /** The day [t] belongs to with the day starting at [start] minutes. */
    fun today(t: LocalDateTime, start: Int = current): String = TimeDates.ymd(t.minusMinutes(start.toLong()).toLocalDate())

    /** The calendar moment [p] as a moment of its logical day: 01:30 on the 14th is the 13th at 1530 with a 04:00 start. */
    fun point(p: Now, start: Int = current): Now =
        if (start > 0 && p.minute < start) Now(TimeDates.addDays(p.date, -1), p.minute + DAY) else p

    /** The minute of today as you see it at [t]: 01:30 is 1530 with a 04:00 start. For the plan of today. */
    fun minuteOf(t: LocalDateTime, start: Int = current): Int =
        (t.hour * 60 + t.minute).let { m -> if (start > 0 && m < start) m + DAY else m }

    /** A logical day's moment back on the calendar: the 13th at 1530 is the 14th at 90. For writing a new entry. */
    fun calendar(date: String, minute: Int): Now {
        if (minute in 0 until DAY) return Now(date, minute)
        val days = Math.floorDiv(minute, DAY)
        return Now(TimeDates.addDays(date, days), Math.floorMod(minute, DAY))
    }

    /**
     * A clock time picked for a new entry on the logical day [date]: before the day start it is the small hours
     * after, so it goes past 1440 (01:30 on a day that starts at 04:00 is 1530, written in the next date's note).
     */
    fun lift(clock: Int, start: Int = current): Int = if (start > 0 && clock in 0 until start) clock + DAY else clock

    /** Where [start]'s own calendar day begins, in minutes from its date's midnight: 0, or 1440 for a lifted start. */
    fun base(start: Int): Int = Math.floorDiv(start, DAY) * DAY

    /** [EntryMath.endFrom] for a start that may be lifted past 1440 ([lift]): the end stays after it. */
    fun endFrom(start: Int, clock: Int, nextDay: Boolean = false): Int = base(start) + EntryMath.endFrom(start - base(start), clock, nextDay)

    /**
     * What saving [start]..[end] (minutes from [date]'s midnight; past 1440 for the next date's small hours) would
     * trim in [others]. Each other entry is compared in its own note's minutes, so with a day start an entry of
     * another date that only shares the clock time is never trimmed, and the trims come back in the minutes its
     * own note is edited in. [others] may hold entries of several dates; each counts once.
     */
    fun overlaps(others: List<DayEntry>, selfId: String?, date: String, start: Int, end: Int): List<Trim> =
        others.distinctBy { it.date + "|" + it.id }.groupBy { it.date }.flatMap { (d, list) ->
            val off = if (d.isEmpty()) 0 else TimeDates.daysBetween(date, d) * DAY
            EntryMath.overlaps(list, selfId?.takeIf { d == date || d.isEmpty() }, start - off, end - off)
        }

    /** Minutes from [base]'s midnight to the midnight of [e]'s own date. */
    fun offset(base: String, e: DayEntry): Int = TimeDates.daysBetween(base, e.date) * DAY

    /** The logical day an entry belongs to: the day its start falls in. */
    fun dateOf(e: DayEntry, start: Int = current): String = point(Now(e.date, e.start), start).date

    /**
     * The logical days [from]..[to] built from the calendar days in [cal] (which should hold from-1..to+1: a day's
     * early hours are in the calendar day after it, and a night before it spills in). [now] is the calendar moment,
     * for today's untracked time. Missing calendar days count as empty. With [start] 0 the calendar days come back.
     */
    fun days(cal: List<Day>, from: String, to: String, start: Int = current, now: Now? = null): List<Day> {
        if (start <= 0) return cal.filter { it.date in from..to }
        val byDate = cal.associateBy { it.date }
        val all = cal.flatMap { it.entries }.distinctBy { it.date + "|" + it.id }
        val n = TimeDates.daysBetween(from, to)
        if (n < 0) return emptyList()
        val lnow = now?.let { point(it, start) }
        return (0..n).map { i ->
            val d = TimeDates.addDays(from, i)
            one(d, all, start, lnow, (byDate[d]?.bad ?: 0))
        }
    }

    /** One logical day: [start] 0 gives the calendar day back. */
    fun day(cal: List<Day>, date: String, start: Int = current, now: Now? = null): Day? =
        days(cal, date, date, start, now).firstOrNull()

    private fun one(date: String, all: List<DayEntry>, start: Int, lnow: Now?, bad: Int): Day {
        val entries = all.filter { dateOf(it, start) == date }.sortedBy { offset(date, it) + it.start }
        val from = start
        val to = start + DAY
        val spill = all.filter { e -> dateOf(e, start) < date && offset(date, e) + e.until > from }
        val rolled = LinkedHashMap<String, Int>()
        val names = LinkedHashMap<String, String>()
        var total = 0; var good = 0; var rated = 0; var sum = 0.0
        for (e in entries) {
            total += e.min
            e.rating?.let { r -> rated += e.min; sum += r.toDouble() * e.min; if (r >= 4) good += e.min }
            for (p in TimePaths.ancestors(e.shown)) {
                val k = p.lowercase()
                rolled[k] = (rolled[k] ?: 0) + e.min
                if (k !in names) names[k] = p
            }
        }
        // Covered stretches of the window, as core's DayBuild works them out for a calendar day.
        val segs = (spill + entries).mapNotNull { e ->
            val off = offset(date, e)
            val s = maxOf(from, e.start + off)
            val t = minOf(to, e.until + off)
            if (t > s || (t == s && e in entries)) Gap(s, maxOf(s, t)) else null
        }.sortedBy { it.start }
        val gaps = ArrayList<Gap>()
        var untracked = 0
        if (segs.isNotEmpty()) {
            var cur = segs[0].end
            for (s in segs.drop(1)) {
                if (s.start > cur) { gaps += Gap(cur, s.start); untracked += s.start - cur }
                cur = maxOf(cur, s.end)
            }
            if (lnow != null && lnow.date == date && lnow.minute > cur) { gaps += Gap(cur, lnow.minute); untracked += lnow.minute - cur }
        }
        val rating = if (rated > 0) TimeDates.jsRound(sum / rated * 10) / 10.0 else null
        return Day(date, entries, total, good, rated, rating, untracked, gaps, rolled, names, bad, spill)
    }

    // ------------------------------------------------------------ Learned setup

    const val KIND = "day-starts"
    /** Look back this many days. */
    const val WINDOW_DAYS = 14
    /** Tracking after this minute past midnight is "late"… */
    const val LATE_AFTER = 60
    /** …on at least this many days of the window. */
    const val MIN_DAYS = 3
    /** An entry starting before this (05:00) is in the small hours of the night before. */
    const val EARLY_UNTIL = 5 * 60
    /** The start offered. */
    const val OFFER = "04:00"
    /**
     * A late night counts only when the tracking was over by the offered start (04:00): one that runs on past it
     * (a night shift to 07:00) would be cut in two by that start, so it is no evidence for it.
     */
    const val ENDS_BY = 4 * 60

    /**
     * "You often track past 01:00. Start your day at 04:00?" when on [MIN_DAYS] of the last [WINDOW_DAYS] days
     * something that counts (not off the clock, [counts]) ran past 01:00 in the night after, and was over by
     * [ENDS_BY]. [days] are calendar
     * days. Null when a start is already set, with too little evidence, or when declined.
     */
    fun evidence(days: List<Day>, s: TimeSettings, today: LocalDate, counts: (DayEntry) -> Boolean): SetupOffer? {
        val id = "$KIND:$OFFER"
        if (s.dayStartMinute > 0 || s.hasDeclined(id)) return null
        val from = today.minusDays(WINDOW_DAYS.toLong())
        val late = HashSet<LocalDate>()
        for (d in days) {
            val date = runCatching { LocalDate.parse(d.date) }.getOrNull() ?: continue
            for (e in d.entries) {
                if (!counts(e)) continue
                // An evening entry that ran on past 01:00, or one in the small hours still going after 01:00; the
                // night is the evening it belongs to.
                val night = when {
                    e.start >= DAY / 2 && e.until - DAY > LATE_AFTER && e.until - DAY <= ENDS_BY -> date
                    e.start < EARLY_UNTIL && e.until > LATE_AFTER && e.until <= ENDS_BY -> date.minusDays(1)
                    else -> continue
                }
                if (night.isAfter(from) && night.isBefore(today) && s.learnsFrom(night)) late += night
            }
        }
        if (late.size < MIN_DAYS) return null
        return SetupOffer(id, KIND, "You often track past ${Hm.of(LATE_AFTER)}. Start your day at ${Hm.of(240)}?", key = KIND, value = OFFER, days = late.size)
    }
}
