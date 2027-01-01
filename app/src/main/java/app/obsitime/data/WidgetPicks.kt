package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.NextPaths
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths
import java.time.Instant
import java.time.ZoneId

/**
 * What the Now and Tasks widgets suggest (Settings › Widgets › Widget suggestions), with no Android in it.
 *
 * Learn from me ranks your paths fresh for the minute the widget is drawn, like a launcher's app predictions:
 * each past entry of the last two weeks votes ([NextPaths]), more when it started near this time of day, more on
 * the same weekday, more when it came straight after what runs or what you just stopped, and less as it ages. The
 * widget is drawn again at every half hour ([nextTickMs]), so the list moves with the clock and not only on a tap.
 */
object WidgetPicks {
    const val LEARN = "learn"
    const val PINNED = "pinned"
    const val RECENT = "recent"

    /** Settings › Widgets: (value kept, words on screen). */
    val CHOICES = listOf(LEARN to "Learn from me", PINNED to "My pinned paths", RECENT to "Recent")

    /** The one sentence under the row. */
    fun words(mode: String): String = when (of(mode)) {
        PINNED -> "Your favourites, in the order you set, and nothing moves on its own."
        RECENT -> "What you used last comes first."
        else -> "What you usually start at this time and day, and after what you just did, comes first."
    }

    /** An unknown or empty value reads as [LEARN]. */
    fun of(mode: String): String = if (mode == PINNED || mode == RECENT) mode else LEARN

    /** How many suggested paths go on top of a Tasks widget's list. */
    const val TOP = 4

    /** The widgets are drawn again at every slot of this many minutes on the clock (:00 and :30). */
    const val SLOT = 30

    /** "Straight after": what was stopped this many minutes ago or less still steers what comes next. */
    const val AFTER_MIN = 30

    /** What the ranking treats as just done: what runs, else the last stop when it was at most [AFTER_MIN] ago. */
    fun after(running: String?, last: LastStop?, nowMs: Long): String? =
        running ?: last?.takeIf { nowMs - it.at in 0..AFTER_MIN * 60_000L }?.path

    /** The last two weeks as read, with today as it is now (a start or a stop since the last full read). */
    fun withToday(days: List<Day>, today: Day?): List<Day> =
        if (today == null) days else days.filter { it.date != today.date } + today

    /** Learn from me: the paths ranked for [minute] of [date], never [running]. */
    fun learned(
        days: List<Day>, date: String, minute: Int, rows: Map<String, PathRow>, running: String?, after: String?, limit: Int = 6,
    ): List<String> = NextPaths.rank(days, date, minute, rows, limit = limit, exclude = listOfNotNull(running), after = after)

    /** Recent: the paths by when each last started, newest first, never [running] nor an archived one. */
    fun lastUsed(days: List<Day>, running: String?, rows: Map<String, PathRow> = emptyMap(), limit: Int = 6): List<String> {
        val runKey = running?.let { TimePaths.keyOf(it) }
        return days.flatMap { d -> d.entries.map { Triple(d.date, it.start, it.shown) } }
            .sortedWith(compareByDescending<Triple<String, Int, String>> { it.first }.thenByDescending { it.second })
            .map { it.third }
            .filter { p -> TimePaths.keyOf(p).let { k -> k.isNotEmpty() && k != runKey && rows[k]?.archived != true } }
            .distinctBy { TimePaths.keyOf(it) }
            .take(limit)
    }

    /** The next :00 or :30 on the wall clock after [nowMs], plus a few seconds so the new slot has begun. */
    fun nextTickMs(nowMs: Long, zone: ZoneId): Long {
        val t = Instant.ofEpochMilli(nowMs).atZone(zone)
        val minute = t.hour * 60 + t.minute
        val next = t.truncatedTo(java.time.temporal.ChronoUnit.MINUTES).plusMinutes((SLOT - minute % SLOT).toLong())
        return next.toInstant().toEpochMilli() + 5_000L
    }
}
