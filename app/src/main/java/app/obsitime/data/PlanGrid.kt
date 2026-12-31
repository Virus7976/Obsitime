package app.obsitime.data

import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths

/**
 * The Plan page's touch maths, no Android in it: snapping a finger to the slot grid, the block a drag makes, moves
 * and resizes, which days a view shows, and how far ahead you may plan. Every change still goes through [Plan.add],
 * so what the phone writes is what Hours writes.
 */
object PlanGrid {
    private const val DAY = TimeDates.DAY

    /** The slot sizes and block lengths offered in Settings › Plan. */
    val SLOTS = listOf(15, 30, 60)
    val LENGTHS = listOf(15, 30, 45, 60, 90, 120)

    /** The views: one day, three days side by side, or the whole week. */
    const val DAY_VIEW = "day"
    const val THREE_DAYS = "3days"
    const val WEEK = "week"

    fun floorTo(m: Int, step: Int): Int = Math.floorDiv(m, step) * step
    fun roundTo(m: Int, step: Int): Int = Math.floorDiv(m + step / 2, step) * step

    /**
     * The block a press-and-drag makes: from the slot pressed ([anchor]) to the slot under the finger, in either
     * direction, whole slots only, never past the day. At least one slot long.
     */
    fun createRange(anchor: Int, finger: Int, slot: Int): IntRange {
        val a = floorTo(anchor.coerceIn(0, DAY - 1), slot)
        val f = floorTo(finger.coerceIn(0, DAY - 1), slot)
        val start = minOf(a, f)
        val end = minOf(DAY, maxOf(a, f) + slot)
        return start until end
    }

    /** Where a block lands when its grab point (minutes after its start) is under [finger]: snapped, inside the day. */
    fun movedStart(p: Plan.Item, finger: Int, grab: Int, slot: Int): Int {
        val len = p.end - p.start
        return roundTo(finger - grab, slot).coerceIn(0, maxOf(0, DAY - len))
    }

    /** The block with one edge dragged to [finger]: snapped, at least one slot long, inside the day. */
    fun resized(p: Plan.Item, top: Boolean, finger: Int, slot: Int): Plan.Item {
        val m = roundTo(finger, slot)
        return if (top) p.copy(start = m.coerceIn(0, maxOf(0, p.end - slot)))
        else p.copy(end = m.coerceIn(minOf(DAY, p.start + slot), DAY))
    }

    /** [old] taken out and [new] put in its place (what it covers is cut back), keeping its tick. */
    fun replaced(plan: List<Plan.Item>, old: Plan.Item?, new: Plan.Item): List<Plan.Item> {
        val base = if (old == null) plan else plan - old
        val added = Plan.add(base, new.path, new.start, new.end - new.start, new.critical)
        return if (!new.done) added
        else Plan.join(added.map { if (it.start == new.start && TimePaths.keyOf(it.path) == TimePaths.keyOf(new.path)) it.copy(done = true) else it })
    }

    /**
     * A block moved from one day's plan to another's (or within one day when the dates match). Returns the plans that
     * change, by date: both days when it crossed.
     */
    fun moveAcross(
        plans: Map<String, List<Plan.Item>>, from: String, to: String, p: Plan.Item, start: Int,
    ): Map<String, List<Plan.Item>> {
        val moved = p.copy(start = start, end = start + (p.end - p.start))
        val src = plans[from].orEmpty()
        if (from == to) return mapOf(from to replaced(src, p, moved))
        return mapOf(from to (src - p), to to replaced(plans[to].orEmpty(), null, moved))
    }

    /** The first free start at or after [from] (on the slot grid) with [len] minutes clear, or null when none today. */
    fun nextGap(plan: List<Plan.Item>, from: Int, len: Int, slot: Int): Int? {
        var s = -Math.floorDiv(-from, slot) * slot
        while (s + len <= DAY) {
            val hit = plan.filter { it.start < s + len && it.end > s }.maxOfOrNull { it.end }
            if (hit == null) return s
            s = -Math.floorDiv(-hit, slot) * slot
        }
        return null
    }

    /**
     * A copy of [p] in the first free time after it, one slot apart (touching blocks of one path join into one, as
     * in Hours), or null when the day has no room. Its tick is not copied.
     */
    fun duplicate(plan: List<Plan.Item>, p: Plan.Item, slot: Int): List<Plan.Item>? {
        val len = p.end - p.start
        val step = minOf(slot, len)
        val key = TimePaths.keyOf(p.path)
        var from = p.end + step
        var at: Int
        while (true) {
            at = nextGap(plan, from, len, step) ?: return null
            // Never right against another block of the same path: it would join it.
            val touches = plan.any { TimePaths.keyOf(it.path) == key && (it.end == at || it.start == at + len) }
            if (!touches) break
            from = at + step
        }
        return Plan.add(plan, p.path, at, len, p.critical)
    }

    /** How many days a view shows, and how far a swipe moves. */
    fun span(view: String): Int = when (view) { THREE_DAYS -> 3; WEEK -> 7; else -> 1 }

    /** The first day of [date]'s week. */
    fun weekStart(date: String, mondayFirst: Boolean): String {
        val d = TimeDates.parseYmd(date) ?: return date
        val dow = d.dayOfWeek.value // 1 Monday … 7 Sunday
        val back = if (mondayFirst) dow - 1 else dow % 7
        return TimeDates.addDays(date, -back)
    }

    /** The days a view shows around [date]: that day; it and the next two; or its whole week. */
    fun visibleDates(view: String, date: String, mondayFirst: Boolean): List<String> = when (view) {
        WEEK -> weekStart(date, mondayFirst).let { s -> (0 until 7).map { TimeDates.addDays(s, it) } }
        THREE_DAYS -> (0 until 3).map { TimeDates.addDays(date, it) }
        else -> listOf(date)
    }

    /** Whole days from [a] to [b] (negative when [b] is before). */
    fun daysBetween(a: String, b: String): Int {
        val x = TimeDates.parseYmd(a) ?: return 0
        val y = TimeDates.parseYmd(b) ?: return 0
        return (y.toEpochDay() - x.toEpochDay()).toInt()
    }

    /** True when [date] may be planned: [ahead] 0 means any day; else up to that many days after [today]. Past days always open. */
    fun canPlan(today: String, date: String, ahead: Int): Boolean = ahead <= 0 || daysBetween(today, date) <= ahead

    /** The first hour the grid shows: the setting, earlier when a block or now (less an hour) is earlier. */
    fun firstMinute(dayStartHour: Int, plans: Collection<Plan.Item>, nowMin: Int): Int =
        listOfNotNull(
            dayStartHour.coerceIn(0, 23) * 60,
            plans.minOfOrNull { it.start }?.let { it / 60 * 60 },
            nowMin.takeIf { it >= 0 }?.let { maxOf(0, it / 60 * 60 - 60) },
        ).min()

    /** The last minute the grid shows: the setting's end hour, later when a block runs past it. */
    fun lastMinute(dayEndHour: Int, plans: Collection<Plan.Item>, first: Int): Int {
        val want = dayEndHour.coerceIn(1, 24) * 60
        val blocks = plans.maxOfOrNull { minOf(it.end, DAY) }?.let { (it + 59) / 60 * 60 } ?: 0
        return minOf(DAY, maxOf(want, blocks, first + 60))
    }
}
