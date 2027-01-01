package app.obsitime.data

import app.obsi.core.time.TimeOffClock
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Learned-setup evidence for the settings that had none yet: Off the clock, Always ask, a weekly goal and a day
 * template. Each is a plain rule over your own days (the research rules: at least [LearnedSetup.MIN_DAYS] separate
 * days, mostly consistent, recent, never before `learn-from`, never imported entries) that returns one
 * [SetupOffer] or null. [LearnedSetup] picks from them; none of them decides when an offer shows. Written as
 * extensions so `OffClock.evidence(...)` reads like the others. No Android in it.
 */

// ------------------------------------------------------------ Off the clock: "Sleep ran overnight 6 times"

/** The offer kind, and the start of its ids: off-the-clock:<path key>. */
const val OFF_CLOCK_KIND = "off-the-clock"

/** Nights a path has to run overnight in the window. */
const val OFF_CLOCK_NIGHTS = 5

/** "Overnight" is at least this many minutes of the night… */
const val OFF_CLOCK_NIGHT_MIN = 180

/** …where the night runs from this minute of the evening to [OFF_CLOCK_NIGHT_END] the next morning. */
const val OFF_CLOCK_NIGHT_START = 21 * 60
const val OFF_CLOCK_NIGHT_END = TimeDates.DAY + 5 * 60

/** Minutes of the night [e] (an entry of [date]) covers, and which night that is (the evening's date). */
internal fun nightOf(date: String, e: DayEntry): Pair<String, Int> {
    val start = e.start
    val until = maxOf(e.until, start)
    return if (start < 5 * 60) {
        // An entry that starts after midnight belongs to the night before.
        TimeDates.addDays(date, -1) to (minOf(until, 5 * 60) - start).coerceAtLeast(0)
    } else {
        date to (minOf(until, OFF_CLOCK_NIGHT_END) - maxOf(start, OFF_CLOCK_NIGHT_START)).coerceAtLeast(0)
    }
}

/**
 * "Sleep ran overnight 6 times. Leave it out of totals?": a path that covered most of the night on at least
 * [OFF_CLOCK_NIGHTS] nights of the window, on most of the days it was tracked at all, and that counts now (a
 * switch of its own either way, or Sleep/Nap already off, needs no offer). Yes sets it Off the clock. Never when
 * you already track an off-the-clock path on [LearnedSetup.MIN_DAYS] days or more: your sleep is there, so what
 * runs overnight beside it is a night shift, not sleep.
 */
fun OffClock.evidence(days: List<Day>, clock: TimeOffClock.Clock, s: TimeSettings, today: LocalDate): SetupOffer? {
    val from = today.minusDays(LearnedSetup.WINDOW_DAYS.toLong())
    val nights = HashMap<String, MutableSet<String>>()
    val seen = HashMap<String, MutableSet<String>>()
    val names = HashMap<String, String>()
    for (d in LearnedSetup.learnable(days, s, today)) {
        val ld = TimeDates.parseYmd(d.date) ?: continue
        if (!ld.isAfter(from) || !ld.isBefore(today)) continue
        for (e in d.entries) {
            val k = TimePaths.keyOf(e.shown)
            if (k.isEmpty()) continue
            names.putIfAbsent(k, e.shown)
            seen.getOrPut(k) { HashSet() } += d.date
            val (night, min) = nightOf(d.date, e)
            if (min >= OFF_CLOCK_NIGHT_MIN) nights.getOrPut(k) { HashSet() } += night
        }
    }
    if (seen.any { (k, dates) -> dates.size >= LearnedSetup.MIN_DAYS && names[k]?.let { clock.isOff(it) } == true }) return null
    var best: SetupOffer? = null
    for ((k, n) in nights) {
        val path = names[k] ?: continue
        if (n.size < OFF_CLOCK_NIGHTS || n.size < (seen[k]?.size ?: 0) * LearnedSetup.MIN_SHARE) continue
        if (clock.isSet(path) || clock.isOff(path)) continue
        val id = "$OFF_CLOCK_KIND:$k"
        if (s.hasDeclined(id)) continue
        if (best != null && best.days >= n.size) continue
        val text = LearnedSetup.fit(path) { name -> "$name ran overnight ${n.size} times. Leave it out of totals?" } ?: continue
        best = SetupOffer(id, OFF_CLOCK_KIND, text, path = path, target = path, days = n.size)
    }
    return best
}

// ------------------------------------------------------------ Always ask: "8 of 10 Reading entries had notes"

const val ASK_KIND = "ask"

