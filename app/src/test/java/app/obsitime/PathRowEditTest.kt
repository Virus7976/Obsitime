package app.obsitime

import app.obsi.core.time.Lines
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeShared
import app.obsitime.data.PathRowEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PathRowEditTest {
    private fun row(l: Lines, path: String) = TimeShared.readRows(l).first { it.path.equals(path, ignoreCase = true) }

    @Test fun twoQuickColumnWritesBothSurvive() {
        val l = Lines(TimeShared.newSharedFile())
        TimeShared.setRow(l, PathRow.empty("Work/Client"))
        // Each write changes only its own column of the row as it is now, not the row the sheet opened with.
        assertTrue(PathRowEdit.apply(l, "Work/Client") { it.copy(rate = 80.0) })
        assertTrue(PathRowEdit.apply(l, "work/client") { it.copy(ask = true) })
        assertTrue(PathRowEdit.apply(l, "Work/Client") { it.copy(colour = "#aa5500") })
        val r = row(l, "Work/Client")
        assertEquals(80.0, r.rate!!, 0.001)
        assertTrue(r.ask)
        assertEquals("#aa5500", r.colour)
        assertEquals("Work/Client", r.path)
    }

    @Test fun keepsTheRowsOwnCaseAndOtherColumns() {
        val l = Lines(TimeShared.newSharedFile())
        TimeShared.setRow(l, PathRow.empty("Reading").copy(keywords = listOf("book"), countsFor = listOf("Daily tasks")))
        PathRowEdit.apply(l, "reading") { it.copy(alongside = true) }
        val r = row(l, "Reading")
        assertEquals("Reading", r.path)
        assertEquals(listOf("book"), r.keywords)
        assertEquals(listOf("Daily tasks"), r.countsFor)
        assertTrue(r.alongside)
    }

    @Test fun noChangeWritesNothing() {
        val l = Lines(TimeShared.newSharedFile())
        val before = l.toString()
        assertFalse(PathRowEdit.apply(l, "New/Path") { it })
        assertFalse(PathRowEdit.apply(l, "") { it.copy(ask = true) })
        assertEquals(before, l.toString())
        assertTrue(PathRowEdit.apply(l, "New/Path") { it.copy(ask = true) })
        assertTrue(row(l, "New/Path").ask)
    }
}
