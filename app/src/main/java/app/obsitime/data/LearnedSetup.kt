package app.obsitime.data

import app.obsi.core.time.TimeOffClock
import app.obsi.core.time.DailyTask
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import app.obsi.core.time.TimeShared
import app.obsi.core.time.TimeStore
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * One offer as it was shown: the day it first showed and the last, on how many days, how much evidence it had then,
 * and how it was answered ([LearnedSetup.YES], [LearnedSetup.NO], ...; blank while it waits).
 */
@Serializable
data class OfferLog(
    val id: String,
    val kind: String,
    val group: String = "",
    val first: String,
    val last: String = first,
    val shows: Int = 1,
    val evidence: Int = 0,
    val answer: String = "",
    val answered: String = "",
)

/**
 * What the offer engine remembers, on the phone ([PhoneSettings.learned]; it travels to a new phone with the rest).
 * Back-off levels and kind mutes are not stored: they are read again from [log] each time, so a Fresh start
 * (`learn-from`) forgets them simply by leaving the older lines out. It stays as a fresh install has it until the
 * first offer shows, so a new phone still gets "Use the settings from your other phone?" ([PhoneBackup.isDefault]).
 */
@Serializable
data class LearnedMemory(
    val log: List<OfferLog> = emptyList(),
    /** After a big change in your days, nothing is offered until this day. */
    val pauseUntil: String = "",
    /** The day that change was seen, so the same change is not seen again for [LearnedSetup.LIFE_AGAIN_DAYS]. */
    val lifeSeen: String = "",
    /** When not blank: the Fresh start offer comes first once the pause is over, learning from this day. */
    val freshFrom: String = "",
)

/**
 * Learned setup: one engine over every evidence function ([candidates]) that decides which single offer may show
 * today, so setup builds itself from use and never gets annoying, even after a year. Jake's standing rule and the
 * research rules (setup-features-plan "Track H research"), each a named constant below so they can be tuned in one
 * place (Android's ChannelImpressions keeps its limits the same way):
 *
 * - Quiet first: nothing for [QUIET_DAYS] days of use AND [QUIET_TRACKED_DAYS] tracked days.
 * - Caps (never reset, not even by a Fresh start): [PER_DAY] a day, [PER_7] in any 7 days, [PER_30] in any 30, [PER_YEAR] in a year.
 * - Back-off: after each No the next offer waits [BACK_OFF_DAYS] (1, 3, 7, 14, 30); [YES_TO_STEP_BACK] Yes in a
 *   row step back one level.
 * - An offer left unanswered for [UNANSWERED_DAYS] days counts as No; it may come back once, only when its
 *   evidence grew by [REOFFER_GROWTH].
 * - [KIND_NO_TO_MUTE] No on one kind mute it for [KIND_MUTE_DAYS] days. A No also quiets other offers about the
 *   same path or setting ([OfferLog.group]) for [GROUP_MUTE_DAYS].
 * - Set, then removed by hand (or undone at once) = a strong No. Already set by hand = never offered (each
 *   evidence function checks).
 * - [NO_STREAK_STOP] No in a row, or only No for [ALL_NO_DAYS]: offers rest for [NO_STREAK_REST_DAYS] (Setup tips Off is for good).
 * - A life change (the path mix moved more than [LIFE_SHIFT] against the 4 weeks before) pauses offers for
 *   [LIFE_PAUSE_DAYS] days, and the Fresh start offer comes first after it.
 * - Evidence is checked again on the day it shows; gone = dropped silently (not a No).
 * - Only days on or after `learn-from`, and never imported entries ([learnable]).
 *
 * Where and when in the app (never a notification, never in the first seconds, once a session) is the screens'
 * part; this is pure and has no Android in it.
 */
object LearnedSetup {
    // ------------------------------------------------------------ Tunable rules

