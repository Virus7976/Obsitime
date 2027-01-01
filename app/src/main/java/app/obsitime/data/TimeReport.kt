package app.obsitime.data

import app.obsi.core.time.TimeOffClock
import app.obsi.core.export.ExportDoc
import app.obsi.core.time.Entry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A report of a day, a week, a month or any dates: what was tracked, the totals per top-level path ("area") and
 * per full path, by tag, by day (or each entry, for one day), and how much of the rated time was good. Pure, so
 * every number is tested without a phone. Written as Markdown for Obsidian ([markdown]) and as a document the
 * core kit turns into a PDF ([doc]).
 *
 * Only finished entries count: one running now has no end yet, so it waits for the next report.
 */
object TimeReport {
    /** One row of a total: a name, its minutes, and its share of the whole (0 to 100). */
    data class Total(val name: String, val minutes: Int, val share: Int)

    /** One entry as the report shows it. */
    data class Line(val date: String, val start: Int, val end: Int, val path: String, val rating: Int?, val note: String)

    data class Summary(
        val from: String,
        val to: String,
        val total: Int,
        /** Days with any time tracked. */
        val trackedDays: Int,
        /** Days in the range. */
        val days: Int,
        val byArea: List<Total>,
        val byPath: List<Total>,
        val byTag: List<Total>,
        /** Every day of the range with its minutes (no days when the range is longer than [MAX_DAY_ROWS]). */
        val byDay: List<Pair<String, Int>>,
        val good: Int,
        val rated: Int,
        val entries: List<Line>,
        /** Each goal in the range, when the report was made with them ([GoalLine]). */
        val goals: List<GoalLine> = emptyList(),
        /** Minutes rounded to this step (Settings › Storage › Round times, when it covers exports); 1 = exact. */
        val step: Int = 1,
        /** The money for the range when some path has a rate, else null (no money shown anywhere). */
        val amount: Double? = null,
        /** Money per path, by the names in [byPath]; only those with a rate. */
        val amounts: Map<String, Double> = emptyMap(),
        /** Money per area, by the names in [byArea] (an area and a path can share a name: "Work" and "Work"). */
        val areaAmounts: Map<String, Double> = emptyMap(),
    ) {
        val isDay: Boolean get() = from == to
        val isEmpty: Boolean get() = total == 0
    }

    /** One goal in the report: "Reading · 30m a day · 11h of 15h · Hit 18 of 30 days". */
    data class GoalLine(val path: String, val goal: String, val done: Int, val target: Int, val hits: String)

    /** A range longer than this (a year) lists no row per day: the areas and paths say it better. */
    const val MAX_DAY_ROWS = 62

    /** Rated 4 or 5 counts as good, as Review counts it. */
    private fun good(r: Int?) = r != null && r >= 4

    fun percent(part: Int, whole: Int): Int = if (whole <= 0) 0 else Math.round(part * 100.0 / whole).toInt().coerceIn(0, 100)

    /** Hours with two decimals, for invoices and sheets: "12.07". */
    fun hours(min: Int): String = "%.2f".format(Locale.ROOT, min / 60.0)

