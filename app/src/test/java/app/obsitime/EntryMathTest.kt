package app.obsitime

import app.obsi.core.time.Now
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.EntryMath
import app.obsitime.data.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryMathTest {
    private val d = "2026-12-19"

    @Test fun anEndBeforeTheStartIsTheNextDay() {
        assertEquals(hm(10), EntryMath.endFrom(hm(9), hm(10)))
        assertEquals(1440 + hm(1), EntryMath.endFrom(hm(23), hm(1)))
        // The same time as the start: a whole day, never zero minutes.
        assertEquals(1440 + hm(9), EntryMath.endFrom(hm(9), hm(9)))
        assertEquals(1440 + hm(10), EntryMath.endFrom(hm(9), hm(10), nextDay = true))
        assertTrue(EntryMath.isNextDay(1440 + hm(1)))
        assertFalse(EntryMath.isNextDay(hm(23, 59)))
    }

    @Test fun splitMustFallStrictlyInside() {
        assertEquals(hm(9, 30), EntryMath.splitAt(hm(9), hm(10), hm(9, 30)))
        assertNull(EntryMath.splitAt(hm(9), hm(10), hm(9)))
        assertNull(EntryMath.splitAt(hm(9), hm(10), hm(10)))
        assertNull(EntryMath.splitAt(hm(9), hm(10), hm(14)))
    }

    @Test fun splitAfterMidnightUsesTheNextDaysClock() {
        // 23:00 to 01:00 (+1), split at 00:30: minute 1470 of the entry's own day.
        assertEquals(1440 + hm(0, 30), EntryMath.splitAt(hm(23), 1440 + hm(1), hm(0, 30)))
        assertEquals(hm(23, 30), EntryMath.splitAt(hm(23), 1440 + hm(1), hm(23, 30)))
    }

    @Test fun middleRoundsToFiveMinutes() {
        assertEquals(hm(9, 30), EntryMath.middle(hm(9), hm(10)))
        assertEquals(hm(9, 5), EntryMath.middle(hm(9), hm(9, 13)))
    }

    private val others = day(
        d,
        listOf(
            e(d, "a", hm(8), hm(9), "Eat"),
            e(d, "b", hm(9), hm(10), "School"),
            e(d, "c", hm(10), hm(12), "Read"),
            e(d, "x", hm(13), hm(14), "Walk"),
        ),
    ).entries

    @Test fun noOverlapMeansNoTrims() {
        // 12:00 to 13:00 touches Read's end and Walk's start: touching is not overlapping.
        assertEquals(emptyList<Trim>(), EntryMath.overlaps(others, null, hm(12), hm(13)))
    }

    @Test fun eachKindOfOverlapIsNamed() {
        // A new entry 8:30 to 11:00: Eat ends earlier, School goes, Read starts later.
        val t = EntryMath.overlaps(others, null, hm(8, 30), hm(11))
        assertEquals(3, t.size)
        assertEquals(Trim.End(others[0], hm(8, 30)), t[0])
        assertTrue(t[1] is Trim.Remove && t[1].other.id == "b")
        assertEquals(Trim.Start(others[2], hm(11)), t[2])
    }

    @Test fun insideAnotherEntryCutsItInTwo() {
        val t = EntryMath.overlaps(others, null, hm(10, 30), hm(11)).single()
        assertEquals(Trim.Cut(others[2], hm(10, 30), hm(11)), t)
    }

    @Test fun theEntryBeingEditedIsNotItsOwnOverlap() {
        assertEquals(emptyList<Trim>(), EntryMath.overlaps(others, "b", hm(9), hm(10)))
        val t = EntryMath.overlaps(others, "b", hm(9), hm(10, 15)).single()
        assertEquals(Trim.Start(others[2], hm(10, 15)), t)
    }

    @Test fun aRunningEntryIsTrimmedNeverRemoved() {
        val run = day(d, listOf(e(d, "r", hm(15), null, "School")), Now(d, hm(16))).entries
        val t = EntryMath.overlaps(run, null, hm(14), hm(15, 30)).single()
        assertTrue(t is Trim.Start)
        val t2 = EntryMath.overlaps(run, null, hm(15, 10), hm(15, 20)).single()
        assertEquals(Trim.End(run[0], hm(15, 10)), t2)
    }

    @Test fun anEmptyStretchTrimsNothing() {
        assertEquals(emptyList<Trim>(), EntryMath.overlaps(others, null, hm(11), hm(11)))
    }

    @Test fun wordsSayWhatHappens() {
        val t = EntryMath.overlaps(others, null, hm(8, 30), hm(11))
        assertEquals("Eat ends at 08:30", EntryMath.words(t[0]))
        assertEquals("School 09:00–10:00 goes", EntryMath.words(t[1]))
        assertEquals("Read starts at 11:00", EntryMath.words(t[2]))
    }

    @Test fun keepingAShortRunMakesItOneMinute() {
        assertEquals(hm(9, 1), EntryMath.keptEnd(hm(9)))
    }
}
