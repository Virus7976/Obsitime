package app.obsitime

import app.obsi.core.time.TimeSettings
import app.obsitime.data.AfterStop
import app.obsitime.data.AfterStop.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** After a stop, ask only what is not answered yet. */
class AfterStopTest {
    private val faces = TimeSettings() // ratings on, ask over 10 minutes
    private val off = TimeSettings(rating = "off")

    @Test fun asksRatingOnlyWhenUnrated() {
        assertTrue(AfterStop.askRating(180, null, faces))
        assertFalse(AfterStop.askRating(180, 5, faces)) // rated in Edit entry before the stop
        assertFalse(AfterStop.askRating(5, null, faces)) // too short
        assertFalse(AfterStop.askRating(180, null, off))
    }

    @Test fun asksNoteOnlyWhenEmpty() {
        assertTrue(AfterStop.askNote(180, "", off))
        assertFalse(AfterStop.askNote(180, "Went and hung out", off))
        assertFalse(AfterStop.askNote(180, "", faces))
    }
    // A switch asks what a Stop of that entry asks, one step at a time: rating first, then details.
    @Test fun stepsRatingThenDetails() {
        assertEquals(listOf(Step.RATE, Step.DETAILS), AfterStop.steps(180, null, "", faces, offClock = false, asksDetails = true))
    }

    @Test fun stepsLeaveOutWhatIsNotAsked() {
        assertEquals(listOf(Step.RATE), AfterStop.steps(180, null, "", faces, offClock = false, asksDetails = false))
        assertEquals(listOf(Step.DETAILS), AfterStop.steps(180, 5, "", faces, offClock = false, asksDetails = true)) // rated already
        assertEquals(emptyList<Step>(), AfterStop.steps(5, null, "", faces, offClock = false, asksDetails = false)) // too short
        assertEquals(emptyList<Step>(), AfterStop.steps(180, 5, "Done", faces, offClock = false, asksDetails = false))
    }

    @Test fun stepsWithRatingsOffAskTheNote() {
        assertEquals(listOf(Step.DETAILS), AfterStop.steps(180, null, "", off, offClock = false, asksDetails = false))
        assertEquals(emptyList<Step>(), AfterStop.steps(180, null, "Went out", off, offClock = false, asksDetails = false))
    }

    @Test fun offTheClockAsksNothing() {
        assertEquals(emptyList<Step>(), AfterStop.steps(480, null, "", faces, offClock = true, asksDetails = true))
    }

    @Test fun neverAskedAfterStopAsksNothing() {
        val never = TimeSettings(ask = "never")
        assertEquals(emptyList<Step>(), AfterStop.steps(180, null, "", never, offClock = false, asksDetails = false))
    }
}
