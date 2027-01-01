package app.obsitime.data

import app.obsi.core.time.Lines
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeShared

/**
 * One column of one path row, changed on the file as it is at write time. A sheet that saved the whole row it
 * showed when it opened would undo a change made a moment before (set a rate, then switch Ask on: the rate went).
 */
object PathRowEdit {
    /**
     * Reads [path]'s row from [l] now, gives it to [change] and writes the result when it differs. A path with no
     * row starts from an empty one; a change that leaves it empty adds nothing. True when [l] changed.
     */
    fun apply(l: Lines, path: String, change: (PathRow) -> PathRow): Boolean {
        val clean = TimePaths.cleanPath(path)
        if (clean.isEmpty()) return false
        val key = TimePaths.keyOf(clean)
        val old = TimeShared.readRows(l).firstOrNull { TimePaths.keyOf(it.path) == key }
        val base = old ?: PathRow.empty(clean)
        val next = change(base).copy(path = base.path)
        if (next == base) return false
        TimeShared.setRow(l, next)
        return true
    }
}
