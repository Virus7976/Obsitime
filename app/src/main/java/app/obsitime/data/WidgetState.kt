package app.obsitime.data

import app.obsi.core.time.TimePaths

/** One row of the Tasks widget's list. */
data class TaskRow(val path: String, val label: String, val parent: String, val favourite: Boolean, val running: Boolean)

/** What the 1×1 widget shows. */
data class OneTaskView(val path: String, val label: String, val running: Boolean)

/** What the Now widget shows: the running path, or the Start… button. */
data class NowView(val path: String?, val label: String, val startMs: Long)

/**
 * What the widgets show, with no Android in it so it can be tested. The widgets draw exactly this.
 */
object WidgetState {
    /** How long the Bad · OK · Good row stays on the Tasks widget after a stop. */
    const val RATE_MS = 2 * 60_000L

    /** The most rows a widget list holds (a list longer than a screen of rows helps no one). */
    const val MAX_ROWS = 30

    /**
     * The Tasks list: favourites, then recents (or as [TasksConfig.order] says), only under the chosen folder,
     * without archived paths, never one path twice. [top] is what Widget suggestions puts first ([WidgetPicks]):
     * up to [WidgetPicks.TOP] of it go after the widget's own list and before the rest, with the favourites-first
     * and most-likely orders (A to Z and Last used keep their own order). A widget of favourites only takes from
     * [top] only its favourites, so learning reorders them and adds nothing.
     */
    fun tasks(
        c: TasksConfig, favourites: List<String>, recents: List<String>, known: List<String>, running: String?,
        archived: Set<String> = emptySet(), lastUsed: List<String> = emptyList(), top: List<String> = emptyList(),
    ): List<TaskRow> {
        val inFolder = { p: String -> c.folder.isBlank() || TimePaths.isUnder(p, c.folder) }
        val favKeys = favourites.map { TimePaths.keyOf(it) }.toSet()
        val ok = { p: String -> inFolder(p) && TimePaths.keyOf(p) !in archived }
        val favs = favourites.filter(ok)
        val rest = if (c.withRecents) (recents.filter(ok) + if (c.folder.isNotBlank()) known.filter(ok).sortedBy { it.lowercase() } else emptyList()) else emptyList()
        val ordered = when (c.order) {
            "recent" -> {
                val rank = recents.mapIndexed { i, p -> TimePaths.keyOf(p) to i }.toMap()
                if (c.withRecents) recents.filter(ok) + favs + rest
                else favs.sortedBy { rank[TimePaths.keyOf(it)] ?: Int.MAX_VALUE }
            }
            "last" -> {
                val rank = lastUsed.mapIndexed { i, p -> TimePaths.keyOf(p) to i }.toMap()
                val pool = (favs + rest).distinctBy { TimePaths.keyOf(it) }
                val used = lastUsed.filter(ok).filter { u -> c.withRecents || TimePaths.keyOf(u) in favKeys }
                (used + pool.sortedBy { rank[TimePaths.keyOf(it)] ?: Int.MAX_VALUE })
            }
            "name" -> (favs + rest).sortedBy { it.lowercase() }
            else -> favs + rest
        }
        // Your own list goes first, in your order. Archived paths and paths outside the folder stay out.
        val mine = c.pinned.filter(ok)
        val lead = if (c.order != "favourites" && c.order != "recent") emptyList()
        else top.filter(ok).filter { c.withRecents || TimePaths.keyOf(it) in favKeys }.take(WidgetPicks.TOP)
        val paths = (if (mine.isEmpty()) lead + ordered else mine + if (c.withRecents) lead + ordered else emptyList())
            .distinctBy { TimePaths.keyOf(it) }.take(MAX_ROWS)
        return paths.map { p ->
            TaskRow(
                path = p,
                label = TimePaths.leafOf(p).ifEmpty { p },
                parent = TimePaths.parentOf(p),
                favourite = TimePaths.keyOf(p) in favKeys,
                running = running != null && TimePaths.keyOf(running) == TimePaths.keyOf(p),
            )
        }
    }

    /** The 1×1 widget for [path]: its short name, and whether it (or a path under it) runs now. */
    fun oneTask(path: String, running: String?): OneTaskView =
        OneTaskView(path, short(TimePaths.leafOf(path).ifEmpty { path }), running != null && TimePaths.isUnder(running, path))

    /** The Now widget. */
    fun now(running: String?, startMs: Long): NowView =
        if (running == null) NowView(null, "Start…", 0L) else NowView(running, running, startMs)

    /**
     * True while the Tasks widget shows Bad · OK · Good for the last stop. Not once the entry has a rating, from
     * anywhere: the widget, the notice, the app or Obsidian. [day] is today's day as read from the vault.
     */
    fun showRate(last: LastStop?, nowMs: Long, day: app.obsi.core.time.Day? = null): Boolean =
        last != null && last.rated == null && nowMs - last.at in 0 until RATE_MS &&
            (day == null || day.date != last.date || day.entries.firstOrNull { it.id == last.id }?.entry?.rating == null)

    /** When the rating row should go, or null when it is not shown. */
    fun rateEndsAt(last: LastStop?, nowMs: Long, day: app.obsi.core.time.Day? = null): Long? =
        if (showRate(last, nowMs, day)) last!!.at + RATE_MS else null

    /** A name that fits a 1×1 cell: up to 10 characters, cut with "…". */
    fun short(name: String, max: Int = 10): String = if (name.length <= max) name else name.take(max - 1).trimEnd() + "…"

    /**
     * The Now widget's quick starts, at most [n], as Widget suggestions says ([mode], [WidgetPicks]):
     * Learn from me and Recent put [top] first, then favourites, then recents; My pinned paths puts your favourites
     * first, then what you likely do at this hour ([next]), then recents. Never what runs, never archived, each once.
     */
    fun quick(
        favourites: List<String>, next: List<String>, recents: List<String>, running: String?, archived: Set<String> = emptySet(), n: Int = 4,
        mode: String = WidgetPicks.PINNED, top: List<String> = emptyList(),
    ): List<String> {
        val runKey = running?.let { TimePaths.keyOf(it) }
        val order = if (WidgetPicks.of(mode) == WidgetPicks.PINNED) favourites + next + recents else top + favourites + recents
        return order
            .filter { TimePaths.keyOf(it).let { k -> k.isNotEmpty() && k != runKey && k !in archived } }
            .distinctBy { TimePaths.keyOf(it) }
            .take(n)
    }

    /** The widget id's own request codes, so no two buttons share a PendingIntent. */
    fun code(widgetId: Int, slot: Int): Int = 50_000 + (widgetId and 0xffff) * 16 + (slot and 15)
}
