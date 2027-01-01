package app.obsitime.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The wake alarm's time maths (Settings › Alarm): it rings a set lead before the first block of the day's plan, or at
 * a fallback time on a day with no plan, on the weekdays that are on, never on a skipped day. No Android in it.
 */
object WakePlan {
    /** The settings the maths needs. [days]: ISO day numbers, 1 = Monday. [fallback]: minutes after midnight, or null = off. */
    data class Rules(val lead: Int, val days: Set<Int>, val fallback: Int?, val skip: String = "", val rang: String = "")

    /** One alarm: the day it is for, when it rings, and the block it wakes you for (null on a fallback day). */
    data class Ring(val date: String, val at: LocalDateTime, val path: String?, val blockStart: Int?)

    const val LEAD_MAX = 120
    val ALL_DAYS = (1..7).toSet()

    /** The first block of a day's plan, the one the alarm is for. Null when the day has no plan. */
    fun firstBlock(plan: List<Plan.Item>): Plan.Item? = plan.filter { it.start in 0 until TimeDates.DAY }.minByOrNull { it.start }

    /** The alarm for one [date], or null when that day has none (off, skipped, no plan and no fallback). */
    fun ringFor(date: LocalDate, plan: List<Plan.Item>?, r: Rules): Ring? {
        val ymd = date.toString()
        // Skipped, or it already rang that day (moving the block later must not ring a second time).
        if (ymd == r.skip || ymd == r.rang) return null
        if (date.dayOfWeek.value !in r.days) return null
        val first = plan?.let(::firstBlock)
        val midnight = date.atStartOfDay()
        return when {
            first != null -> Ring(ymd, midnight.plusMinutes((first.start - r.lead.coerceIn(0, LEAD_MAX)).toLong()), first.path, first.start)
            r.fallback != null -> Ring(ymd, midnight.plusMinutes(r.fallback.coerceIn(0, TimeDates.DAY - 1).toLong()), null, null)
            else -> null
        }
    }

    /**
     * The next alarm after [now]: the earliest of the coming days. [plans] holds the days read (today and the next
     * two); a day not in it has an unknown plan, so only the fallback can ring then. Looks [days] ahead.
     */
    fun next(now: LocalDateTime, plans: Map<String, List<Plan.Item>>, r: Rules, days: Int = 8): Ring? {
        val today = now.toLocalDate()
        var best: Ring? = null
        for (i in 0..days) {
            val d = today.plusDays(i.toLong())
            val ring = ringFor(d, plans[d.toString()], r) ?: continue
            if (!ring.at.isAfter(now)) continue
            if (best == null || ring.at.isBefore(best.at)) best = ring
        }
        return best
    }

    /**
     * A wall-clock time as an instant. A time skipped by a clock change (2:30 on the spring-forward night) rings at
     * the change itself (3:00), not an hour late; a time that comes twice (the fall-back night) rings the first time.
     */
    fun epochMs(at: LocalDateTime, zone: ZoneId): Long = epochMs(at, zone.rules)

    /** As [epochMs] for a zone, from its rules (tests pass fixed rules: real zones change with each tzdata). */
    fun epochMs(at: LocalDateTime, rules: java.time.zone.ZoneRules): Long {
        if (rules.getValidOffsets(at).isEmpty()) {
            val t = rules.getTransition(at)
            if (t != null) return t.instant.toEpochMilli()
        }
        return at.toInstant(rules.getValidOffsets(at).firstOrNull() ?: rules.getOffset(at)).toEpochMilli()
    }

    /** "Mon to Fri", "Every day", "Weekends", or the short names in week order. */
    fun daysWords(days: Set<Int>, mondayFirst: Boolean = true): String = daysWords(days, if (mondayFirst) 1 else 0)

    fun daysWords(days: Set<Int>, weekStart: Int): String = when {
        days.isEmpty() -> "No days"
        days == ALL_DAYS -> "Every day"
        days == setOf(1, 2, 3, 4, 5) -> "Mon to Fri"
        days == setOf(6, 7) -> "Weekends"
        else -> order(weekStart).filter { it in days }.joinToString(" ") { short(it) }
    }

    fun order(mondayFirst: Boolean): List<Int> = if (mondayFirst) (1..7).toList() else listOf(7) + (1..6)

    /** The weekdays (1 Monday … 7 Sunday) from the shared week start: 0 Sunday, 1 Monday, 6 Saturday. */
    fun order(weekStart: Int): List<Int> {
        val first = if (weekStart % 7 == 0) 7 else weekStart % 7
        return (0 until 7).map { (first - 1 + it) % 7 + 1 }
    }

    fun short(d: Int): String = DayOfWeek.of(d).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())

    /** "Today", "Tomorrow" or the weekday, for the alarm's words. */
    fun dayWord(date: String, today: LocalDate): String {
        val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
        return when (d) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            else -> d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
        }
    }

    /** Stay quiet: something started less than [QUIET_MINUTES] ago is running, so you are already up. A timer left running all night still rings. */
    fun quietForTracking(on: Boolean, runningStartMs: Long?, nowMs: Long): Boolean =
        on && runningStartMs != null && nowMs - runningStartMs in 0..QUIET_MINUTES * 60_000L

    const val QUIET_MINUTES = 90L

    /** Start the alarm's block on stop: on in Settings, a block to start, and it is not already running. */
    fun shouldStart(on: Boolean, path: String?, runningKey: String?, keyOf: (String) -> String): Boolean =
        on && !path.isNullOrBlank() && (runningKey == null || runningKey != keyOf(path))

    private object TimeDates { const val DAY = 24 * 60 }
}