    const val QUIET_DAYS = 7
    const val QUIET_TRACKED_DAYS = 10
    const val PER_DAY = 1
    const val PER_7 = 2
    const val PER_30 = 3
    const val PER_YEAR = 12
    val BACK_OFF_DAYS = listOf(1, 3, 7, 14, 30)
    const val YES_TO_STEP_BACK = 2
    const val UNANSWERED_DAYS = 3
    const val REOFFER_GROWTH = 1.5
    /** How many times one offer may come back after going unanswered. */
    const val MAX_COMEBACKS = 1
    const val KIND_NO_TO_MUTE = 2
    const val KIND_MUTE_DAYS = 90
    const val GROUP_MUTE_DAYS = 90
    /** This many No in a row (no Yes between) and offers rest for [NO_STREAK_REST_DAYS]: you do not want them. */
    const val NO_STREAK_STOP = 4
    const val NO_STREAK_REST_DAYS = 365
    /**
     * Only No (at least [KIND_NO_TO_MUTE] of them, never a Yes) for this many days since the first: offers rest for
     * [NO_STREAK_REST_DAYS] too, even when sparse offers never make [NO_STREAK_STOP] in a row.
     */
    const val ALL_NO_DAYS = 60

    /** Evidence: at least this many separate days… */
    const val MIN_DAYS = 3
    /** …at least this consistent… */
    const val MIN_SHARE = 0.6
    /** …within this many days before today. */
    const val WINDOW_DAYS = 21

    /** The path mix moved more than this (0 = same, 1 = nothing in common)… */
    const val LIFE_SHIFT = 0.4
    /** …in the last [LIFE_RECENT_DAYS] days against the [LIFE_BASE_DAYS] before them. */
    const val LIFE_RECENT_DAYS = 7
    const val LIFE_BASE_DAYS = 28
    /** Tracked days each side needs before a change can be seen at all. */
    const val LIFE_MIN_RECENT = 4
    const val LIFE_MIN_BASE = 10
    /** And more than this many times the usual week-to-week wobble of the weeks before, so a varied life is not a change. */
    const val LIFE_OVER_NOISE = 2.0
    const val LIFE_PAUSE_DAYS = 14
    const val LIFE_AGAIN_DAYS = 60

    /** Offer words stay under this many characters. */
    const val MAX_TEXT = 60

    /** Days of history the screens read for [candidates] and [shift]. */
    const val READ_DAYS = LIFE_RECENT_DAYS + LIFE_BASE_DAYS + 7

    /** The log keeps this many days. */
    const val KEEP_DAYS = 400

    /** Kinds about today only (a block missed today, days off in a row): one day of evidence is the point. */
    val TODAY_KINDS = setOf(SetupOffer.COUNTS_FOR, SetupOffer.DAYS_OFF, SetupOffer.FRESH_START)

    /** When two offers are as strong, the one that saves more daily work goes first. */
    val KIND_ORDER = listOf(
        SetupOffer.FRESH_START, OFF_CLOCK_KIND, SetupOffer.COUNTS_FOR, GOAL_KIND, PyramidOffers.DAILY_TASK, TEMPLATE_KIND, ASK_ALL_KIND, ASK_KIND,
        DayStart.KIND, AwakeDays.KIND, Alongside.KIND, BreakNudge.KIND, MinEntry.KIND, SetupOffer.DAYS_OFF, PyramidOffers.FLOOR,
    )

    const val YES = "yes"
    const val NO = "no"
    const val UNANSWERED = "unanswered"
    /** Set, then removed by hand or undone: a strong No. */
    const val REMOVED = "removed"
    /** Its evidence went before it was answered: not a No. */
    const val DROPPED = "dropped"
    private val NO_LIKE = setOf(NO, UNANSWERED, REMOVED)

    // ------------------------------------------------------------ The days learning may use

    /** The device an imported line is read with (core's import region). */
    const val IMPORT_DEVICE = TimeStore.IMPORT_DEVICE

    fun imported(e: DayEntry): Boolean = e.device.equals(IMPORT_DEVICE, ignoreCase = true)

