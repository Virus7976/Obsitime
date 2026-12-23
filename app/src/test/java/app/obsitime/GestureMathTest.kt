package app.obsitime

import app.obsitime.data.GestureMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GestureMathTest {
    @Test fun stepsRoundTowardZero() {
        assertEquals(0, GestureMath.steps(9f, 10f))
        assertEquals(1, GestureMath.steps(10f, 10f))
        assertEquals(-2, GestureMath.steps(-25f, 10f))
        assertEquals(0, GestureMath.steps(50f, 0f))
        assertEquals(0, GestureMath.steps(Float.NaN, 10f))
    }

    @Test fun minutesAgoIsFiveMinuteStepsAndCapped() {
        assertEquals(0, GestureMath.minutesAgo(20f, 24f))
        assertEquals(5, GestureMath.minutesAgo(24f, 24f))
        assertEquals(15, GestureMath.minutesAgo(80f, 24f))
        assertEquals(120, GestureMath.minutesAgo(10_000f, 24f))
    }

    @Test fun minutesAgoIgnoresADragLeft() {
        assertEquals(0, GestureMath.minutesAgo(-200f, 24f))
    }

    @Test fun nudgeStaysBetweenMidnightAndNow() {
        assertEquals(9 * 60 + 4, GestureMath.nudgedStart(9 * 60 + 12, -8, latest = 10 * 60))
        assertEquals(0, GestureMath.nudgedStart(10, -30, latest = 10 * 60))
        assertEquals(10 * 60, GestureMath.nudgedStart(9 * 60 + 50, 30, latest = 10 * 60))
        // Now before the earliest (a clock that went back): the start does not jump past the earliest.
        assertEquals(5, GestureMath.nudgedStart(5, 10, latest = 2, earliest = 5))
    }

    @Test fun nudgeFloorMovesTheSharedLineWithATouchingEntry() {
        // Eat 8:00-9:00 runs right up to the start: a drag can go back to 8:01, moving both.
        assertEquals(8 * 60 + 1, GestureMath.nudgeFloor(9 * 60, listOf(8 * 60 to 9 * 60, 7 * 60 to 7 * 60 + 30)))
    }

    @Test fun nudgeFloorStopsAtTheLastEndBeforeAGap() {
        assertEquals(8 * 60 + 30, GestureMath.nudgeFloor(9 * 60, listOf(8 * 60 to 8 * 60 + 30, 7 * 60 to 7 * 60 + 30)))
        assertEquals(0, GestureMath.nudgeFloor(9 * 60, emptyList()))
    }

    @Test fun nudgeWords() {
        assertEquals("", GestureMath.nudgeWords(0))
        assertEquals("8 min earlier", GestureMath.nudgeWords(-8))
        assertEquals("3 min later", GestureMath.nudgeWords(3))
    }

    @Test fun previousPathIsTheLatestOtherEntryToday() {
        val ended = listOf("Eat" to 600, "School/Math" to 700, "Read" to 650)
        assertEquals("Read", GestureMath.previousPath(ended, listOf("Exercise"), running = "school/math"))
    }

    @Test fun previousPathFallsBackToRecents() {
        assertEquals("Exercise", GestureMath.previousPath(emptyList(), listOf("School/Math", "Exercise"), running = "School/Math"))
        assertEquals("Exercise", GestureMath.previousPath(listOf("School/Math" to 500), listOf("Exercise"), running = "School/Math"))
    }

    @Test fun previousPathNullWhenNothingElse() {
        assertNull(GestureMath.previousPath(listOf("Eat" to 1), listOf("Eat"), running = "Eat"))
    }
}