    /**
     * The summary of [entries] between [from] and [to] (both included; null = from the first or to the last entry).
     * Paths go through [resolve] (old names count under their new ones).
     */
    fun summarize(
        entries: List<Entry>, from: String?, to: String?, resolve: (String) -> String = { it }, clock: TimeOffClock.Clock = OffClock.current,
        rows: Map<String, PathRow> = emptyMap(), step: Int = 1,
    ): Summary {
        val done = entries.filter { it.end != null && (from == null || it.date >= from) && (to == null || it.date <= to) }
            .map { it.copy(path = TimePaths.cleanPath(resolve(it.path))) }
            // Off the clock (sleep, #off): it never counts in a report.
            .filterNot { clock.isOff(it.path, it.note) }
            .sortedWith(compareBy({ it.date }, { it.start }))
        val a = from ?: done.firstOrNull()?.date ?: TimeDates.ymd(LocalDate.now())
        val b = to ?: done.lastOrNull()?.date ?: a
        fun min(e: Entry) = ((e.end ?: e.start) - e.start).coerceAtLeast(0)
        // Rounding goes by path: each path's time is rounded once, and areas and the total add those up, so a
        // table always adds up (and so does an invoice). With step 1 this is the exact time.
        val exactByPath = LinkedHashMap<String, Int>()
        val pathName = HashMap<String, String>()
        for (e in done) {
            val k = e.path.lowercase()
            pathName.putIfAbsent(k, e.path)
            exactByPath[k] = (exactByPath[k] ?: 0) + min(e)
        }
        val named = exactByPath.mapKeys { pathName.getValue(it.key) }
        val roundedByPath = exactByPath.mapValues { Rounding.round(it.value, step) }
        val total = if (step <= 1) done.sumOf { min(it) } else roundedByPath.values.sum()

        // Names keep the first way they were written; counting goes by the lower-case key.
        fun totals(keys: (Entry) -> List<String>): List<Total> {
            val sum = LinkedHashMap<String, Int>()
            val shown = HashMap<String, String>()
            for (e in done) for (k in keys(e)) {
                val key = k.lowercase()
                shown.putIfAbsent(key, k)
                sum[key] = (sum[key] ?: 0) + min(e)
            }
            return sum.entries.filter { it.value > 0 }
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { Total(shown.getValue(it.key), it.value, percent(it.value, total)) }
        }
        // The same, built from the rounded paths: [group] names what a path counts under.
        fun roundedTotals(group: (String) -> String): List<Total> {
            val sum = LinkedHashMap<String, Int>()
            val shown = HashMap<String, String>()
            for ((k, m) in roundedByPath) {
                val name = group(pathName.getValue(k))
                val g = name.lowercase()
                shown.putIfAbsent(g, name)
                sum[g] = (sum[g] ?: 0) + m
            }
            return sum.entries.filter { it.value > 0 }
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { Total(shown.getValue(it.key), it.value, percent(it.value, total)) }
        }
        fun areaOf(p: String) = TimePaths.segments(p).firstOrNull() ?: "(no path)"
        // Money only when some path has a rate: per path, per area and in all, from the same rounded time.
        val hasRate = Money.any(rows)
        val amounts = LinkedHashMap<String, Double>()
        val areaAmounts = LinkedHashMap<String, Double>()
        if (hasRate) {
            for (p in named.keys) if (Money.rateOf(p, rows) != null) amounts[p] = Money.amount(mapOf(p to named.getValue(p)), rows, step)
            for ((_, paths) in named.keys.groupBy { areaOf(it).lowercase() }) {
                if (paths.none { Money.rateOf(it, rows) != null }) continue
                areaAmounts[areaOf(paths.first())] = Money.amount(named.filterKeys { it in paths }, rows, step)
            }
        }

        val byDate = done.groupBy { it.date }.mapValues { (_, l) -> l.sumOf { min(it) } }
        val length = TimeDates.daysBetween(a, b) + 1
        val byDay = if (length > MAX_DAY_ROWS) emptyList() else (0 until length).map { i -> TimeDates.addDays(a, i).let { d -> d to (byDate[d] ?: 0) } }
        return Summary(
            from = a, to = b, total = total,
            trackedDays = byDate.count { it.value > 0 },
            days = length,
            byArea = if (step <= 1) totals { e -> listOf(areaOf(e.path)) } else roundedTotals(::areaOf),
            byPath = if (step <= 1) totals { e -> listOf(e.path.ifEmpty { "(no path)" }) } else roundedTotals { it.ifEmpty { "(no path)" } },
            byTag = totals { e -> Export.tagsIn(e.note) }.map { it.copy(minutes = Rounding.round(it.minutes, step)) }.filter { it.minutes > 0 },
            byDay = byDay.map { (d, m) -> d to Rounding.round(m, step) },
            good = done.filter { good(it.rating) }.sumOf { min(it) },
            rated = done.filter { it.rating != null }.sumOf { min(it) },
            entries = done.map { Line(it.date, it.start, it.end ?: it.start, it.path, it.rating, it.note) },
            step = step,
            amount = if (hasRate) Money.amount(named, rows, step) else null,
            amounts = amounts,
            areaAmounts = areaAmounts,
        )
    }

    /** The money for a total row, by its name ("Work", "Work/Acme"; [area] for a By area row), or null when it has no rate. */
    fun amountOf(s: Summary, name: String, area: Boolean = false): Double? {
        val m = if (area) s.areaAmounts else s.amounts
        return m[name] ?: m.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
    }

    // ------------------------------------------------------------ Words

    private fun fmt(p: String, locale: Locale) = DateTimeFormatter.ofPattern(p, locale)

    /** "Sat 19 Dec 2026", "14 to 20 Dec 2026", "28 Nov to 4 Dec 2026", "1 Dec 2025 to 3 Jan 2026". */
    fun span(from: String, to: String, locale: Locale = Locale.getDefault()): String {
        val a = LocalDate.parse(from)
        val b = LocalDate.parse(to)
        return when {
            a == b -> a.format(fmt("EEE d MMM yyyy", locale))
            a.year != b.year -> a.format(fmt("d MMM yyyy", locale)) + " to " + b.format(fmt("d MMM yyyy", locale))
            a.month != b.month -> a.format(fmt("d MMM", locale)) + " to " + b.format(fmt("d MMM yyyy", locale))
            a.dayOfMonth == 1 && b.dayOfMonth == b.lengthOfMonth() -> a.format(fmt("MMMM yyyy", locale))
            else -> "${a.dayOfMonth} to " + b.format(fmt("d MMM yyyy", locale))
        }
    }

