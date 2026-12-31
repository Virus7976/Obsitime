package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths

/**
 * What the plan says at a moment, for the notices: the running card's block line, the card when a block ends while
 * its task runs, when a goal's path is planned, and how much of the plan is kept so far. No Android in it.
 */
object PlanNotice {
    private fun live(plan: List<Plan.Item>) = plan.filter { !it.done && it.end > it.start }

    /** [path] is [block]'s path or under it (a block of School covers School/Math). */
    fun covers(block: Plan.Item, path: String?): Boolean =
        path != null && (TimePaths.keyOf(block.path) == TimePaths.keyOf(path) || TimePaths.isUnder(path, block.path))

    /** The block not ticked that holds [minute], or null. */
    fun holding(plan: List<Plan.Item>, minute: Int): Plan.Item? = live(plan).firstOrNull { minute >= it.start && minute < it.end }

    /**
     * The running notification's plan words, true for as long as the run goes on up to the next block time (the
     * card is posted again at each block start and end): "Block until 14:00 · then Reading at 14:00" when what runs
     * is the block now, "Next: Reading at 14:30" when another block comes within [within] minutes. Null otherwise.
     */
    fun runningLine(plan: List<Plan.Item>, minute: Int, running: String, within: Int = 90): String? {
        val now = holding(plan, minute)?.takeIf { covers(it, running) }
        val next = live(plan).filter { it.start >= minute && it.start - minute <= within && !covers(it, running) }.minByOrNull { it.start }
        fun leaf(p: String) = TimePaths.leafOf(p).ifEmpty { p }
        return when {
            now != null && next != null -> "Block until ${TimeDates.hhmm(now.end)} · then ${leaf(next.path)} at ${TimeDates.hhmm(next.start)}"
            now != null -> "Block until ${TimeDates.hhmm(now.end)}"
            next != null -> "Next: ${leaf(next.path)} at ${TimeDates.hhmm(next.start)}"
            else -> null
        }
    }

    /** A block that just ended while its task runs, and what comes after it today (null: it was the last). */
    data class Ended(val block: Plan.Item, val next: Plan.Item?)

    /**
     * The block ending at [hit] (a block time just reached) whose task still runs, or null. Null too when the next
     * block starts within [startsSoon] minutes of the end: the start card says it all, so one notice, not two.
     */
    fun ended(plan: List<Plan.Item>, hit: Int, running: String?, startsSoon: Int = 5): Ended? {
        if (running == null) return null
        val b = live(plan).filter { it.end == hit && covers(it, running) }.maxByOrNull { it.start } ?: return null
        val next = live(plan).filter { it.start >= b.end && !covers(it, running) }.minByOrNull { it.start }
        if (next != null && next.start - b.end <= startsSoon) return null
        return Ended(b, next)
    }

    /**
     * When [goalPath] (or a path under it) is planned next today, from [minute]: "now" for a block that holds it,
     * else its start, "19:00". Null when it is not on the plan any more today.
     */
    fun plannedAt(plan: List<Plan.Item>, goalPath: String, minute: Int): String? {
        val b = live(plan).filter { it.end > minute && (TimePaths.keyOf(it.path) == TimePaths.keyOf(goalPath) || TimePaths.isUnder(it.path, goalPath)) }
            .minByOrNull { it.start } ?: return null
        return if (b.start <= minute) "now" else TimeDates.hhmm(b.start)
    }

    /**
     * How much of the plan up to [minute] was kept: "1h 20m of 2h", or null with under [least] minutes planned
     * so far (too little to say anything).
     */
    fun keptSoFar(plan: List<Plan.Item>, day: Day?, minute: Int, least: Int = 30): String? {
        val past = plan.filter { it.start < minute && it.end > it.start }.map { it.copy(end = minOf(it.end, minute)) }
        val s = Plan.score(past, day)
        if (s.planned < least) return null
        return "${TimeDates.duration(s.done)} of ${TimeDates.duration(s.planned)}"
    }
}
