package app.obsitime.data

import app.obsi.core.time.Edit
import app.obsi.core.time.Entry
import app.obsi.core.time.TimeDates

/**
 * Moving many entries earlier or later at once (the log's pick bar, "Shift times"). No Android in it.
 *
 * - Start and end move together, so each entry keeps its length. A running entry moves its start only; one with no
 *   end of its own that is closed by the next start gets an explicit end, so it never becomes the running one.
 * - An entry stays on its own day: one whose start would go before 0:00 or past 23:59 is left as it is (the line
 *   lives in that day's note; moving it to another note is a different change). Its end may still pass midnight.
 * - Nothing moves past [nowMinute] on today's date ([today]): no entry ends, or starts, in the future.
 */
object BulkShift {
    val STEPS = listOf(-60, -30, -15, -5, 5, 15, 30, 60)

    /**
     * The change that shifts [e] by [by] minutes, or null when it stays. [until] is the counted end of an entry with
     * no end of its own that is NOT running (closed by the next start): it gets an explicit end, its old end moved by
     * [by], since an open end moved past the next start would make it the running one. Null for a running entry.
     */
    fun edit(e: Entry, by: Int, today: String = "", nowMinute: Int = Int.MAX_VALUE, until: Int? = null): Edit? {
        if (by == 0) return null
        val start = e.start + by
        if (start < 0 || start >= TimeDates.DAY) return null
        val end = e.end?.let { it + by } ?: until?.let { it + by }
        if (end != null && end <= start) return null
        if (e.date == today && (start > nowMinute || (end ?: start) > nowMinute)) return null
        return Edit(start = start, end = end)
    }

    /** "+15m", "-1h". */
    fun label(by: Int): String = (if (by > 0) "+" else "-") + TimeDates.duration(Math.abs(by)).replace(" ", "")

    /** "3 moved 15m later", "Moved 1h earlier", with ", 1 left as is" when some could not move. */
    fun words(moved: Int, by: Int, skipped: Int): String {
        val how = TimeDates.duration(Math.abs(by)) + if (by > 0) " later" else " earlier"
        val head = when (moved) {
            0 -> "Nothing moved"
            1 -> "Moved $how"
            else -> "$moved moved $how"
        }
        return if (skipped > 0) "$head, $skipped left as is" else head
    }
}