    /** [days] up to [today] that learning may use: on or after `learn-from`, imported entries left out. */
    fun learnable(days: List<Day>, s: TimeSettings, today: LocalDate): List<Day> = days.mapNotNull { d ->
        val ld = TimeDates.parseYmd(d.date) ?: return@mapNotNull null
        if (ld.isAfter(today) || !s.learnsFrom(ld)) return@mapNotNull null
        if (d.entries.none(::imported)) d else d.copy(entries = d.entries.filterNot(::imported))
    }

    /** Days learning may use ([learnable]) that have time that counts: the quiet rule's tracked days. */
    fun trackedDays(days: List<Day>, s: TimeSettings, today: LocalDate, offClock: (String) -> Boolean = { false }): Int =
        learnable(days, s, today).count { d -> d.entries.any { it.min > 0 && !offClock(it.shown) } }

    /** The first day in [days] with time on it (any, learnable or not): where "days of use" count from. */
    fun firstUse(days: List<Day>, today: LocalDate): String =
        days.filter { d -> d.entries.any { it.min > 0 } }.minOfOrNull { it.date } ?: today.toString()

    /** [path] as an offer says it: its last part, shortened until [words] fits [MAX_TEXT]. Null when it never fits. */
    fun fit(path: String, words: (String) -> String): String? {
        val leaf = TimePaths.leafOf(path).ifEmpty { path }.trim()
        var n = leaf.length
        while (n >= 3) {
            val name = if (n == leaf.length) leaf else leaf.take(n - 1).trimEnd() + "…"
            val t = words(name)
            if (t.length <= MAX_TEXT) return t
            n--
        }
        return null
    }

    /** Words an offer may not use (the wording rule: no "we noticed", no "!", no AI words). */
    private val BANNED = Regex("""(!|\bwe\b|notic|smart|\bAI\b|learn(ed)? (that|you))""", RegexOption.IGNORE_CASE)

    /** True when [text] keeps the wording rule: under [MAX_TEXT], ends in a question, no banned words. */
    fun wordsOk(text: String): Boolean = text.length <= MAX_TEXT && text.endsWith("?") && !BANNED.containsMatchIn(text.replace("Learn from", ""))

    // ------------------------------------------------------------ Every evidence function in one place

    /** What the evidence functions read. Only what a surface has: the review's blocks come with Review the day. */
    class Sources(
        val today: LocalDate,
        val days: List<Day>,
        val s: TimeSettings,
        val rows: Map<String, PathRow> = emptyMap(),
        val clock: TimeOffClock.Clock = TimeOffClock.Clock(),
        val shortGone: List<String> = emptyList(),
        val templates: List<DayTemplates.Template> = emptyList(),
        val review: List<DayReview.Block> = emptyList(),
        val reviewDay: Day? = null,
        val week: WeekRules.Rules? = null,
        val alongside: (String) -> Boolean = { false },
        val locale: Locale = Locale.getDefault(),
        /** The daily tasks (the pyramid's): a habit already a task is never offered, and the floor looks at their paths. */
        val tasks: List<DailyTask> = emptyList(),
        /** The path whose page is open: its floor may be offered there even with no daily task on it. */
        val focus: String? = null,
    )

