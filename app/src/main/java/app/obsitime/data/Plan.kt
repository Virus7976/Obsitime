package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.TimePaths

/**
 * The day's plan, as Hours (the desktop plugin) writes it into the daily note: task lines between two hidden
 * markers.
 *
 *   %% hours-plan %%
 *   - [ ] 09:00 – 09:30 **Business/Outreach** #critical
 *   %% /hours-plan %%
 *
 * The phone only reads it (Hours core/plan.ts writes it); change both or neither. No Android in it.
 */
object Plan {
    data class Item(val start: Int, val end: Int, val path: String, val critical: Boolean, val done: Boolean)

    private val OPEN = Regex("""^\s*%%\s*hours-plan\s*%%\s*$""")
    private val CLOSE = Regex("""^\s*%%\s*/hours-plan\s*%%\s*$""")
    private val ITEM = Regex("""^\s*[-*+]\s+\[([ xX])]\s+(\d{1,2}):(\d{2})\s*[–—-]\s*(\d{1,2}):(\d{2})\s+\*\*([^*]+?)\*\*(.*)$""")
    private val CRITICAL = Regex("""(^|\s)#critical(?=\s|$)""", RegexOption.IGNORE_CASE)

    /** The plan in a note's text, in time order. Empty when there is none. */
    fun parse(text: String): List<Item> {
        val lines = text.split('\n').map { it.removeSuffix("\r") }
        val open = lines.indexOfFirst { OPEN.matches(it) }
        if (open < 0) return emptyList()
        val close = (open + 1 until lines.size).firstOrNull { CLOSE.matches(lines[it]) } ?: return emptyList()
        return (open + 1 until close).mapNotNull { line(lines[it]) }.sortedBy { it.start }
    }

    fun line(t: String): Item? {
        val m = ITEM.matchEntire(t) ?: return null
        val (box, h1, m1, h2, m2, rawPath, rest) = m.destructured
        val start = time(h1, m1) ?: return null
        var end = time(h2, m2) ?: return null
        if (end <= start) end += 1440
        val path = TimePaths.cleanPath(rawPath)
        if (path.isEmpty()) return null
        return Item(start, end, path, CRITICAL.containsMatchIn(rest), box != " ")
    }

    private fun time(h: String, m: String): Int? {
        val hh = h.toIntOrNull() ?: return null
        val mm = m.toIntOrNull() ?: return null
        return if (hh in 0..23 && mm in 0..59) hh * 60 + mm else null
    }

    /**
     * The planned block to offer at [minute]: the one that holds it or starts within [ahead] minutes, not ticked,
     * not running now, and not already started since it began. Null when none.
     */
    fun due(plan: List<Item>, minute: Int, today: Day?, running: String?, ahead: Int = 15): Item? {
        val runKey = running?.let { TimePaths.keyOf(it) }
        return plan.firstOrNull { p ->
            val k = TimePaths.keyOf(p.path)
            !p.done && k != runKey && minute < p.end && p.start - minute <= ahead &&
                today?.entries.orEmpty().none { e -> TimePaths.keyOf(e.shown) == k && e.start >= p.start - 10 && e.start < p.end }
        }
    }

    /** The next block after what runs, starting within [within] minutes: the running card's "Then …". */
    fun after(plan: List<Item>, minute: Int, running: String?, within: Int = 90): Item? {
        val runKey = running?.let { TimePaths.keyOf(it) }
        return plan.filter { !it.done && it.start >= minute - 1 && it.start - minute <= within && TimePaths.keyOf(it.path) != runKey }
            .minByOrNull { it.start }
    }

    /** The plan's blocks as usual-time slots for the start alarm; seen = 0 marks a planned slot. */
    fun slots(plan: List<Item>): List<UsualSlot> =
        plan.filter { !it.done }.map { UsualSlot(it.path, it.start, hits = 0, seen = 0, pooled = false) }

    /** A slot from [slots]: planned, not learned. */
    fun isPlanned(s: UsualSlot): Boolean = s.seen == 0
}