    fun title(s: Summary, locale: Locale = Locale.getDefault()) = "Time, " + span(s.from, s.to, locale)

    /** The one line under the title: "42h 10m tracked on 6 of 7 days, 7h 2m a day. 64% of rated time was good." */
    fun lead(s: Summary): String {
        if (s.isEmpty) return "Nothing tracked in these dates."
        val sb = StringBuilder(TimeDates.duration(s.total)).append(" tracked")
        if (!s.isDay) {
            sb.append(" on ").append(s.trackedDays).append(" of ").append(s.days).append(if (s.days == 1) " day" else " days")
            if (s.trackedDays > 1) sb.append(", ").append(TimeDates.duration(s.total / s.trackedDays)).append(" a day")
        }
        sb.append('.')
        if (s.amount != null) sb.append(' ').append(Money.format(s.amount)).append(" billable.")
        if (s.rated > 0) sb.append(' ').append(percent(s.good, s.rated)).append("% of rated time was good.")
        if (s.step > 1) sb.append(" Rounded to ").append(s.step).append(" min.")
        return sb.toString()
    }

    private fun dayName(d: String, locale: Locale) = LocalDate.parse(d).format(fmt("EEE d MMM", locale))

    private fun clock(m: Int) = TimeDates.hhmm(m % (24 * 60))

    /** A cell of a Markdown table: no pipes or line breaks to break the row. */
    fun cell(s: String): String = s.replace("\\", "\\\\").replace("|", "\\|").replace(Regex("[\r\n]+"), " ").trim()

    /** A tag written so Obsidian does not take it as a tag of the report itself. */
    private fun tagCell(t: String) = "`#$t`"

    // ------------------------------------------------------------ Markdown

    /**
     * The report as an Obsidian note: front matter (from, to, tracked, hours), the title, the lead line, then tables
     * for areas, paths, tags, and days (or each entry, for one day).
     */
    fun markdown(s: Summary, locale: Locale = Locale.getDefault()): String = buildString {
        append("---\n")
        append("tags:\n  - obsitime\n  - time-report\n")
        append("from: ").append(s.from).append('\n')
        append("to: ").append(s.to).append('\n')
        append("tracked: \"").append(TimeDates.duration(s.total)).append("\"\n")
        append("hours: ").append(hours(s.total)).append('\n')
        if (s.rated > 0) append("good: ").append(percent(s.good, s.rated)).append('\n')
        if (s.amount != null) append("amount: ").append(Money.plain(s.amount)).append('\n')
        append("---\n\n")
        append("# ").append(title(s, locale)).append("\n\n")
        append(lead(s)).append('\n')
        if (s.isEmpty) return@buildString

        fun table(heading: String, first: String, rows: List<Total>, area: Boolean = false, name: (String) -> String = { cell(it) }) {
            if (rows.isEmpty()) return
            append("\n## ").append(heading).append("\n\n")
            // A Money column only when some path has a rate.
            val money = s.amount != null
            append("| ").append(first).append(" | Time | Hours | Share |").append(if (money) " Money |" else "").append('\n')
            append("| --- | ---: | ---: | ---: |").append(if (money) " ---: |" else "").append('\n')
            for (r in rows) {
                append("| ").append(name(r.name)).append(" | ").append(TimeDates.duration(r.minutes)).append(" | ").append(hours(r.minutes)).append(" | ").append(r.share).append("% |")
                if (money) append(' ').append(amountOf(s, r.name, area)?.let { Money.format(it, locale) }.orEmpty()).append(" |")
                append('\n')
            }
            append("| **Total** | **").append(TimeDates.duration(s.total)).append("** | **").append(hours(s.total)).append("** | |")
            if (money) append(" **").append(Money.format(s.amount!!, locale)).append("** |")
            append('\n')
        }
        table("By area", "Area", s.byArea, area = true)
        // With one level only, the paths say the same as the areas.
        if (s.byPath.map { it.name.lowercase() } != s.byArea.map { it.name.lowercase() }) table("By path", "Path", s.byPath)

        if (s.goals.isNotEmpty()) {
            append("\n## Goals\n\n| Path | Goal | Done | Days |\n| --- | --- | ---: | --- |\n")
            for (g in s.goals) append("| ").append(cell(g.path)).append(" | ").append(cell(g.goal)).append(" | ")
                .append(if (g.target > 0) "${TimeDates.duration(g.done)} of ${TimeDates.duration(g.target)}" else "").append(" | ").append(cell(g.hits)).append(" |\n")
        }

        if (s.byTag.isNotEmpty()) {
            append("\n## By tag\n\n| Tag | Time | Share |\n| --- | ---: | ---: |\n")
            for (t in s.byTag) append("| ").append(tagCell(cell(t.name))).append(" | ").append(TimeDates.duration(t.minutes)).append(" | ").append(t.share).append("% |\n")
        }

        if (s.isDay) {
            append("\n## Entries\n\n| Start | End | Time | Path | Rating | Note |\n| --- | --- | ---: | --- | --- | --- |\n")
            for (e in s.entries) {
                append("| ").append(clock(e.start)).append(" | ").append(clock(e.end)).append(" | ").append(TimeDates.duration(e.end - e.start))
                    .append(" | ").append(cell(e.path)).append(" | ").append(e.rating?.let { Export.ratingWord(it) }.orEmpty())
                    .append(" | ").append(cell(e.note.replace(Regex("""(^|\s)#(?=[\p{L}\p{N}_])"""), "$1"))).append(" |\n")
            }
        } else if (s.byDay.isNotEmpty()) {
            append("\n## By day\n\n| Day | Time | Hours |\n| --- | ---: | ---: |\n")
            for ((d, m) in s.byDay) append("| ").append(dayName(d, locale)).append(" | ").append(if (m > 0) TimeDates.duration(m) else "").append(" | ").append(if (m > 0) hours(m) else "").append(" |\n")
        }
    }

