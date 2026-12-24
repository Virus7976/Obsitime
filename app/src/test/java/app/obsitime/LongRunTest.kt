package app.obsitime

import app.obsitime.data.LongRun
import app.obsitime.data.UsualLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LongRunTest {
    private val school = UsualLength.Usual(median = 60, long = 120, samples = 10)

    @Test fun aRunWithinItsUsualLengthDoesNotAsk() {
        assertFalse(LongRun.isLong(school, 3, 120, crossed = false))
        // askAfter: max(long + 15, median * 1.5) = 135
        assertFalse(LongRun.isLong(school, 3, 134, crossed = false))
    }

    @Test fun aRunPastItsUsualLengthAsks() {
        assertTrue(LongRun.isLong(school, 3, 135, crossed = false))
        assertTrue(LongRun.isLong(school, 3, 31 * 60, crossed = false))
    }

    @Test fun withNoUsualTheHoursSetDecide() {
        assertFalse(LongRun.isLong(null, 3, 179, crossed = false))
        assertTrue(LongRun.isLong(null, 3, 180, crossed = false))
    }

    @Test fun aShortRunNeverAsksEvenAfterMidnight() {
        assertFalse(LongRun.isLong(null, 1, 20, crossed = true))
    }

    @Test fun throughANightAsksOncePastItsLongRunsAndSixHours() {
        // A path that usually runs long (a sleep) is not asked about just for crossing the night.
        val sleep = UsualLength.Usual(median = 8 * 60, long = 9 * 60, samples = 20)
        assertFalse(LongRun.isLong(sleep, 3, 8 * 60, crossed = true))
        // askAfter for it: max(long + 15, median * 1.5) = 12h
        assertTrue(LongRun.isLong(sleep, 3, 12 * 60, crossed = false))
        // Long usual (12h asks), but through the night it asks an hour past the long runs.
        val shift = UsualLength.Usual(median = 4 * 60, long = 7 * 60, samples = 6)
        assertEquals(7 * 60 + 15, UsualLength.askAfter(shift, 3))
        val wide = UsualLength.Usual(median = 9 * 60, long = 5 * 60, samples = 6)
        assertFalse(LongRun.isLong(wide, 3, 6 * 60 - 1, crossed = true))
        assertTrue(LongRun.isLong(wide, 3, 6 * 60, crossed = true))
        assertFalse(LongRun.isLong(wide, 3, 6 * 60, crossed = false))
    }

    @Test fun crossingANightNeedsTheMorning() {
        assertFalse(LongRun.crossedNight("2026-12-22", "2026-12-22", 23 * 60))
        assertFalse(LongRun.crossedNight("2026-12-22", "2026-12-23", 2 * 60))
        assertTrue(LongRun.crossedNight("2026-12-22", "2026-12-23", 5 * 60))
        assertTrue(LongRun.crossedNight("2026-12-22", "2026-12-24", 1 * 60))
        assertFalse(LongRun.crossedNight("", "2026-12-24", 9 * 60))
    }

    @Test fun theQuestionSaysWhy() {
        assertEquals("Longer than usual. Still on School?", LongRun.question("School", school, 300, crossed = true))
        assertEquals("Ran through the night. Still on School?", LongRun.question("School", null, 600, crossed = true))
        assertEquals("Over 3h. Still on Work?", LongRun.question("Work", null, 200, crossed = false))
    }
}
