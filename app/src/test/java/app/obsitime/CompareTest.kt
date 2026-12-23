package app.obsitime

import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Compare
import app.obsitime.data.Range
import app.obsitime.data.Ranges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompareTest {
    // Wednesday 23 Dec 2026, in the week of Mon 21 to Sun 27.
    private val today = "2026-12-23"

    @Test fun aRunningWeekIsHeldAgainstLastWeekUpToNow() {
        val (prior, cut) = Compare.prior(Ranges.of("week", today), today, hm(12))
        assertEquals(Range("week", "2026-12-14", "2026-12-16"), prior)
        assertEquals(Compare.Cut("2026-12-16", hm(12)), cut)
    }

    @Test fun aFinishedRangeComparesWithAllOfTheOneBefore() {
        val (prior, cut) = Compare.prior(Ranges.of("week", "2026-12-14"), today, hm(12))
        assertEquals(Ranges.of("week", "2026-12-07"), prior)
        assertNull(cut)
    }

    @Test fun aLongerMonthComparesWithAllOfAShortOne() {
        // 31 March against February (28 days): all of February counts.
        val (prior, cut) = Compare.prior(Ranges.of("month", "2027-03-31"), "2027-03-31", hm(12))
        assertEquals(Ranges.of("month", "2027-02-01"), prior)
        assertNull(cut)
    }

    @Test fun lastWeeksDayIsCutAtTheSameMinute() {
        val week = Ranges.of("week", today)
        val now = days(listOf("2026-12-21"), listOf(e("2026-12-21", "a", hm(9), hm(11), "School")))
        val before = days(
            listOf("2026-12-14", "2026-12-16", "2026-12-17"),
            listOf(
                e("2026-12-14", "b", hm(9), hm(10), "School"),
                // Wednesday 11:00 to 14:00: only 11:00 to 12:00 is before "now" (12:00).
                e("2026-12-16", "c", hm(11), hm(14), "School"),
                // Thursday has not come yet this week: not counted.
                e("2026-12-17", "d", hm(9), hm(17), "School"),
            ),
        )
        val c = Compare.compare(week, now, before, today, hm(12))
        assertEquals(120, c.now)
        assertEquals(120, c.before)
        assertTrue(c.partial)
        assertEquals("About the same as last week by now", Compare.words(c, week, today))
    }

    @Test fun theWordsSayMoreOrLess() {
        val r = Ranges.of("day", today)
        val now = days(listOf(today), listOf(e(today, "a", hm(8), hm(11), "School")))
        val before = days(listOf("2026-12-22"), listOf(e("2026-12-22", "b", hm(8), hm(9), "School"), e("2026-12-22", "c", hm(20), hm(22), "Read")))
        val c = Compare.compare(r, now, before, today, hm(12))
        assertEquals(180 to 60, c.now to c.before)
        assertEquals("2h more than yesterday at this time", Compare.words(c, r, today))
        val less = days(listOf(today), listOf(e(today, "d", hm(8), hm(9), "School")))
        val more = days(listOf("2026-12-22"), listOf(e("2026-12-22", "f", hm(8), hm(11), "School")))
        val c2 = Compare.compare(r, less, more, today, hm(12))
        assertEquals("2h less than yesterday at this time", Compare.words(c2, r, today))
    }

    @Test fun nothingBeforeSaysNothing() {
        val r = Ranges.of("week", today)
        val now = days(listOf(today), listOf(e(today, "a", hm(8), hm(11), "School")))
        assertNull(Compare.words(Compare.compare(r, now, emptyList(), today, hm(12)), r, today))
    }

    @Test fun changesListThePathsThatMovedMost() {
        val r = Ranges.of("week", "2026-12-14")
        val now = days(listOf("2026-12-14"), listOf(
            e("2026-12-14", "a", hm(8), hm(11), "School/Math"),
            e("2026-12-14", "b", hm(12), hm(12, 20), "Read"),
            e("2026-12-14", "c", hm(13), hm(13, 10), "Gym"),
        ))
        val before = days(listOf("2026-12-07"), listOf(
            e("2026-12-07", "x", hm(8), hm(9), "School/Math"),
            e("2026-12-07", "y", hm(12), hm(13, 20), "Read"),
            e("2026-12-07", "z", hm(13), hm(13, 15), "Gym"),
        ))
        val c = Compare.compare(r, now, before, today, hm(12))
        assertFalse(c.partial)
        // Math +2h, Read -1h; Gym moved 5 minutes and is left out.
        assertEquals(listOf("School/Math" to 120, "Read" to -60), c.changes.map { it.path to it.delta })
        assertEquals("+2h", Compare.signed(120))
        assertEquals("-1h", Compare.signed(-60))
    }

    @Test fun priorNames() {
        assertEquals("yesterday", Compare.priorName(Ranges.of("day", today), today))
        assertEquals("the day before", Compare.priorName(Ranges.of("day", "2026-12-20"), today))
        assertEquals("last month", Compare.priorName(Ranges.of("month", today), today))
        assertEquals("the 14 days before", Compare.priorName(Ranges.custom("2026-12-01", "2026-12-14"), today))
    }
}
