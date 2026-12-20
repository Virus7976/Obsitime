package app.obsitime

import app.obsitime.system.ScreenMarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenMarksTest {
    private val min = 60_000L
    private val quiet = 45 * min

    @Test fun findsTheLatestLongDarkStretchAfterTheStart() {
        // Started at 0. Dark 10–20 (short), dark 60–200 (long), dark 230–300 (long), screen on at 300.
        val marks = listOf(true to 10 * min, false to 20 * min, true to 60 * min, false to 200 * min, true to 230 * min, false to 300 * min)
        assertEquals(230 * min, ScreenMarks.quietStart(marks, 0, 310 * min, quiet))
    }

    @Test fun aStillDarkScreenCountsUpToNow() {
        val marks = listOf(true to 100 * min)
        assertEquals(100 * min, ScreenMarks.quietStart(marks, 0, 200 * min, quiet))
        assertNull(ScreenMarks.quietStart(marks, 0, 120 * min, quiet))
    }

    @Test fun darkBeforeTheRunStartedDoesNotCount() {
        val marks = listOf(true to 0L, false to 100 * min)
        assertNull(ScreenMarks.quietStart(marks, 10 * min, 200 * min, quiet))
    }

    @Test fun noMarksNoGuess() {
        assertNull(ScreenMarks.quietStart(emptyList(), 0, 500 * min, quiet))
    }

    @Test fun marksOutOfOrderAreSorted() {
        val marks = listOf(false to 200 * min, true to 60 * min)
        assertEquals(60 * min, ScreenMarks.quietStart(marks, 0, 300 * min, quiet))
    }
}
