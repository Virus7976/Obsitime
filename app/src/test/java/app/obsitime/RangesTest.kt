package app.obsitime

import app.obsitime.data.Range
import app.obsitime.data.Ranges
import org.junit.Assert.assertEquals
import org.junit.Test

class RangesTest {
    @Test fun yearIsTheWholeYear() {
        assertEquals(Range("year", "2026-01-01", "2026-12-31"), Ranges.of("year", "2026-12-19"))
        assertEquals(Range("year", "2025-01-01", "2025-12-31"), Ranges.step(Ranges.of("year", "2026-06-01"), -1))
        assertEquals("2026", Ranges.of("year", "2026-03-03").title)
    }

    @Test fun weekStartsMonday() {
        assertEquals(Range("week", "2026-12-14", "2026-12-20"), Ranges.of("week", "2026-12-19"))
        assertEquals(Range("week", "2026-12-07", "2026-12-13"), Ranges.step(Ranges.of("week", "2026-12-19"), -1))
    }

    @Test fun customTakesEitherOrderAndStepsByItsLength() {
        val r = Ranges.custom("2026-12-19", "2026-12-10")
        assertEquals(Range("custom", "2026-12-10", "2026-12-19"), r)
        assertEquals(10, Ranges.length(r))
        assertEquals(Range("custom", "2026-11-30", "2026-12-09"), Ranges.step(r, -1))
        assertEquals(Range("custom", "2026-12-20", "2026-12-29"), Ranges.step(r, 1))
    }

    @Test fun monthStepsOverTheYearEnd() {
        assertEquals(Range("month", "2027-01-01", "2027-01-31"), Ranges.step(Ranges.of("month", "2026-12-19"), 1))
    }
}
