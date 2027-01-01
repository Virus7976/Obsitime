package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths

/**
 * "Counts for": a path that also fills plan blocks of another path ("Cleaning" fills a "Daily tasks" block), from
 * the path table's `Counts for` column (core [PathRow.countsFor], [TimePaths.fillsBlock]). Plan kept, Review the
 * day and the plan bars all use the same rule. No Android in it.
 */
object CountsFor {
    /** The path rows in force now, set by the tracker each time they are read. Tests pass their own. */
    @Volatile var rows: Map<String, PathRow> = emptyMap()

    /** True when time on [entry] fills a block on [block]: the same path, under it, or listed in Counts for. */
    fun fills(entry: String, block: String, rows: Map<String, PathRow> = this.rows): Boolean = TimePaths.fillsBlock(entry, block, rows)

    /** [row] with [block] added to (or taken out of) its Counts for. Nothing changes when it is already so. */
    fun toggled(row: PathRow, block: String, on: Boolean): PathRow {
        val clean = TimePaths.cleanPath(block)
        if (clean.isEmpty()) return row
        val has = row.countsFor.any { TimePaths.keyOf(it) == TimePaths.keyOf(clean) }
        return when {
            on && !has -> row.copy(countsFor = row.countsFor + clean)
            !on && has -> row.copy(countsFor = row.countsFor.filterNot { TimePaths.keyOf(it) == TimePaths.keyOf(clean) })
            else -> row
        }
    }

    // ------------------------------------------------------------ Learned setup: "Cleaning filled Daily tasks"

    /** The other path has to cover at least this share of the block. */
    const val MOSTLY = 0.5

    /** And at least this many minutes of it, so a short block with a stray minute never asks. */
    const val MIN_MINUTES = 15

    /** The offer id as `declined-offers` keeps it: counts-for:<path>:<block>. */
    fun offerId(path: String, block: String) = "${SetupOffer.COUNTS_FOR}:${TimePaths.keyOf(path)}:${TimePaths.keyOf(block)}"

    /**
     * Evidence for "Cleaning filled Daily tasks. Count it?" on a missed block: one other path (not already counting
     * for it, not off the clock, not a parent of the block) covers at least [MOSTLY] of the block's window and
     * [MIN_MINUTES]. Checked again each time it would show, so it drops as soon as it stops being true (the block was
     * kept after all, the path now counts for it, or the offer was declined). [declined] answers from `declined-offers`;
     * declining the kind ("counts-for") mutes every offer of it.
     */
    fun evidence(
        block: DayReview.Block,
        day: Day?,
        rows: Map<String, PathRow> = this.rows,
        offClock: (String) -> Boolean = { false },
        declined: (String) -> Boolean = { false },
    ): SetupOffer? {
        if (block.status != DayReview.Status.MISSED || day == null) return null
        if (declined(SetupOffer.COUNTS_FOR)) return null
        val p = block.item
        val len = p.end - p.start
        if (len <= 0) return null
        val by = LinkedHashMap<String, Pair<String, Int>>()
        for (e in day.entries) {
            val path = e.shown
            if (fills(path, p.path, rows) || offClock(path)) continue
            // A parent of the block ("School" for a "School/Math" block) is too broad to count for it.
            if (TimePaths.isUnder(p.path, path)) continue
            val s = maxOf(p.start, e.start)
            val t = minOf(p.end, e.until)
            if (t <= s) continue
            val k = TimePaths.keyOf(path)
            by[k] = (by[k]?.first ?: path) to ((by[k]?.second ?: 0) + t - s)
        }
        val (path, minutes) = by.values.maxByOrNull { it.second } ?: return null
        if (minutes < MIN_MINUTES || minutes < len * MOSTLY) return null
        val id = offerId(path, p.path)
        if (declined(id)) return null
        return SetupOffer(id, SetupOffer.COUNTS_FOR, "${leaf(path)} filled ${leaf(p.path)}. Count it?", path = path, target = TimePaths.cleanPath(p.path))
    }

    private fun leaf(p: String) = TimePaths.leafOf(p).ifEmpty { p }
}
