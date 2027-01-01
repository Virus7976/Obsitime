package app.obsitime.data

import app.obsi.core.time.TimeOffClock
import app.obsi.core.time.Day
import app.obsi.core.time.Lines
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeFrontmatter
import app.obsi.core.time.TimePaths

/**
 * The day's plan, as Hours (the desktop plugin) keeps it in the daily note: task lines between two hidden markers.
 *
 *   %% hours-plan %%
 *   - [ ] 09:00 – 09:30 **Business/Outreach** #critical
 *   - [x] 09:30 – 11:00 **School/Math**
 *   %% /hours-plan %%
 *
 * A plan typed by hand under a "## Plan" heading (no markers) is read too, and written back as the marker block in
 * its place. A line-for-line port of Hours core/plan.ts, with its tests: the phone reads and writes the same bytes.
 * Change both or neither. No Android in it.
 */
object Plan {
    /** Minutes after midnight; [end] past 1440 runs into the next day. */
    data class Item(val start: Int, val end: Int, val path: String, val critical: Boolean, val done: Boolean)

    const val CRITICAL_TAG = "#critical"
    private const val DAY = TimeDates.DAY
    private val OPEN = Regex("""^\s*%%\s*hours-plan\s*%%\s*$""")
    private val CLOSE = Regex("""^\s*%%\s*/hours-plan\s*%%\s*$""")
    private val ITEM = Regex("""^\s*[-*+]\s+\[([ xX])]\s+(\d{1,2}:\d{2})\s*[–—-]\s*(\d{1,2}:\d{2})\s+\*\*([^*]+?)\*\*(.*)$""")
    private val PLAN_HEADING = Regex("""^#{1,6}\s+(plan|today's plan|plan for today)\s*$""", RegexOption.IGNORE_CASE)
    private val ANY_HEADING = Regex("""^#{1,6}\s""")
    private val CRITICAL = Regex("""(^|\s)#critical(?=\s|$)""", RegexOption.IGNORE_CASE)
    private val CLOCK = Regex("""^(\d{1,2})(?::(\d{2}))?\s*(am|pm)?$""", RegexOption.IGNORE_CASE)
    private val LOOSE = Regex(
        """^\s*(?:[-*+]\s+)?(?:\[([ xX])]\s+)?(\d{1,2}(?::\d{2})?\s*(?:am|pm)?)(?:\s*(?:[–—-]|to)\s*(\d{1,2}(?::\d{2})?\s*(?:am|pm)?))?\s+(.+?)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val TAG = Regex("""(^|\s)#[\w/-]+""")
    private val SPACES = Regex("""\s+""")

    /** Where the plan sits in a note: the marker lines, or null when there is none. */
    fun region(l: Lines): IntArray? {
        for (i in 0 until l.length) {
            if (!OPEN.matches(l[i])) continue
            for (j in i + 1 until l.length) if (CLOSE.matches(l[j])) return intArrayOf(i, j)
            return null
        }
        return null
    }

    /** A plan typed by hand: the task lines under a "## Plan" heading, up to the next heading, when there are no markers. */
    fun headingPlan(l: Lines): Pair<Int, List<Int>>? {
        if (region(l) != null) return null
        val h = l.lines.indexOfFirst { PLAN_HEADING.matches(it.trim()) }
        if (h < 0) return null
        val lines = ArrayList<Int>()
        var i = h + 1
        while (i < l.length && !ANY_HEADING.containsMatchIn(l[i])) {
            if (line(l[i], needBox = true) != null) lines += i
            i++
        }
        return h to lines
    }

    /** "9:30", "9:30pm", "21:30", "9pm". Null for a bare "9": that could be a count, not a time. */
    private fun clock(s: String, bareOk: Boolean): Int? {
        val m = CLOCK.find(s.trim()) ?: return null
        val (hs, ms, ap) = m.destructured
        if (ms.isEmpty() && ap.isEmpty() && !bareOk) return null
        var h = hs.toInt()
        val mi = if (ms.isNotEmpty()) ms.toInt() else 0
        if (ap.isNotEmpty()) {
            if (h < 1 || h > 12) return null
            h = (h % 12) + (if (ap.lowercase() == "pm") 12 else 0)
        }
        return if (h > 23 || mi > 59) null else h * 60 + mi
    }

    /**
     * One plan line, or null. Hours writes "- [ ] 09:00 – 09:30 **School/Math** #critical"; typed by hand these
     * work too: "- [ ] 9-10:30 School", "- [ ] 2pm gym #critical", "14:00 outreach". With no end, [Item.end] is -1
     * until [parse] fills it. [needBox]: only task lines.
     */
    fun line(t: String, needBox: Boolean = false): Item? {
        val text = t.removeSuffix("\r")
        ITEM.find(text)?.let { m ->
            val (box, a, b, rawPath, rest) = m.destructured
            val start = TimeDates.parseHhmm(a) ?: return null
            var end = TimeDates.parseHhmm(b) ?: return null
            if (end <= start) end += DAY
            val path = TimePaths.cleanPath(rawPath)
            if (path.isEmpty()) return null
            return Item(start, end, path, CRITICAL.containsMatchIn(rest), box != " ")
        }
        val n = LOOSE.find(text) ?: return null
        val box = n.groups[1]?.value
        if (needBox && box == null) return null
        val endText = n.groups[3]?.value
        val start = clock(n.groupValues[2], endText != null) ?: return null
        var end = if (endText != null) clock(endText, true) ?: return null else -1
        if (end >= 0 && end <= start) end += DAY
        val rest = n.groupValues[4]
        val critical = CRITICAL.containsMatchIn(rest)
        val path = TimePaths.cleanPath(rest.replace("**", "").replace(TAG, " ").replace(SPACES, " ").trim())
        if (path.isEmpty()) return null
        return Item(start, end, path, critical, (box ?: " ") != " ")
    }

    /** A block with no end runs to the next block, or 30 minutes when nothing follows soon. */
    private fun fillEnds(items: List<Item>): List<Item> {
        val out = items.sortedBy { it.start }.toMutableList()
        for (i in out.indices) {
            val p = out[i]
            if (p.end >= 0) continue
            val next = out.drop(i + 1).firstOrNull { it.start > p.start }
            out[i] = p.copy(end = if (next != null && next.start - p.start <= 4 * 60) next.start else p.start + 30)
        }
        return out
    }

    /** The plan in a note's text, in time order. Empty when there is none. */
    fun parse(text: String): List<Item> {
        val l = Lines(text)
        val r = region(l)
        val out = ArrayList<Item>()
        if (r != null) {
            for (i in r[0] + 1 until r[1]) line(l[i])?.let { out += it }
        } else {
            val h = headingPlan(l) ?: return emptyList()
            for (i in h.second) out += line(l[i], needBox = true)!!
        }
        return fillEnds(out)
    }

    fun formatLine(p: Item): String {
        val end = if (p.end >= DAY) p.end - DAY else p.end
        return "- [${if (p.done) "x" else " "}] ${TimeDates.hhmm(p.start)} – ${TimeDates.hhmm(end)} **${p.path}**" + if (p.critical) " $CRITICAL_TAG" else ""
    }

    /**
     * The note with its plan set to [items]. The plan goes where it was; a new one goes under a "Plan" heading when
     * the note has one, else at the end. An empty plan removes the markers too. Nothing else changes.
     */
    fun write(text: String, items: List<Item>): String {
        val l = Lines(text)
        val r = region(l)
        val sorted = items.sortedBy { it.start }
        val body = sorted.map(::formatLine)
        if (r != null) {
            // Lines between the markers that are not plan lines (a note the person wrote) stay, after the plan.
            val kept = (r[0] + 1 until r[1]).map { l[it] }.filter { it.trim().isNotEmpty() && line(it) == null }
            if (sorted.isEmpty() && kept.isEmpty()) {
                l.remove(r[0], r[1] - r[0] + 1)
                return l.toString()
            }
            l.remove(r[0] + 1, r[1] - r[0] - 1)
            l.insert(r[0] + 1, body + kept)
            return l.toString()
        }
        val typed = headingPlan(l)
        if (typed != null && typed.second.isNotEmpty()) {
            // A plan typed by hand under the heading: those lines become the plan block, in their place.
            val first = typed.second[0]
            for (i in typed.second.reversed()) l.remove(i, 1)
            if (sorted.isNotEmpty()) l.insert(first, listOf("%% hours-plan %%") + body + "%% /hours-plan %%")
            return l.toString()
        }
        if (sorted.isEmpty()) return text
        val block = listOf("%% hours-plan %%") + body + "%% /hours-plan %%"
        val h = l.lines.indexOfFirst { PLAN_HEADING.matches(it.trim()) }
        if (h >= 0) {
            l.insert(h + 1, block)
            return l.toString()
        }
        // At the end, after a blank line; right after the front matter when the note is only front matter.
        val fm = TimeFrontmatter.fmRange(l)
        var at = l.length
        while (at > 0 && l[at - 1].trim().isEmpty()) at--
        if (fm != null && at <= fm[1] + 1) at = fm[1] + 1
        val lead = if (at > 0 && !(fm != null && at == fm[1] + 1)) listOf("") else emptyList()
        l.insert(at, lead + block)
        return l.toString()
    }

    /** True when [next] changes nothing but the plan's own lines (the check before every plan write). */
    fun onlyPlanChanged(old: String, next: String): Boolean {
        fun strip(t: String): List<String> {
            val l = Lines(t)
            val r = region(l)
            val typed = if (r != null) emptySet() else headingPlan(l)?.second.orEmpty().toSet()
            return l.lines.filterIndexed { i, _ -> (r == null || i < r[0] || i > r[1]) && i !in typed }
                .filter { it.trim().isNotEmpty() }.map { it.removeSuffix("\r") }
        }
        return strip(old) == strip(next)
    }

    // ------------------------------------------------------------ Against what was tracked

    /**
     * Minutes tracked inside the item's window on its path, a path under it, or a path that counts for it
     * ([CountsFor]: Cleaning in a Daily tasks block).
     */
    fun doneMinutes(p: Item, day: Day?, rows: Map<String, PathRow> = CountsFor.rows): Int {
        if (day == null) return 0
        var m = 0
        for (e in day.entries) {
            if (!CountsFor.fills(e.shown, p.path, rows)) continue
            val s = maxOf(p.start, e.start)
            val t = minOf(p.end, e.until)
            if (t > s) m += t - s
        }
        return m
    }

    /** Minutes planned and kept, all and critical only. */
    data class Score(val planned: Int, val done: Int, val critical: Int, val criticalDone: Int) {
        /** Percent of the plan kept, or null with nothing planned (the "plan-kept" key). */
        val percent: Int? get() = if (planned > 0) Math.round(done * 100.0 / planned).toInt() else null
    }

    fun score(plan: List<Item>, day: Day?, clock: TimeOffClock.Clock = OffClock.current, rows: Map<String, PathRow> = CountsFor.rows): Score {
        var planned = 0; var done = 0; var critical = 0; var criticalDone = 0
        for (p in plan) {
            // Off the clock (a Sleep block): on the plan, but never in how much of it was kept.
            if (clock.isOff(p.path)) continue
            val len = p.end - p.start
            val d = minOf(len, doneMinutes(p, day, rows))
            planned += len
            done += d
            if (p.critical) { critical += len; criticalDone += d }
        }
        return Score(planned, done, critical, criticalDone)
    }

    /** The block that holds [minute] (now = true), else the next one today, else null. */
    fun at(plan: List<Item>, minute: Int): Pair<Item, Boolean>? {
        plan.firstOrNull { it.start <= minute && minute < it.end }?.let { return it to true }
        return plan.filter { it.start > minute }.minByOrNull { it.start }?.let { it to false }
    }

    // ------------------------------------------------------------ Changing it

    /** Puts [path] in at [start] for [len] minutes: whatever it covers is cut back or taken out. */
    fun add(plan: List<Item>, path: String, start: Int, len: Int, critical: Boolean): List<Item> {
        val end = start + len
        val out = ArrayList<Item>()
        for (p in plan) {
            when {
                p.end <= start || p.start >= end -> out += p
                p.start < start && p.end > end -> { out += p.copy(end = start); out += p.copy(start = end) }
                p.start < start -> out += p.copy(end = start)
                p.end > end -> out += p.copy(start = end)
            }
        }
        out += Item(start, end, TimePaths.cleanPath(path), critical, false)
        return join(out)
    }

    /** Blocks of the same path that touch become one block, so "school 8:00 to 9:30" never shows twice. */
    fun join(plan: List<Item>): List<Item> {
        val out = ArrayList<Item>()
        for (p in plan.sortedBy { it.start }) {
            val last = out.lastOrNull()
            if (last != null && last.end == p.start && TimePaths.keyOf(last.path) == TimePaths.keyOf(p.path) && last.critical == p.critical && last.done == p.done)
                out[out.size - 1] = last.copy(end = p.end)
            else out += p
        }
        return out
    }

    /** Where the next block goes: after the last one, or now rounded up to the half hour. */
    fun nextFree(plan: List<Item>, minute: Int, step: Int = 30): Int {
        val last = plan.maxOfOrNull { it.end } ?: 0
        val now = -Math.floorDiv(-minute, step) * step
        return minOf(DAY - step, maxOf(last, now))
    }

    /**
     * Puts blocks into the free time of a plan, from [from] on: a block that starts in time already planned starts
     * when that is over (or is left out when nothing of it is left), one that runs into a planned block stops there. Nothing already planned changes, and nothing is joined: a
     * copied or template block stays its own block even next to one of the same path, so each can be ticked, moved and
     * timed on its own (as Google Calendar keeps two back to back events of one name).
     */
    fun placeFree(plan: List<Item>, blocks: List<Item>, from: Int): List<Item> {
        val out = plan.toMutableList()
        for (b in blocks.sortedBy { it.start }) {
            var start = maxOf(b.start, from)
            // A block that starts in planned time starts when that time is over, so a Dentist at 08:30 still leaves
            // the rest of School in, not none of it.
            while (true) start = out.firstOrNull { it.start <= start && start < it.end }?.end ?: break
            if (start >= b.end || start >= DAY) continue
            val next = out.filter { it.start > start }.fold(DAY) { m, p -> minOf(m, p.start) }
            val end = minOf(b.end, next)
            if (end - start < 15) continue
            out += b.copy(start = start, end = end, done = false)
        }
        return out.sortedBy { it.start }
    }

    /** Your usual day as blocks: each usual start on its half hour, for its usual length (30 minutes to 3 hours). */
    fun usualBlocks(usual: List<Pair<String, Int>>, lengthOf: (String) -> Int, step: Int = 30): List<Item> =
        usual.map { (path, minute) ->
            val start = Math.round(minute.toDouble() / step).toInt() * step
            val len = maxOf(step, minOf(180, Math.round(lengthOf(path).toDouble() / step).toInt() * step))
            Item(start, minOf(DAY, start + len), path, critical = false, done = false)
        }

    // ------------------------------------------------------------ Count goals

    /** A count goal from a Goal cell: "5 times a day", "5 times a day +1 a week from 2026-12-31". */
    data class CountGoal(val base: Int, val step: Int, val since: String?)

    private val COUNT = Regex(
        """^\s*(?:≥|>=)?\s*(\d+)\s*(?:times|x|×)\s*(?:a|per|/)?\s*day\b(?:.*?\+\s*(\d+)\s*(?:a|per|/|each)?\s*week)?(?:.*?\bfrom\s+(\d{4}-\d{2}-\d{2}))?""",
        RegexOption.IGNORE_CASE,
    )

    fun parseCount(cell: String): CountGoal? {
        val m = COUNT.find(cell) ?: return null
        val base = m.groupValues[1].toIntOrNull() ?: return null
        if (base <= 0) return null
        return CountGoal(base, m.groups[2]?.value?.toInt() ?: 0, m.groups[3]?.value)
    }

    /** How many it asks for on [date]: the base, plus the step for each whole week since its start. */
    fun countTarget(g: CountGoal, date: String): Int {
        if (g.step == 0 || g.since == null) return g.base
        val a = runCatching { java.time.LocalDate.parse(g.since).toEpochDay() }.getOrNull() ?: return g.base
        val b = runCatching { java.time.LocalDate.parse(date).toEpochDay() }.getOrNull() ?: return g.base
        if (b < a) return g.base
        return g.base + g.step * ((b - a) / 7).toInt()
    }

    fun formatCount(g: CountGoal): String =
        "${g.base} times a day" + (if (g.step != 0) " +${g.step} a week" else "") + (g.since?.let { " from $it" } ?: "")

    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val EDGE_DASH = Regex("""^-+|-+$""")

    /** The front matter key a path's count is kept under in the daily note: "Business/Outreach" → "outreach". */
    fun countKey(path: String): String {
        val leaf = TimePaths.cleanPath(path).split("/").last()
        return leaf.lowercase().replace(NOT_WORD, "-").replace(EDGE_DASH, "").ifEmpty { "count" }
    }

    // ------------------------------------------------------------ What the phone does with it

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
