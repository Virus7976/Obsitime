package app.obsitime.data

import app.obsi.core.time.Lines
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeFrontmatter
import app.obsi.core.time.TimePaths
import java.time.DayOfWeek

/**
 * Day templates: named plans ("School day", "Weekend") you apply to any day with one tap, and that can stand in for a
 * weekday (Mon to Fri = School day). Copied from the planners that do this well: Structured saves a day as a template
 * and drops it on another day; Tiimo keeps routines you place on a day; Google Calendar's weekly view lets you fill a
 * week; and Sunsama only ever adds into free time, never over what you planned. Like them, applying never joins blocks
 * and never writes a day you did not tap, unless you turn on Fill empty days by themselves.
 *
 * Kept in the shared settings note (Obsi/ObsiTime/ObsiTime.md) so Hours can read them too, as a section after the path
 * table, in the same plan lines Hours writes in a daily note:
 *
 *   ## Day templates
 *
 *   ### School day
 *   Days: Mon, Tue, Wed, Thu, Fri
 *   - [ ] 08:30 – 15:00 **School** #critical
 *   - [ ] 16:00 – 17:00 **Gym**
 *
 * Hours reads only the front matter and the first table with a Path column, so this section is ignored there and
 * never breaks its parse. The section ends at the first line that is not a heading, a Days line, a plan line or blank,
 * so a path table Hours adds later (at the end of the file) is never taken in or rewritten. No Android in it.
 */
object DayTemplates {
    data class Template(val name: String, val blocks: List<Plan.Item>, val days: Set<DayOfWeek> = emptySet())