/** At least this many entries of the path in the window… */
const val ASK_MIN_ENTRIES = 8

/** …and this share of them with a note (higher than the usual [LearnedSetup.MIN_SHARE]: a stray note is common). */
const val ASK_SHARE = 0.7

/** …each at least this long, so a stray minute never counts. */
const val ASK_MIN_MINUTES = 5

/**
 * "8 of 10 Reading entries had notes. Always ask?": a path whose entries mostly have a note anyway, on several
 * days, so asking at its stop saves the trip back. Only when details are asked in the evening (Never means you
 * chose not to be asked; When it stops asks every path already), the path does not ask yet and counts.
 */
fun Details.evidence(days: List<Day>, s: TimeSettings, rows: Map<String, PathRow>, offClock: (String) -> Boolean, today: LocalDate): SetupOffer? {
    if (Details.Mode.of(s.askDetails) != Details.Mode.EVENING) return null
    val from = today.minusDays(LearnedSetup.WINDOW_DAYS.toLong())
    data class Tally(var path: String, var all: Int = 0, var noted: Int = 0, val dates: MutableSet<String> = HashSet())
    val by = LinkedHashMap<String, Tally>()
    for (d in LearnedSetup.learnable(days, s, today)) {
        val ld = TimeDates.parseYmd(d.date) ?: continue
        if (!ld.isAfter(from) || !ld.isBefore(today)) continue
        for (e in d.entries) {
            if (e.min < ASK_MIN_MINUTES || offClock(e.shown)) continue
            val t = by.getOrPut(TimePaths.keyOf(e.shown)) { Tally(e.shown) }
            t.all++
            if (Details.has(e.note)) { t.noted++; t.dates += d.date }
        }
    }
    var best: SetupOffer? = null
    for ((k, t) in by) {
        if (t.all < ASK_MIN_ENTRIES || t.dates.size < LearnedSetup.MIN_DAYS || t.noted < t.all * ASK_SHARE) continue
        if (rows[k]?.ask == true) continue
        val id = "$ASK_KIND:$k"
        if (s.hasDeclined(id)) continue
        if (best != null && best.days >= t.dates.size) continue
        val text = LearnedSetup.fit(t.path) { name -> "${t.noted} of ${t.all} $name entries had notes. Always ask?" } ?: continue
        best = SetupOffer(id, ASK_KIND, text, path = t.path, target = t.path, days = t.dates.size)
    }
    return best
}

// ------------------------------------------------------------ Ask for details: "20 of 26 entries had notes"

/** The offer kind of "Ask when you stop?": Ask for details set to When it stops, for every path. */
const val ASK_ALL_KIND = "ask-details"

/** At least this many entries in the window… */
const val ASK_ALL_MIN_ENTRIES = 20

/** …with notes on at least this many paths, so it is a habit of the day and not one path's (that is [Details.evidence]). */
const val ASK_ALL_MIN_PATHS = 3

/**
 * "20 of 26 entries had notes. Ask when you stop?": most entries get a note anyway, across several paths, so asking
 * right at the stop saves the trip back for the ones that did not. Only when details are asked in the evening
 * (Never means you chose not to be asked; When it stops already asks). Same share as [Details.evidence].
 */
fun Details.everyStopEvidence(days: List<Day>, s: TimeSettings, offClock: (String) -> Boolean, today: LocalDate): SetupOffer? {
    if (Details.Mode.of(s.askDetails) != Details.Mode.EVENING) return null
    val id = "$ASK_ALL_KIND:${Details.Mode.STOP.id}"
    if (s.hasDeclined(id)) return null
    val from = today.minusDays(LearnedSetup.WINDOW_DAYS.toLong())
    var all = 0
    var noted = 0
    val dates = HashSet<String>()
    val paths = HashSet<String>()
    for (d in LearnedSetup.learnable(days, s, today)) {
        val ld = TimeDates.parseYmd(d.date) ?: continue
        if (!ld.isAfter(from) || !ld.isBefore(today)) continue
        for (e in d.entries) {
            if (e.running || e.min < ASK_MIN_MINUTES || offClock(e.shown)) continue
            all++
            if (Details.has(e.note)) { noted++; dates += d.date; paths += TimePaths.keyOf(e.shown) }
        }
    }
    if (all < ASK_ALL_MIN_ENTRIES || noted < all * ASK_SHARE || dates.size < LearnedSetup.MIN_DAYS || paths.size < ASK_ALL_MIN_PATHS) return null
    return SetupOffer(id, ASK_ALL_KIND, "$noted of $all entries had notes. Ask when you stop?", key = "ask-details", value = Details.Mode.STOP.id, days = dates.size)
}