    /** Every offer whose evidence holds now, one per kind at most. A rule that throws is left out, never a crash. */
    fun candidates(src: Sources): List<SetupOffer> {
        val s = src.s
        val today = src.today
        val ymd = today.toString()
        val days = learnable(src.days, s, today)
        val off: (String) -> Boolean = { src.clock.isOff(it) }
        val counts: (DayEntry) -> Boolean = { e -> !src.clock.isOff(e) }
        val declined: (String) -> Boolean = { s.hasDeclined(it) }
        val rules = listOf<() -> SetupOffer?>(
            { src.review.firstNotNullOfOrNull { b -> CountsFor.evidence(b, src.reviewDay, src.rows, off, declined) } },
            { src.week?.let { WeekRules.evidence(ymd, it, declined, src.locale) } },
            { AwakeDays.evidence(days, s, today, { e -> !src.clock.isOff(e) }, src.locale) },
            // A night in bed is not "2h without a break", even before that path is set Off the clock.
            { BreakNudge.evidence(days, s, today, { e -> src.clock.isOff(e) || nightOf(e.date, e).second >= OFF_CLOCK_NIGHT_MIN }, src.alongside) },
            { MinEntry.evidence(src.shortGone, s, today) },
            { OffClock.evidence(days, src.clock, s, today) },
            { Details.everyStopEvidence(days, s, off, today) },
            { Details.evidence(days, s, src.rows, off, today) },
            { DayTemplates.evidence(days, src.templates, s, off, today, src.locale) },
            { Goals.evidence(days, s, src.rows, off, today) },
            // A habit that holds this week and over the whole window, so a rotation or a lucky week is not a daily task.
            { PyramidOffers.dailyTask(days, ymd, src.tasks, off) { id -> declined(id) || (id.startsWith(PyramidOffers.DAILY_TASK + ":") && !habitHolds(days, id.substringAfter(':'), today)) } },
            { floor(days, src, off, declined) },
            { DayStart.evidence(days, s, today, counts) },
            { Alongside.evidence(days, s, today, src.rows, counts) },
        )
        return rules.mapNotNull { r -> runCatching { r() }.getOrNull() }.filter { wordsOk(it.text) }
    }

    /**
     * True when [path] was done (at least [PyramidOffers.HABIT_MIN] minutes) on [MIN_SHARE] of the days tracked in
     * the last [WINDOW_DAYS]: a daily task must be a habit of the weeks, not one good week. A 4-on 4-off shift is half.
     */
    fun habitHolds(days: List<Day>, path: String, today: LocalDate): Boolean {
        val from = today.minusDays(WINDOW_DAYS.toLong()).toString()
        val to = today.toString()
        val window = days.filter { d -> d.date >= from && d.date < to && d.entries.any { it.min > 0 } }
        if (window.size < MIN_DAYS) return false
        val k = TimePaths.keyOf(path)
        val hit = window.count { d -> d.entries.filter { TimePaths.keyOf(it.shown) == k }.sumOf { it.min } >= PyramidOffers.HABIT_MIN }
        return hit >= window.size * MIN_SHARE
    }

    /**
     * The floor offer ([PyramidOffers.floor]) for the paths of the pyramid: those with a daily task, and the path
     * whose page is open. Of those, the one with the most tracked days. Its evidence counts the days the path was
     * tracked in the [PyramidOffers.FLOOR_WEEKS] weeks (not every day of them), so it ranks fairly beside the others.
     */
    private fun floor(days: List<Day>, src: Sources, off: (String) -> Boolean, declined: (String) -> Boolean): SetupOffer? {
        val paths = (src.tasks.map { it.path } + listOfNotNull(src.focus)).filter { it.isNotBlank() }.distinctBy { TimePaths.keyOf(it) }
        if (paths.isEmpty()) return null
        val byDate = days.associateBy { it.date }
        val weekFrom = PyramidOffers.weekStartOf(src.today, src.s.weekStart)
        val from = weekFrom.minusDays(PyramidOffers.FLOOR_WEEKS * 7L).toString()
        return paths.mapNotNull { p ->
            val spread = PyramidOffers.weekSpread(p, src.today, src.s.weekStart) { byDate[it] }
            val o = PyramidOffers.floor(p, spread, src.rows[TimePaths.keyOf(p)], off(p), declined) ?: return@mapNotNull null
            val tracked = days.count { d -> d.date >= from && d.date < weekFrom.toString() && d.entries.any { TimePaths.isUnder(it.shown, p) && it.min > 0 } }
            o.copy(days = tracked)
        }.maxByOrNull { it.days }
    }

    // ------------------------------------------------------------ Life change

