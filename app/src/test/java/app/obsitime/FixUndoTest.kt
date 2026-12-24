package app.obsitime

import app.obsi.core.time.Entry
import app.obsitime.data.Tracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Undo of an overlap fix: an end comes off only where the fix wrote it. */
class FixUndoTest {
    private fun entry(id: String, start: Int, end: Int?) = Entry(id, start, end, "School", null, "")

    @Test fun anEntryTheFixClosedIsOpenedAgain() {
        val was = entry("a", 540, null)
        val u = Tracker.FixUndo(listOf("2026-12-23" to was), emptyList(), closed = setOf("a"))
        val edit = u.putBack(was)
        assertTrue(edit.clearEnd)
        assertNull(edit.end)
        assertEquals(540, edit.start)
    }

    @Test fun anEntryStoppedSinceStaysStopped() {
        // Open when the fix ran, but the fix only moved its start; it was stopped later. Undo must not open it.
        val was = entry("b", 600, null)
        val u = Tracker.FixUndo(listOf("2026-12-23" to was), emptyList())
        val edit = u.putBack(was)
        assertFalse(edit.clearEnd)
        assertNull(edit.end)
        assertEquals(600, edit.start)
    }

    @Test fun anEndThatWasThereComesBack() {
        val was = entry("c", 600, 660)
        val edit = Tracker.FixUndo(listOf("2026-12-23" to was), emptyList(), closed = setOf("c")).putBack(was)
        assertFalse(edit.clearEnd)
        assertEquals(660, edit.end)
    }

    @Test fun ratingAndNoteComeBack() {
        val was = Entry("d", 600, 660, "Read", null, "#deep")
        val edit = Tracker.FixUndo(listOf("2026-12-23" to was), emptyList()).putBack(was)
        assertTrue(edit.clearRating)
        assertEquals("#deep", edit.note)
        assertEquals("Read", edit.path)
    }
}
