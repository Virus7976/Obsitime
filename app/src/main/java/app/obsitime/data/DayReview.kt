package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths

/**
 * "Review the day": how the day went against its plan, block by block, and its goals, in plain numbers. No Android
 * in it, so the rules are tested.
 *
 * A block is **kept** when at least half of it was tracked on its path inside its window (the same line Rate the
 * day and Hours draw). It **moved** when it was not kept there, but the path got the time elsewhere that day:
 * time on the path outside every planned window of that path, handed to the unkept blocks in time order. It was
 * **missed** when neither, once its end has passed; a block still to come is **ahead**.
 */
object DayReview {
    enum class Status { KEPT, MOVED, MISSED, AHEAD }

    /** One block and what became of it: [inside] minutes in its window, [elsewhere] minutes it got at other times. */
    data class Block(val item: Plan.Item, val status: Status, val inside: Int, val elsewhere: Int, val movedTo: Int?) {
        val length: Int get() = item.end - item.start
    }

    data class Summary(val blocks: List<Block>, val goalsHit: List<GoalNowItem>, val goalsOpen: List<GoalNowItem>) {
        val kept: Int get() = blocks.count { it.status == Status.KEPT }
        val moved: Int get() = blocks.count { it.status == Status.MOVED }
        val missed: Int get() = blocks.count { it.status == Status.MISSED }

        /** "3 kept · 1 moved · 1 missed", leaving out the zeros; null with no plan. */
        val words: String? get() = listOfNotNull(
            "$kept kept".takeIf { kept > 0 }, "$moved moved".takeIf { moved > 0 }, "$missed missed".takeIf { missed > 0 },
        ).joinToString(" · ").ifEmpty { null }
    }

    /**
     * Each block of [plan] against [day]. [nowMin] is the minute now for today (blocks ending after it are ahead),
     * or null for a day that is over.
     */
    fun blocks(plan: List<Plan.Item>, day: Day?, nowMin: Int? = null, rows: Map<String, PathRow> = CountsFor.rows): List<Block> {
        val sorted = plan.sortedBy { it.start }
        // Minutes on each block's path that fall outside every window planned for that path: the pool moved time comes from.
        val pool = HashMap<Int, Int>()
        val firstAt = HashMap<Int, Int>()
        sorted.forEachIndexed { i, p ->
            val windows = sorted.filter { onPath(it.path, p.path) || onPath(p.path, it.path) }
            var out = 0
            var first: Int? = null
            for (e in day?.entries.orEmpty()) {
                // Time on a path that counts for this block ([CountsFor]) fills it too.
                if (!CountsFor.fills(e.shown, p.path, rows)) continue
                // Time inside any block the entry fills stays there: Cleaning in its own block never moves to Daily tasks.
                val own = windows + sorted.filter { CountsFor.fills(e.shown, it.path, rows) }
                val pieces = outside(e.start, e.until, own.map { it.start to it.end })
                for ((a, b) in pieces) { out += b - a; if (first == null || a < first) first = a }
            }
            pool[i] = out
            first?.let { firstAt[i] = it }
        }
        // Each path's pool is shared by its blocks: what one unkept block takes, the next cannot.
        val used = HashMap<String, Int>()
        return sorted.mapIndexed { i, p ->
            val len = p.end - p.start
            val inside = minOf(len, Plan.doneMinutes(p, day, rows))
            val kept = inside * 2 >= len
            val key = TimePaths.keyOf(p.path)
            val ahead = nowMin != null && p.end > nowMin
            if (kept) return@mapIndexed Block(p, Status.KEPT, inside, 0, null)
            val free = maxOf(0, (pool[i] ?: 0) - (used[key] ?: 0))
            val need = maxOf(0, (len + 1) / 2 - inside)
            if (need in 1..free) {
                used[key] = (used[key] ?: 0) + need
                Block(p, Status.MOVED, inside, need, firstAt[i])
            } else Block(p, if (ahead) Status.AHEAD else Status.MISSED, inside, 0, null)
        }
    }

    /** Goals reached (or a limit kept) and goals still open, from [GoalNow.all]. */
    fun goals(items: List<GoalNowItem>): Pair<List<GoalNowItem>, List<GoalNowItem>> =
        items.partition { if (it.atLeast) it.reached else !it.over }

    fun summary(plan: List<Plan.Item>, day: Day?, goals: List<GoalNowItem>, nowMin: Int? = null, rows: Map<String, PathRow> = CountsFor.rows): Summary {
        val (hit, open) = goals(goals)
        // Off-the-clock blocks (Sleep) are not kept or missed: they leave the review.
        return Summary(blocks(plan.filterNot { OffClock.current.isOff(it.path) }, day, nowMin, rows), hit, open)
    }

    /** Untracked stretches worth one tap: at least [min] minutes, inside the tracked part of the day, up to [nowMin]. */
    fun gaps(day: Day?, nowMin: Int? = null, min: Int = 15): List<Seg> {
        day ?: return emptyList()
        return day.gaps.filter { g -> g.end - g.start >= min && (nowMin == null || g.end <= nowMin) }.map { Seg(it.start, it.end, null) }
    }

    /** [entry] is [path] or under it. */
    private fun onPath(entry: String, path: String) = TimePaths.keyOf(entry) == TimePaths.keyOf(path) || TimePaths.isUnder(entry, path)

    /** The parts of [a]..[b] not covered by any of [windows]. */
    internal fun outside(a: Int, b: Int, windows: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        var parts = listOf(a to b).filter { it.second > it.first }
        for ((s, t) in windows) {
            parts = parts.flatMap { (x, y) ->
                if (t <= x || s >= y) listOf(x to y)
                else listOfNotNull((x to s).takeIf { s > x }, (t to y).takeIf { y > t })
            }
        }
        return parts
    }

    private val HHMM = Regex("""^([01]?\d|2[0-3]):[0-5]\d$""")

    /** The minute the review shows from: this phone's own time when set, else Hours' shared `rate-at` (20:00). */
    fun reviewMinute(phoneAt: String, sharedText: String?): Int {
        val v = phoneAt.trim()
        if (!HHMM.matches(v)) return DayNote.rateMinute(sharedText)
        val (h, m) = v.split(":").map { it.toInt() }
        return h * 60 + m
    }

    // ------------------------------------------------------------ Planning tomorrow from the review

    /** Today's blocks for tomorrow, unticked, placed only where tomorrow is still free. */
    fun sameAs(tomorrow: List<Plan.Item>, today: List<Plan.Item>): List<Plan.Item> =
        Plan.placeFree(tomorrow, today.map { it.copy(done = false) }, 0)
}