    private fun topOf(path: String) = TimePaths.keyOf(path).substringBefore('/')

    private fun mix(days: List<Day>, offClock: (String) -> Boolean): Map<String, Double> {
        val by = HashMap<String, Int>()
        for (d in days) for (e in d.entries) if (!offClock(e.shown) && e.min > 0) by.merge(topOf(e.shown), e.min, Int::plus)
        val total = by.values.sum().toDouble()
        return if (total <= 0) emptyMap() else by.mapValues { it.value / total }
    }

    /**
     * How far the last [LIFE_RECENT_DAYS] days' mix of paths (by top-level path, time that counts) moved from the
     * [LIFE_BASE_DAYS] before them: half the summed difference of the shares, 0 (same) to 1 (nothing in common).
     * 0 when that is within [LIFE_OVER_NOISE] times how much the baseline's own weeks differ from each other (a
     * varied life is not a change). Null with too few tracked days on either side.
     */
    fun shift(days: List<Day>, s: TimeSettings, today: LocalDate, offClock: (String) -> Boolean = { false }): Double? {
        val usable = learnable(days, s, today).filter { d -> d.entries.any { it.min > 0 && !offClock(it.shown) } }
        val recentFrom = today.minusDays(LIFE_RECENT_DAYS.toLong())
        val baseFrom = recentFrom.minusDays(LIFE_BASE_DAYS.toLong())
        val recent = usable.filter { val d = LocalDate.parse(it.date); !d.isBefore(recentFrom) && d.isBefore(today) }
        val base = usable.filter { val d = LocalDate.parse(it.date); !d.isBefore(baseFrom) && d.isBefore(recentFrom) }
        if (recent.size < LIFE_MIN_RECENT || base.size < LIFE_MIN_BASE) return null
        val b = mix(base, offClock)
        val moved = distance(mix(recent, offClock), b)
        // How much one week of the baseline usually differs from the rest of it: a varied life moves this much anyway.
        val noise = (0 until LIFE_BASE_DAYS / 7).mapNotNull { w ->
            val a = recentFrom.minusDays((7 * (w + 1)).toLong())
            val week = base.filter { val d = LocalDate.parse(it.date); !d.isBefore(a) && d.isBefore(a.plusDays(7)) }
            if (week.isEmpty()) null else distance(mix(week, offClock), mix(base - week.toSet(), offClock))
        }.average().takeIf { !it.isNaN() } ?: 0.0
        return if (moved > noise * LIFE_OVER_NOISE) moved else 0.0
    }

    private fun distance(a: Map<String, Double>, b: Map<String, Double>): Double =
        (a.keys + b.keys).sumOf { k -> kotlin.math.abs((a[k] ?: 0.0) - (b[k] ?: 0.0)) } / 2

    /** "Your days changed a lot since Jan 5. Learn from then on?": the offer that comes first after a change. */
    fun freshOffer(from: String, locale: Locale = Locale.getDefault()): SetupOffer? {
        val d = TimeDates.parseYmd(from) ?: return null
        val day = "${d.month.getDisplayName(TextStyle.SHORT, locale)} ${d.dayOfMonth}"
        return SetupOffer(
            "${SetupOffer.FRESH_START}:$from", SetupOffer.FRESH_START, "Your days changed a lot since $day. Learn from then on?",
            key = "learn-from", value = from, days = LIFE_RECENT_DAYS + LIFE_PAUSE_DAYS,
        )
    }

    // ------------------------------------------------------------ Deciding

    /**
     * What a surface knows today. [firstUse] is the first day with time in the history read (the quiet week counts
     * from it, or from `learn-from` when later); [shift] comes from [shift]; [lowDay] is a day rated 2 or lower.
     */
    data class Today(
        val date: String,
        val trackedDays: Int,
        val firstUse: String = date,
        val tipsOn: Boolean = true,
        val learnFrom: String = "",
        val lowDay: Boolean = false,
        val shift: Double? = null,
        /** Hours (or another device) showed an offer today already (core `offer-shown`, [shownElsewhere]). */
        val elsewhere: Boolean = false,
    )