    // ------------------------------------------------------------ PDF (through the core kit)

    /** The report as a neutral document: the kit's PDF writer lays it out. */
    fun doc(s: Summary, locale: Locale = Locale.getDefault()): ExportDoc {
        val blocks = ArrayList<ExportDoc.Block>()
        fun list(heading: String, rows: List<Total>, money: Boolean = true, area: Boolean = false, name: (String) -> String = { it }) {
            if (rows.isEmpty()) return
            blocks += ExportDoc.Block.Heading(heading)
            for (r in rows) blocks += ExportDoc.Block.Bullet("${name(r.name)}:  ${TimeDates.duration(r.minutes)}  (${r.share}%, ${hours(r.minutes)} h)" +
                (amountOf(s, r.name, area)?.takeIf { money }?.let { "  ${Money.format(it, locale)}" } ?: ""))
        }
        if (!s.isEmpty) {
            list("By area", s.byArea, area = true)
            if (s.byPath.map { it.name.lowercase() } != s.byArea.map { it.name.lowercase() }) list("By path", s.byPath) { it.replace("/", " / ") }
            if (s.goals.isNotEmpty()) {
                blocks += ExportDoc.Block.Heading("Goals")
                for (g in s.goals) {
                    val parts = listOf(if (g.target > 0) "${TimeDates.duration(g.done)} of ${TimeDates.duration(g.target)}" else "", g.hits).filter { it.isNotEmpty() }
                    blocks += ExportDoc.Block.Bullet("${g.path.replace("/", " / ")}:  ${g.goal}" + if (parts.isEmpty()) "" else "  (" + parts.joinToString(", ") + ")")
                }
            }
            list("By tag", s.byTag, money = false) { "#$it" }
            if (s.isDay) {
                blocks += ExportDoc.Block.Heading("Entries")
                for (e in s.entries) {
                    val extra = listOfNotNull(e.rating?.let { Export.ratingWord(it) }, e.note.takeIf { it.isNotBlank() }).joinToString(", ")
                    blocks += ExportDoc.Block.Bullet("${clock(e.start)} to ${clock(e.end)}  ${e.path.replace("/", " / ")}  (${TimeDates.duration(e.end - e.start)})" + if (extra.isNotEmpty()) ". $extra" else "")
                }
            } else if (s.byDay.isNotEmpty()) {
                blocks += ExportDoc.Block.Heading("By day")
                for ((d, m) in s.byDay) blocks += ExportDoc.Block.Bullet("${dayName(d, locale)}:  " + if (m > 0) TimeDates.duration(m) else "nothing")
            }
        }
        return ExportDoc(
            title = title(s, locale),
            site = "ObsiTime",
            kind = "time-report",
            app = "ObsiTime",
            summary = lead(s),
            blocks = blocks,
            tags = listOf("obsitime", "time-report"),
        )
    }
}
