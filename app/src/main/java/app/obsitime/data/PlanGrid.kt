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

    /**
     * [new] put into [plan]: what it covers is cut back, as in [Plan.add], but it never joins a neighbour, even one of
     * the same path. A block you made or moved stays the block you see (Hours joins them only when it edits).
     */
    fun placed(plan: List<Plan.Item>, new: Plan.Item): List<Plan.Item> {
        val out = ArrayList<Plan.Item>()
        for (p in plan) {
            when {
                p.end <= new.start || p.start >= new.end -> out += p
                p.start < new.start && p.end > new.end -> { out += p.copy(end = new.start); out += p.copy(start = new.end) }
                p.start < new.start -> out += p.copy(end = new.start)
                p.end > new.end -> out += p.copy(start = new.end)
            }
        }
        out += new.copy(path = TimePaths.cleanPath(new.path))
        return out.sortedBy { it.start }
    }

    /** [old] taken out and [new] put in its place (what it covers is cut back), keeping its tick. Never joins. */
    fun replaced(plan: List<Plan.Item>, old: Plan.Item?, new: Plan.Item): List<Plan.Item> =
        placed(if (old == null) plan else plan - old, new)

    /** A new block of [path] from [start], [len] long: never joins the block before or after it. */
    fun created(plan: List<Plan.Item>, path: String, start: Int, len: Int): List<Plan.Item> =
        placed(plan, Plan.Item(start, start + len, path, critical = false, done = false))

    /** The free time around minute [m] (from the end of the block before to the start of the next), or null inside a block. */
    fun gapAt(plan: List<Plan.Item>, m: Int): IntRange? {
        if (plan.any { m >= it.start && m < it.end }) return null
        val from = plan.filter { it.end <= m }.maxOfOrNull { it.end } ?: 0
        val to = plan.filter { it.start > m }.minOfOrNull { it.start } ?: DAY
        return from until minOf(to, DAY)
    }

    /** Minutes free from [start] to the next block (or the day's end). */
    fun roomAfter(plan: List<Plan.Item>, start: Int): Int = (gapAt(plan, start)?.let { it.last + 1 } ?: start) - start

    /**
     * The new block a press-and-drag on free time makes: [createRange], but it stops at the neighbours' edges, so it
     * never covers or joins them. Null when [anchor] is inside a block.
     */
    fun createIn(plan: List<Plan.Item>, anchor: Int, finger: Int, slot: Int): IntRange? {
        val gap = gapAt(plan, anchor.coerceIn(0, DAY - 1)) ?: return null
        val r = createRange(anchor, finger, slot)
        val s = maxOf(r.first, gap.first)
        val e = minOf(r.last + 1, gap.last + 1)
        return if (e > s) s until e else null
    }

    /**
     * True when the finger has gone past a neighbour's edge, so [createIn] cut the block short: the ghost stops there
     * and the phone says so with a tick, rather than the block silently not growing.
     */
    fun createBlocked(plan: List<Plan.Item>, anchor: Int, finger: Int, slot: Int): Boolean {
        val cut = createIn(plan, anchor, finger, slot) ?: return false
        val want = createRange(anchor, finger, slot)
        return cut.first > want.first || cut.last < want.last
    }

    /**
     * The day Add a block plans on when several show side by side: the held block's day, else today when it shows,
     * else the first day shown.
     */
    fun addDay(dates: List<String>, today: String, held: String?): String = when {
        held != null && held in dates -> held
        today in dates -> today
        else -> dates.firstOrNull() ?: today
    }

    /** What a press on a day's column lands on: a held block's edge, a block's body, or free time. */
    sealed interface Press {
        data class Edge(val item: Plan.Item, val top: Boolean) : Press
        data class Body(val item: Plan.Item) : Press
        data object Free : Press
    }

    /**
     * Hit-testing a press at minute [m] (exact, not snapped). Only the [held] block has handles, and only inside its
     * own bounds: [handle] minutes at each end, at most a third of it each, so free time touching it, or the block
     * next to it, is never taken as its handle. A press exactly on a block's end is the free time after it.
     */
    fun pressAt(plan: List<Plan.Item>, held: Plan.Item?, m: Float, handle: Float): Press {
        val hit = plan.firstOrNull { m >= it.start && m < it.end } ?: return Press.Free
        if (held != null && hit == held) {
            val zone = minOf(handle, (held.end - held.start) / 3f)
            if (m < held.start + zone) return Press.Edge(held, top = true)
            if (m >= held.end - zone) return Press.Edge(held, top = false)
        }
        return Press.Body(hit)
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