    /**
     * True when an offer was shown today on another app or device (the shared `offer-shown` is today) and not by
     * this phone (nothing in [m] showed today): then this phone shows none, so ObsiTime and Hours never both offer
     * on one day.
     */
    fun shownElsewhere(s: TimeSettings, m: LearnedMemory, today: LocalDate): Boolean =
        !s.mayOffer(today) && m.log.none { it.last == today.toString() }

    /** The offer to show now (or null), the memory to keep, and offer ids to add to `declined-offers` (strong No). */
    data class Pick(val offer: SetupOffer?, val memory: LearnedMemory, val decline: List<String> = emptyList())

    /** The group an offer belongs to: everything about one path, or one setting. A No quiets the whole group. */
    fun group(o: SetupOffer): String = when {
        o.path.isNotBlank() -> "path:" + TimePaths.keyOf(o.path)
        o.key.isNotBlank() -> "set:" + o.key
        else -> o.kind + ":" + TimeShared.offerId(o.target)
    }

    private fun same(a: String, b: String) = TimeShared.offerId(a) == TimeShared.offerId(b)
    private fun days(a: String, b: String) = TimeDates.daysBetween(a, b)

    /** The log from `learn-from` on: caps, back-off and mutes look only at these. */
    private fun live(m: LearnedMemory, learnFrom: String) = m.log.filter { learnFrom.isEmpty() || it.first >= learnFrom }

    /** The back-off level now: replayed from the answers, each No one up, [YES_TO_STEP_BACK] Yes in a row one down. */
    fun level(log: List<OfferLog>): Int {
        var level = 0
        var yes = 0
        for (o in log.filter { it.answered.isNotEmpty() }.sortedBy { it.answered }) when (o.answer) {
            in NO_LIKE -> { level = minOf(level + 1, BACK_OFF_DAYS.size); yes = 0 }
            YES -> { yes++; if (yes >= YES_TO_STEP_BACK) { level = maxOf(0, level - 1); yes = 0 } }
        }
        return level
    }

    /** True when [kind] is muted on [today]: [KIND_NO_TO_MUTE] No on it (a strong No counts as both), the last recent. */
    fun kindMuted(log: List<OfferLog>, kind: String, today: String): Boolean {
        val nos = log.filter { it.kind == kind && it.answer in NO_LIKE && days(it.answered, today) < 365 }
        val weight = nos.sumOf { if (it.answer == REMOVED) KIND_NO_TO_MUTE else 1 }
        val last = nos.maxOfOrNull { it.answered } ?: return false
        return weight >= KIND_NO_TO_MUTE && days(last, today) < KIND_MUTE_DAYS
    }

    private fun groupMuted(log: List<OfferLog>, group: String, today: String): Boolean =
        log.any { it.group == group && (it.answer == NO || it.answer == REMOVED) && days(it.answered, today) < GROUP_MUTE_DAYS }

    /** The day rolls on: waiting offers past [UNANSWERED_DAYS] become No, old lines go. */
    fun settle(m: LearnedMemory, today: String): LearnedMemory {
        val log = m.log.map { o ->
            if (o.answer.isEmpty() && days(o.first, today) >= UNANSWERED_DAYS) o.copy(answer = UNANSWERED, answered = today) else o
        }.filter { days(it.first, today) < KEEP_DAYS }
        return if (log == m.log) m else m.copy(log = log)
    }