    const val HEADING = "## Day templates"
    private val SECTION = Regex("""^##\s+day templates\s*$""", RegexOption.IGNORE_CASE)
    private val NAME = Regex("""^###\s+(.+?)\s*$""")
    private val DAYS = Regex("""^days\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val WEEKDAYS = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")

    // ------------------------------------------------------------ Reading and writing the note

    /** The lines the section covers, [first, last], or null when the note has none. */
    fun region(l: Lines): IntArray? {
        val h = (0 until l.length).firstOrNull { SECTION.matches(l[it].trim()) } ?: return null
        var last = h
        var i = h + 1
        while (i < l.length) {
            val t = l[i].removeSuffix("\r").trim()
            val ours = t.isEmpty() || NAME.matches(t) || DAYS.matches(t) || Plan.line(t) != null
            if (!ours) break
            if (t.isNotEmpty()) last = i
            i++
        }
        return intArrayOf(h, last)
    }

    /** The templates in a settings note's text, in their order. Empty when there are none. */
    fun parse(text: String): List<Template> {
        val l = Lines(text)
        val r = region(l) ?: return emptyList()
        val out = ArrayList<Template>()
        var name: String? = null
        var days = emptySet<DayOfWeek>()
        val lines = ArrayList<String>()
        fun flush() {
            val n = name ?: return
            // Through Plan.parse, so a block typed with no end gets one as it does in a daily note.
            val blocks = Plan.parse((listOf("%% hours-plan %%") + lines + "%% /hours-plan %%").joinToString("\n"))
                .map { it.copy(done = false) }
            if (out.none { same(it.name, n) }) out += Template(n, blocks, days)
        }
        for (i in r[0] + 1..r[1]) {
            val t = l[i].removeSuffix("\r").trim()
            val n = NAME.find(t)
            val d = DAYS.find(t)
            when {
                n != null -> { flush(); name = cleanName(n.groupValues[1]); days = emptySet(); lines.clear() }
                d != null -> if (name != null) days = parseDays(d.groupValues[1])
                name != null && t.isNotEmpty() -> lines += t
            }
        }
        flush()
        return out.filter { it.name.isNotEmpty() }
    }

    /** "Mon, Tue, Fri" (any case, any separator, full names too) as weekdays. */
    fun parseDays(s: String): Set<DayOfWeek> =
        s.split(Regex("""[\s,;/]+""")).mapNotNull { w ->
            val k = w.trim().lowercase().take(3)
            WEEKDAYS.indexOf(k).takeIf { it >= 0 }?.let { DayOfWeek.of(it + 1) }
        }.toSortedSet()

    fun formatDays(days: Set<DayOfWeek>): String =
        days.sorted().joinToString(", ") { WEEKDAYS[it.value - 1].replaceFirstChar(Char::uppercase) }

    /** The section's lines for [templates]: heading, then each template's name, days and blocks. */
    fun sectionLines(templates: List<Template>): List<String> {
        val out = arrayListOf(HEADING)
        for (t in templates) {
            out += ""
            out += "### ${t.name}"
            if (t.days.isNotEmpty()) out += "Days: ${formatDays(t.days)}"
            t.blocks.sortedBy { it.start }.forEach { out += Plan.formatLine(it.copy(done = false)) }
        }
        return out
    }

    /**
     * The note with its templates set to [templates]: the section is replaced where it is, or added at the end (after a
     * blank line). With none left the section goes. Nothing else changes.
     */
    fun write(text: String, templates: List<Template>): String {
        val l = Lines(text)
        val r = region(l)
        val body = if (templates.isEmpty()) emptyList() else sectionLines(templates)
        if (r != null) {
            l.remove(r[0], r[1] - r[0] + 1)
            // Taking the section out leaves no doubled blank line behind.
            if (body.isEmpty()) {
                if (r[0] < l.length && l[r[0]].trim().isEmpty() && r[0] > 0 && l[r[0] - 1].trim().isEmpty()) l.remove(r[0], 1)
            } else l.insert(r[0], body)
            return l.toString()
        }
        if (body.isEmpty()) return text
        val fm = TimeFrontmatter.fmRange(l)
        var at = l.length
        while (at > 0 && l[at - 1].trim().isEmpty()) at--
        if (fm != null && at <= fm[1] + 1) at = fm[1] + 1
        val lead = if (at > 0) listOf("") else emptyList()
        l.insert(at, lead + body)
        val out = l.toString()
        return if (out.endsWith("\n")) out else out + "\n"
    }

    /** True when [next] changes nothing but the templates section (the check before every write of the settings note). */
    fun onlyTemplatesChanged(old: String, next: String): Boolean {
        fun strip(t: String): List<String> {
            val l = Lines(t)
            val r = region(l)
            return l.lines.filterIndexed { i, _ -> r == null || i < r[0] || i > r[1] }
                .map { it.removeSuffix("\r") }.filter { it.trim().isNotEmpty() }
        }
        return strip(old) == strip(next)
    }

    // ------------------------------------------------------------ Changing the list

    /** A name as it is kept: one line, no heading marks, at most 40 characters. */
    fun cleanName(s: String): String = s.replace(Regex("""[\r\n]+"""), " ").trim().trimStart('#').trim().take(40).trim()

    fun same(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)

    /** Why [name] cannot be used (empty, or another template has it), or null when it can. */
    fun nameProblem(templates: List<Template>, name: String, except: String? = null): String? {
        val n = cleanName(name)
        if (n.isEmpty()) return "Give it a name"
        templates.firstOrNull { same(it.name, n) && (except == null || !same(it.name, except)) }?.let { return "You already have ${it.name}" }
        return null
    }

    /** A day's plan as a template's blocks: unticked, in time order, cut at midnight. */
    fun blocksOf(plan: List<Plan.Item>): List<Plan.Item> =
        plan.map { it.copy(done = false, path = TimePaths.cleanPath(it.path), end = minOf(it.end, TimeDates.DAY)) }
            .filter { it.path.isNotEmpty() && it.end > it.start }.sortedBy { it.start }

    /** Saves [plan] as [name]: a new template, or the one with that name replaced (keeping its days). */
    fun save(templates: List<Template>, name: String, plan: List<Plan.Item>): List<Template> {
        val n = cleanName(name)
        val old = templates.firstOrNull { same(it.name, n) }
        val t = Template(old?.name ?: n, blocksOf(plan), old?.days ?: emptySet())
        return if (old == null) templates + t else templates.map { if (it === old) t else it }
    }

    fun rename(templates: List<Template>, from: String, to: String): List<Template> =
        templates.map { if (same(it.name, from)) it.copy(name = cleanName(to)) else it }

    fun remove(templates: List<Template>, name: String): List<Template> = templates.filterNot { same(it.name, name) }

    /** Gives [name] the weekdays [days]; a weekday has one default, so it leaves any other template. */
    fun setDays(templates: List<Template>, name: String, days: Set<DayOfWeek>): List<Template> =
        templates.map { if (same(it.name, name)) it.copy(days = days.toSortedSet()) else it.copy(days = it.days - days) }

    // ------------------------------------------------------------ Applying

    /** The template that stands in for [date]'s weekday, or null. */
    fun defaultFor(templates: List<Template>, date: String): Template? {
        val wd = TimeDates.parseYmd(date)?.dayOfWeek ?: return null
        return templates.firstOrNull { wd in it.days }
    }

    /** "Monday" for [date]: the words of "Same as last Monday". */
    fun weekdayName(date: String): String =
        TimeDates.parseYmd(date)?.dayOfWeek?.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()) ?: ""

    /**
     * [blocks] on a day that has [plan]. Into free time only (from minute [from], so on today nothing lands in the
     * past), or with [replace] in place of what is planned from [from] on: blocks that are over stay, the rest go.
     * Never joins blocks, never ticks one.
     */
    fun apply(plan: List<Plan.Item>, blocks: List<Plan.Item>, from: Int, replace: Boolean): List<Plan.Item> {
        val fresh = blocks.map { it.copy(done = false) }
        if (!replace) return Plan.placeFree(plan, fresh, from)
        // What is over (or running) before [from] stays; the template fills the rest.
        val kept = plan.filter { it.start < from }.map { if (it.end > from) it.copy(end = from) else it }.filter { it.end > it.start }
        return Plan.placeFree(kept, fresh, from)
    }

    /** How many blocks [apply] would add: the row's count, and zero hides the row. */
    fun adds(plan: List<Plan.Item>, blocks: List<Plan.Item>, from: Int): Int = apply(plan, blocks, from, false).size - plan.size

    /**
     * A week (or any days) from templates: each day in [dates] gets [template], or with null its weekday's default
     * (a day with no default is left out). [fromOf] gives each day's first free minute (now on today, 0 ahead). Only days
     * that change are in the result.
     */
    fun applyWeek(
        plans: Map<String, List<Plan.Item>>,
        dates: List<String>,
        templates: List<Template>,
        template: Template?,
        replace: Boolean,
        fromOf: (String) -> Int,
    ): Map<String, List<Plan.Item>> {
        val out = LinkedHashMap<String, List<Plan.Item>>()
        for (d in dates) {
            val t = template ?: defaultFor(templates, d) ?: continue
            val before = plans[d].orEmpty()
            val next = apply(before, t.blocks, fromOf(d), replace)
            if (next != before) out[d] = next
        }
        return out
    }

    /**
     * The dates "Fill empty days by themselves" should fill: [dates] from [today] on, not in [filled] (a day once
     * filled, or emptied by hand afterwards, is never filled again), read (in [plans]) with nothing planned, and with
     * a default that has blocks.
     */
    fun toAutoFill(plans: Map<String, List<Plan.Item>>, dates: List<String>, today: String, filled: Collection<String>, templates: List<Template>): List<String> =
        dates.filter { d -> d >= today && d !in filled && plans[d]?.isEmpty() == true && defaultFor(templates, d)?.blocks?.isNotEmpty() == true }

    /** [filled] with [added], keeping only yesterday on, so the list never grows. */
    fun keepFilled(filled: List<String>, added: Collection<String>, today: String): List<String> {
        val from = TimeDates.addDays(today, -1)
        return (filled + added).distinct().filter { it >= from }.sorted()
    }
}
