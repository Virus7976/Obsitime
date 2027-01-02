package app.obsitime

import app.obsi.core.time.PathRow
import app.obsitime.data.DayNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rate the day and counts in the daily note's properties, as Hours' saveDayRating and addCount write them. */
class DayNoteTest {
    private val note = "---\ntags: daily\ntime-total: 120\n---\n# Thu\n\n## Time\n- 09:00 – 10:00 **School** ^t1\n"
    private val keys = setOf(DayNote.RATING, DayNote.PLAN_KEPT, DayNote.CRITICAL, DayNote.IMPROVE)

    @Test fun ratingGoesInAsHoursWritesIt() {
        val t = DayNote.writeRating(note, 4, listOf("Start earlier", " ", "Phone away: in the drawer"), planKept = 75, critical = 30)
        assertEquals(
            "---\ntags: daily\ntime-total: 120\nday-rating: 4\nplan-kept: 75\ncritical-minutes: 30\nimprove:\n  - Start earlier\n  - 'Phone away: in the drawer'\n---\n" +
                "# Thu\n\n## Time\n- 09:00 – 10:00 **School** ^t1\n",
            t,
        )
        assertEquals(DayNote.Rating(4, listOf("Start earlier", "Phone away: in the drawer")), DayNote.rating(t))
        assertTrue(DayNote.onlyKeysChanged(note, t, keys))
    }

    @Test fun ratingAgainReplacesInPlaceAndNoLinesTakesImproveAway() {
        val once = DayNote.writeRating(note, 4, listOf("a", "b"), 75, 30)
        val twice = DayNote.writeRating(once, 2, emptyList(), null, null)
        assertEquals("---\ntags: daily\ntime-total: 120\nday-rating: 2\nplan-kept: 75\ncritical-minutes: 30\n---\n# Thu\n\n## Time\n- 09:00 – 10:00 **School** ^t1\n", twice)
        val third = DayNote.writeRating(twice, 5, listOf("c"), 100, null)
        assertTrue(third.contains("day-rating: 5\nplan-kept: 100\ncritical-minutes: 30\nimprove:\n  - c\n---"))
    }

    @Test fun aNoteWithNoPropertiesGetsThem() {
        val t = DayNote.writeRating("# Thu\r\nwords\r\n", 3, emptyList(), null, null)
        assertEquals("---\r\nday-rating: 3\r\n---\r\n# Thu\r\nwords\r\n", t)
        assertNull(DayNote.rating("# Thu\n"))
    }

    @Test fun undoPutsTheKeysBack() {
        val rated = DayNote.writeRating(note, 4, listOf("a"), 75, 30)
        assertEquals(note, DayNote.copyKeys(note, rated, keys))
        val again = DayNote.writeRating(rated, 1, listOf("x", "y"), 10, null)
        assertEquals(rated, DayNote.copyKeys(rated, again, keys))
    }

    @Test fun onlyOurKeysMayChange() {
        assertFalse(DayNote.onlyKeysChanged(note, note.replace("tags: daily", "tags: other"), keys))
        assertFalse(DayNote.onlyKeysChanged(note, note.replace("# Thu", "# Fri"), keys))
        assertTrue(DayNote.onlyKeysChanged(note, DayNote.addCount(note, "outreach", 1), setOf("outreach")))
    }

    @Test fun countsAddUpAndNeverGoBelowNothing() {
        val one = DayNote.addCount(note, "outreach", 1)
        assertTrue(one.contains("time-total: 120\noutreach: 1\n---"))
        val two = DayNote.addCount(one, "outreach", 1)
        assertEquals(2, DayNote.count(two, "outreach"))
        assertEquals(0, DayNote.count(DayNote.addCount(note, "outreach", -1), "outreach"))
        val rows = listOf(PathRow("Business/Outreach", goal = "5 times a day +1 a week from 2026-12-24"), PathRow("School", goal = "≥ 4h day"), PathRow("Old", goal = "3x day", archived = true))
        assertEquals(listOf(DayNote.Count("Business/Outreach", "outreach", 2, 6)), DayNote.counts(rows, two, "2026-12-31"))
        assertEquals(listOf(DayNote.Count("Business/Outreach", "outreach", 0, 6)), DayNote.counts(rows, null, "2026-12-31"))
    }

    @Test fun rateAtComesFromTheSharedFile() {
        assertEquals(20 * 60, DayNote.rateMinute(null))
        assertEquals(20 * 60, DayNote.rateMinute("---\nstorage: daily-note\n---\n"))
        assertEquals(21 * 60 + 30, DayNote.rateMinute("---\nrate-at: \"21:30\"\n---\n"))
        assertEquals(17 * 60, DayNote.rateMinute("---\nrate-at: 17:00\n---\n"))
        assertEquals(20 * 60, DayNote.rateMinute("---\nrate-at: 25:00\n---\n"))
    }

    @Test fun improveLinesSaveWithoutARating() {
        val note = "---\nday-rating: 4\ntags: x\n---\nBody\n"
        val out = DayNote.writeImprove(note, listOf("  Sleep by ten ", "", "Walk: after lunch"))
        assertEquals("---\nday-rating: 4\ntags: x\nimprove:\n  - Sleep by ten\n  - 'Walk: after lunch'\n---\nBody\n", out)
        // The rating is left alone, and the lines read back.
        assertEquals(DayNote.Rating(4, listOf("Sleep by ten", "Walk: after lunch")), DayNote.rating(out))
        // No lines: the key goes away, nothing else changes.
        assertEquals(note, DayNote.writeImprove(out, listOf(" ", "")))
        assertEquals(listOf("a", "b", "c"), DayNote.clean(listOf("a", " ", "b", "c", "d")))
    }
}