    /** True when [c] may show at all (not the day's limits): words, declines, mutes, repeats and strength. */
    fun allowed(c: SetupOffer, m: LearnedMemory, live: List<OfferLog>, today: String, declined: (String) -> Boolean): Boolean {
        if (!wordsOk(c.text)) return false
        if (declined(c.id) || declined(c.kind)) return false
        if (kindMuted(live, c.kind, today) || groupMuted(live, group(c), today)) return false
        val mine = m.log.filter { same(it.id, c.id) }
        if (mine.any { it.answer == YES || it.answer == NO || it.answer == REMOVED }) return false
        val gone = mine.filter { it.answer == UNANSWERED || it.answer == DROPPED }
        if (gone.isNotEmpty()) {
            if (gone.size > MAX_COMEBACKS) return false
            if (c.days < Math.ceil(gone.last().evidence * REOFFER_GROWTH)) return false
        }
        return c.kind in TODAY_KINDS || c.days >= MIN_DAYS
    }

    /**
     * True when a new offer may show today: not shown one today, under every cap (over the whole [log]: a Fresh start
     * never buys more offers), past the back-off and the run of No (from `learn-from` on: [live]).
     */
    fun roomToday(log: List<OfferLog>, live: List<OfferLog>, today: String): Boolean {
        if (log.count { it.last == today } >= PER_DAY) return false
        if (log.count { days(it.first, today) < 7 } >= PER_7) return false
        if (log.count { days(it.first, today) < 30 } >= PER_30) return false
        if (log.count { days(it.first, today) < 365 } >= PER_YEAR) return false
        val answered = live.filter { it.answered.isNotEmpty() && it.answer != DROPPED }.sortedBy { it.answered }
        val streak = answered.takeLastWhile { it.answer in NO_LIKE }
        if (streak.size >= NO_STREAK_STOP && days(streak.last().answered, today) < NO_STREAK_REST_DAYS) return false
        if (answered.size >= KIND_NO_TO_MUTE && answered.none { it.answer == YES } && days(answered.first().answered, today) >= ALL_NO_DAYS &&
            days(answered.last().answered, today) < NO_STREAK_REST_DAYS) return false
        val level = level(live)
        if (level > 0) {
            val lastNo = live.filter { it.answer in NO_LIKE }.maxOfOrNull { it.answered } ?: return true
            if (days(lastNo, today) < BACK_OFF_DAYS[level - 1]) return false
        }
        return true
    }

    private fun shown(m: LearnedMemory, c: SetupOffer, today: String) =
        m.copy(log = m.log + OfferLog(c.id, c.kind, group(c), today, today, 1, c.days))

