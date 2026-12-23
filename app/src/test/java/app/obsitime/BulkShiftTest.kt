package app.obsitime

import app.obsi.core.time.Edit
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.BulkShift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BulkShiftTest {
    private val d = "2026-12-22"

    @Test fun startAndEndMoveTogether() {
        assertEquals(Edit(start = hm(9, 15), end = hm(10, 15)), BulkShift.edit(e(d, "a", hm(9), hm(10), "Work"), 15))
        assertEquals(Edit(start = hm(8), end = hm(9)), BulkShift.edit(e(d, "a", hm(9), hm(10), "Work"), -60))
    }

    @Test fun aRunningEntryMovesItsStartOnly() {
        assertEquals(Edit(start = hm(8, 30), end = null), BulkShift.edit(e(d, "r", hm(9), null, "Work"), -30))
    }

    @Test fun anOpenEntryClosedByTheNextStartGetsAnExplicitEnd() {
        // Work 9:00 with no end, closed by Lunch at 12:00: moved 30m later it ends at 12:30, never running.
        assertEquals(Edit(start = hm(9, 30), end = hm(12, 30)), BulkShift.edit(e(d, "a", hm(9), null, "Work"), 30, until = hm(12)))
        // Its explicit end is held back by now too.
        assertNull(BulkShift.edit(e(d, "a", hm(9), null, "Work"), 30, today = d, nowMinute = hm(12, 15), until = hm(12)))
    }

    @Test fun anEntryStaysOnItsDay() {
        assertNull(BulkShift.edit(e(d, "a", hm(0, 10), hm(1), "Sleep"), -15))
        assertNull(BulkShift.edit(e(d, "a", hm(23, 50), hm(24, 20), "Read"), 15))
        // The end may pass midnight, as a night's entry does.
        assertEquals(Edit(start = hm(23, 30), end = hm(24, 30)), BulkShift.edit(e(d, "a", hm(23), hm(24), "Read"), 30))
    }

    @Test fun nothingMovesPastNowToday() {
        assertNull(BulkShift.edit(e(d, "a", hm(9), hm(10), "Work"), 30, today = d, nowMinute = hm(10, 15)))
        assertEquals(Edit(start = hm(9, 5), end = hm(10, 5)), BulkShift.edit(e(d, "a", hm(9), hm(10), "Work"), 5, today = d, nowMinute = hm(10, 15)))
        // Another day is not held back by today's clock.
        assertEquals(Edit(start = hm(9, 30), end = hm(10, 30)), BulkShift.edit(e("2026-12-21", "a", hm(9), hm(10), "Work"), 30, today = d, nowMinute = hm(10, 15)))
    }

    @Test fun zeroIsNoChange() {
        assertNull(BulkShift.edit(e(d, "a", hm(9), hm(10), "Work"), 0))
    }

    @Test fun words() {
        assertEquals("+15m", BulkShift.label(15))
        assertEquals("-1h", BulkShift.label(-60))
        assertEquals("Moved 15m later", BulkShift.words(1, 15, 0))
        assertEquals("3 moved 1h earlier, 1 left as is", BulkShift.words(3, -60, 1))
        assertEquals("Nothing moved, 2 left as is", BulkShift.words(0, 5, 2))
    }
}