// ------------------------------------------------------------ Goal: "Reading: 9 of the last 14 days"

const val GOAL_KIND = "goal"

/** Done on at least this many days of each week… */
const val GOAL_DAYS_A_WEEK = 4

/** …for this many weeks in a row (the last ones before today). */
const val GOAL_WEEKS = 2

/** A day counts as done with at least this many minutes on the path. */
const val GOAL_DAY_MIN = 10

/** The goal offered is the smaller week's total, rounded down to this. */
const val GOAL_ROUND = 30

/** Minutes on [path] (and under it) in [day], from entries that count. */
private fun minutesOn(day: Day?, key: String, offClock: (String) -> Boolean): Int =
    day?.entries.orEmpty().filter { !offClock(it.shown) && TimePaths.isUnder(it.shown, key) }.sumOf { it.min }

/**
 * "Reading: 9 of the last 14 days. Aim for 3h a week?": a path done on [GOAL_DAYS_A_WEEK] or more days of each of
 * the last [GOAL_WEEKS] weeks, with no goal on it or above it. The weekly goal offered is what the lighter week
 * already held, so it starts as a streak you have, not a bar you miss.
 */
fun Goals.evidence(days: List<Day>, s: TimeSettings, rows: Map<String, PathRow>, offClock: (String) -> Boolean, today: LocalDate): SetupOffer? {
    val span = GOAL_WEEKS * 7
    if (!s.learnsFrom(today.minusDays(span.toLong()))) return null
    val byDate = LearnedSetup.learnable(days, s, today).associateBy { it.date }
    val paths = LinkedHashMap<String, String>()
    for (back in 1..span) byDate[today.minusDays(back.toLong()).toString()]?.entries?.forEach { e ->
        if (!offClock(e.shown)) paths.putIfAbsent(TimePaths.keyOf(e.shown), e.shown)
    }
    var best: SetupOffer? = null
    var bestMinutes = 0
    for ((k, path) in paths) {
        if (hasGoalAbove(k, rows)) continue
        val id = "$GOAL_KIND:$k"
        if (s.hasDeclined(id)) continue
        var done = 0
        var least = Int.MAX_VALUE
        var ok = true
        for (w in 0 until GOAL_WEEKS) {
            var weekDays = 0
            var weekMin = 0
            for (i in 1..7) {
                val m = minutesOn(byDate[today.minusDays((w * 7 + i).toLong()).toString()], k, offClock)
                weekMin += m
                if (m >= GOAL_DAY_MIN) weekDays++
            }
            if (weekDays < GOAL_DAYS_A_WEEK) { ok = false; break }
            done += weekDays
            least = minOf(least, weekMin)
        }
        if (!ok) continue
        val goal = (least / GOAL_ROUND) * GOAL_ROUND
        if (goal < GOAL_ROUND) continue
        if (best != null && (best.days > done || (best.days == done && bestMinutes >= goal))) continue
        val amount = TimeDates.duration(goal)
        val text = LearnedSetup.fit(path) { name -> "$name: $done of the last $span days. Aim for $amount a week?" } ?: continue
        best = SetupOffer(id, GOAL_KIND, text, path = path, target = path, value = Goals.format(Goal(true, goal, "week")), days = done)
        bestMinutes = goal
    }
    return best
}

private fun hasGoalAbove(key: String, rows: Map<String, PathRow>): Boolean {
    var p = key
    while (p.isNotEmpty()) {
        if (rows[p]?.goal?.isNotBlank() == true) return true
        p = TimePaths.parentOf(p)
    }
    return false
}

// ------------------------------------------------------------ Day template: "3 of the last 4 Mondays looked alike"

const val TEMPLATE_KIND = "template"

/** Look at the last this many of one weekday (six, so a rotating shift that lines up for three weeks is not a weekday)… */
const val TEMPLATE_OF = 6

/** …and at least this many of them have to look alike. */
const val TEMPLATE_NEED = 5

/** Two days look alike when this share of their hours (path by hour) match. */
const val TEMPLATE_ALIKE = 0.6

/** A path holds an hour when it fills at least this many minutes of it. */
const val TEMPLATE_HOUR_MIN = 30

/** A day needs at least this many held hours to be a template at all. */
const val TEMPLATE_MIN_HOURS = 3

/** Blocks are cut to this many minutes, and shorter ones are left out. */
const val TEMPLATE_STEP = 15

