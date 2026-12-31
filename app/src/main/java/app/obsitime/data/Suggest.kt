package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.TimePaths

/**
 * The one order for every suggestion: the time log's Start and gap chips, the running card's Then, the
 * notification's Start buttons, the picker's top picks, launcher shortcuts, widgets and the tile. A block planned
 * now wins; otherwise what you usually do at this time leads, then the plan's next block, open goals, habit, recents.
 * No Android in it.
 */
object Suggest {
    /**
     * Ranked paths, never [running], at most [limit]. With a block planned now (or starting within [ahead]
     * minutes, [Plan.due]) the plan wins:
     *   the block, the next block ([Plan.after], within [within] minutes), open goals, the usual task, habit, recents.
     * Otherwise the learned pick leads:
     *   the usual task for about now ([usualNow]) or habit's top pick ([learned]), then the next block, open goals
     *   ([goalsOpen], daily time goals still short), the rest of habit, then [recents].
     */
    fun rank(
        plan: List<Plan.Item>, minute: Int, today: Day?, running: String?,
        goalsOpen: List<String> = emptyList(), usualNow: List<String> = emptyList(), learned: List<String> = emptyList(),
        limit: Int = 6, ahead: Int = 15, within: Int = 90, recents: List<String> = emptyList(),
    ): List<String> {
        val runKey = running?.let { TimePaths.keyOf(it) }
        val now = Plan.due(plan, minute, today, running, ahead)?.path
        val next = Plan.after(plan, minute, running, within)?.path
        val order = if (now != null) listOfNotNull(now, next) + goalsOpen + usualNow + learned + recents
        else usualNow + learned.take(1) + listOfNotNull(next) + goalsOpen + learned + recents
        return order
            .map { TimePaths.cleanPath(it) }
            .filter { it.isNotEmpty() && TimePaths.keyOf(it) != runKey }
            .distinctBy { TimePaths.keyOf(it) }
            .take(limit)
    }

    /** The daily time goals still open, as paths, from [GoalNow.all]: what step 3 of [rank] takes. */
    fun goalPaths(items: List<GoalNowItem>): List<String> = GoalNow.behind(items).filter { !it.count }.map { it.path }

    /**
     * A gap's chip: the block that covered most of the gap ([start] to [end]) when the plan had one there,
     * else [learned] (GapGuess). The plan says what the time was meant for.
     */
    fun gap(plan: List<Plan.Item>, start: Int, end: Int, learned: String?): String? {
        val best = plan.filter { it.end > start && it.start < end }
            .maxByOrNull { minOf(it.end, end) - maxOf(it.start, start) }
        return best?.path ?: learned
    }
}