    /**
     * The one offer to show today from [candidates] (evidence just checked), by every rule above. Call it each time a
     * surface would show an offer and keep the returned memory: the same offer stays all day, and answers come back
     * through [answer].
     */
    fun pick(m0: LearnedMemory, candidates: List<SetupOffer>, t: Today, declined: (String) -> Boolean, locale: Locale = Locale.getDefault()): Pick {
        val today = t.date
        var m = settle(m0, today)
        if (!t.tipsOn || t.elsewhere) return Pick(null, m)
        val decline = ArrayList<String>()

        // A big change in your days: quiet for a while, then Fresh start first.
        val sh = t.shift
        if (sh != null && sh > LIFE_SHIFT && (m.lifeSeen.isEmpty() || days(m.lifeSeen, today) >= LIFE_AGAIN_DAYS)) {
            val log = m.log.map { if (it.answer.isEmpty()) it.copy(answer = DROPPED, answered = today) else it }
            val from = TimeDates.addDays(today, -LIFE_RECENT_DAYS)
            return Pick(null, m.copy(log = log, lifeSeen = today, pauseUntil = TimeDates.addDays(today, LIFE_PAUSE_DAYS), freshFrom = from))
        }
        if (m.pauseUntil.isNotEmpty() && today < m.pauseUntil) return Pick(null, m)

        // Set once, now offered again: it was taken back by hand. A strong No.
        for (c in candidates) {
            val yes = m.log.lastOrNull { same(it.id, c.id) && it.answer == YES } ?: continue
            m = m.copy(log = m.log.map { if (it === yes) it.copy(answer = REMOVED, answered = today) else it })
            decline += c.id
        }

        val live = live(m, t.learnFrom)
        val ok = candidates.filter { c -> c.id !in decline && allowed(c, m, live, today, declined) }

        // The offer already showing: it stays (one a day, the same one on the next days) while its evidence holds.
        m.log.lastOrNull { it.answer.isEmpty() }?.let { p ->
            val c = ok.firstOrNull { same(it.id, p.id) }
                ?: (if (p.kind == SetupOffer.FRESH_START) freshOffer(p.id.substringAfter(':'), locale)?.takeIf { !declined(it.id) } else null)
            if (c == null) {
                m = m.copy(log = m.log.map { if (it === p) it.copy(answer = DROPPED, answered = today) else it })
            } else {
                if (t.lowDay) return Pick(null, m, decline)
                if (p.last != today) m = m.copy(log = m.log.map { if (it === p) it.copy(last = today, shows = it.shows + 1) else it })
                return Pick(c, m, decline)
            }
        }
        if (t.lowDay) return Pick(null, m, decline)

        val start = listOf(t.firstUse, t.learnFrom).filter { it.isNotEmpty() }.maxOrNull() ?: today
        if (days(start, today) < QUIET_DAYS || t.trackedDays < QUIET_TRACKED_DAYS) return Pick(null, m, decline)
        if (!roomToday(m.log, live(m, t.learnFrom), today)) return Pick(null, m, decline)

        if (m.freshFrom.isNotEmpty()) {
            val from = m.freshFrom
            val f = freshOffer(from, locale)
            m = m.copy(freshFrom = "")
            if (f != null && !declined(f.id) && !declined(f.kind) && (t.learnFrom.isEmpty() || t.learnFrom < from) && m.log.none { same(it.id, f.id) }) {
                return Pick(f, shown(m, f, today), decline)
            }
        }

        val c = ok.sortedWith(compareByDescending<SetupOffer> { it.days }.thenBy { KIND_ORDER.indexOf(it.kind).let { i -> if (i < 0) 99 else i } })
            .firstOrNull() ?: return Pick(null, m, decline)
        return Pick(c, shown(m, c, today), decline)
    }

    /**
     * The answer to the offer showing: [YES], [NO] (Not now, or "Don't suggest this kind"), or [REMOVED] (Undo right
     * after Yes). The screens also write a No to the shared `declined-offers`, so Hours never asks it either.
     */
    fun answer(m: LearnedMemory, id: String, answer: String, today: String): LearnedMemory {
        val i = m.log.indexOfLast { same(it.id, id) && (it.answer.isEmpty() || (answer == REMOVED && it.answer == YES)) }
        if (i < 0) return m
        return m.copy(log = m.log.toMutableList().also { it[i] = it[i].copy(answer = answer, answered = today) })
    }
}

/**
 * Fresh start (Settings › Storage): learning (usual times, suggestions, learned setup and its offer memory) starts
 * over from a chosen day, through the shared `learn-from`. The time log in the vault is never touched. It can be
 * undone for [UNDO_MS] after it was set. No Android in it.
 */
object FreshStart {
    const val UNDO_MS = 24 * 60 * 60 * 1000L

    /** True while the Fresh start set at [setAt] (ms) can still be undone. */
    fun canUndo(setAt: Long, now: Long): Boolean = setAt > 0 && now - setAt in 0 until UNDO_MS

    /** The row's value: "Learning from Jan 5", or "All days" with no `learn-from`. */
    fun words(learnFrom: LocalDate?, locale: Locale = Locale.getDefault()): String =
        learnFrom?.let { "Learning from ${it.month.getDisplayName(TextStyle.SHORT, locale)} ${it.dayOfMonth}" } ?: "All days"

    /** [days] from `learn-from` on: what usual times and suggestions learn from. */
    fun since(days: List<Day>, learnFrom: LocalDate?): List<Day> =
        if (learnFrom == null) days else days.filter { d -> TimeDates.parseYmd(d.date)?.let { !it.isBefore(learnFrom) } ?: true }
}
