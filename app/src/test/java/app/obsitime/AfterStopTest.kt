package app.obsitime

import app.obsi.core.time.TimeSettings
import app.obsitime.data.AfterStop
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
}