/** The hours of [day] as "path@hour", each held for [TEMPLATE_HOUR_MIN] minutes or more by one counting path. */
internal fun hoursOf(day: Day, offClock: (String) -> Boolean): Set<String> {
    val fill = HashMap<String, Int>()
    for (e in day.entries) {
        if (offClock(e.shown)) continue
        val k = TimePaths.keyOf(e.shown)
        var h = e.start / 60
        while (h * 60 < minOf(e.until, TimeDates.DAY)) {
            val m = minOf(e.until, (h + 1) * 60) - maxOf(e.start, h * 60)
            if (m > 0) fill.merge("$k@$h", m, Int::plus)
            h++
        }
    }
    return fill.filterValues { it >= TEMPLATE_HOUR_MIN }.keys
}

internal fun alike(a: Set<String>, b: Set<String>): Double {
    if (a.isEmpty() && b.isEmpty()) return 0.0
    return a.intersect(b).size.toDouble() / a.union(b).size
}

/** [day] as plan blocks: counting entries, joined when the same path runs on, cut to [TEMPLATE_STEP] minutes. */
internal fun blocksOf(day: Day, offClock: (String) -> Boolean): List<Plan.Item> {
    val out = ArrayList<Plan.Item>()
    for (e in day.entries.filter { !offClock(it.shown) }.sortedBy { it.start }) {
        val a = (e.start / TEMPLATE_STEP) * TEMPLATE_STEP
        val b = ((minOf(e.until, TimeDates.DAY) + TEMPLATE_STEP / 2) / TEMPLATE_STEP) * TEMPLATE_STEP
        val last = out.lastOrNull()
        if (last != null && TimePaths.keyOf(last.path) == TimePaths.keyOf(e.shown) && a <= last.end + TEMPLATE_STEP) {
            out[out.lastIndex] = last.copy(end = maxOf(last.end, b))
            continue
        }
        val start = maxOf(a, last?.end ?: 0)
        if (b - start >= TEMPLATE_STEP) out += Plan.Item(start, b, TimePaths.cleanPath(e.shown), critical = false, done = false)
    }
    return out.filter { it.end - it.start >= TEMPLATE_STEP }
}

/**
 * "3 of the last 4 Mondays looked alike. Save a template?": a weekday whose last [TEMPLATE_OF] days mostly held
 * the same paths at the same hours, with no day template standing in for it yet. Yes saves the most typical of
 * those days as a template for that weekday ([SetupOffer.plan]).
 */
fun DayTemplates.evidence(
    days: List<Day>,
    templates: List<DayTemplates.Template>,
    s: TimeSettings,
    offClock: (String) -> Boolean,
    today: LocalDate,
    locale: Locale = Locale.getDefault(),
): SetupOffer? {
    val byDate = LearnedSetup.learnable(days, s, today).associateBy { it.date }
    var best: SetupOffer? = null
    for (dow in DayOfWeek.entries) {
        if (templates.any { dow in it.days }) continue
        val id = "$TEMPLATE_KIND:${dow.getDisplayName(TextStyle.SHORT, Locale.ROOT).lowercase()}"
        if (s.hasDeclined(id)) continue
        val last = (1..TEMPLATE_OF).map { today.with(java.time.temporal.TemporalAdjusters.previous(dow)).minusWeeks((it - 1).toLong()) }
        if (last.any { !s.learnsFrom(it) }) continue
        val held = last.mapNotNull { d -> byDate[d.toString()]?.let { day -> day to hoursOf(day, offClock) } }
            .filter { it.second.size >= TEMPLATE_MIN_HOURS }
        if (held.size < TEMPLATE_NEED) continue
        // The most typical day: the one most of the others look like.
        val (core, n) = held.map { (day, h) -> day to held.count { (_, o) -> alike(h, o) >= TEMPLATE_ALIKE } }.maxByOrNull { it.second } ?: continue
        if (n < TEMPLATE_NEED || (best != null && best.days >= n)) continue
        val blocks = blocksOf(core, offClock)
        if (blocks.size < 2) continue
        val plural = dow.getDisplayName(TextStyle.FULL, locale) + "s"
        val text = "$n of the last $TEMPLATE_OF $plural looked alike. Save a template?"
        if (text.length > LearnedSetup.MAX_TEXT) continue
        best = SetupOffer(id, TEMPLATE_KIND, text, target = dow.name, value = dow.getDisplayName(TextStyle.FULL, locale), days = n, plan = blocks)
    }
    return best
}
