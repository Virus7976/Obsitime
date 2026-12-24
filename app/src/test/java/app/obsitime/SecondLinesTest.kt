package app.obsitime

import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Compare
import app.obsitime.data.EntryMath
import app.obsitime.data.Goal
import app.obsitime.data.Goals
import app.obsitime.data.Ranges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek.MONDAY

/** The snap to neighbours on the entry sheet, and Review's per-path change and goal left. */
class SecondLinesTest {
    private val d = "2026-12-23"

    @Test fun snapsMeetTheEntriesEitherSide() {
        val dayOf = day(d, listOf(
            e(d, "a", hm(9), hm(10), "School"),
            e(d, "b", hm(10, 10), hm(11), "Reading"),
            e(d, "c", hm(11, 20), hm(12), "Lunch"),
        ))
        val s = EntryMath.snaps(dayOf.entries, "b", hm(10, 10), hm(11))
        assertEquals(hm(10), s.from)
        assertEquals(hm(11, 20), s.to)
    }

    @Test fun noSnapWhenAlreadyThereOrTooFar() {
        val dayOf = day(d, listOf(
            e(d, "a", hm(7), hm(8), "School"),
            e(d, "b", hm(10, 10), hm(11), "Reading"),
            e(d, "c", hm(11), hm(12), "Lunch"),
        ))
        val s = EntryMath.snaps(dayOf.entries, "b", hm(10, 10), hm(11))
        // The one before ended over two hours earlier; the one after already starts at the end.
        assertNull(s.from)
        assertNull(s.to)
    }

    @Test fun aSnapNeverLeavesNoTime() {
        val dayOf = day(d, listOf(e(d, "a", hm(9), hm(10, 30), "School"), e(d, "b", hm(10), hm(10, 20), "Reading")))
        // Moving the start to 10:30 would pass the 10:20 end.
        assertNull(EntryMath.snaps(dayOf.entries, "b", hm(10), hm(10, 20)).from)
        // A running entry has no To to snap.
        assertNull(EntryMath.snaps(dayOf.entries, "a", hm(9), null).to)
    }

    @Test fun aPathsChangeCountsWhatIsUnderIt() {
        val now = Compare.byPath(days(listOf(d), listOf(e(d, "a", hm(9), hm(12), "School/Math"), e(d, "b", hm(12), hm(13), "School"))))
        assertEquals(240, Compare.under(now, "School"))
        assertEquals(180, Compare.under(now, "school/math"))
        assertEquals(0, Compare.under(now, "Sch"))
    }

    @Test fun aPathsChangeSaysPlusOrMinusAgainstTheRangeBefore() {
        val week = Ranges.of("week", "2026-12-14")
        assertEquals("+2h vs the week before", Compare.pathWords(300, 180, week, d))
        assertEquals("-40m vs the week before", Compare.pathWords(140, 180, week, d))
        assertNull(Compare.pathWords(190, 180, week, d))
    }

    @Test fun goalLeftTodayCountsOnlyDailyGoalsNotMet() {
        val today = day(d, listOf(e(d, "a", hm(9), hm(10), "School")))
        assertEquals("1h 30m left today", Goals.leftToday(Goal(true, 150, "day"), "School", today))
        assertNull(Goals.leftToday(Goal(true, 60, "day"), "School", today))
        assertNull(Goals.leftToday(Goal(true, 600, "week"), "School", today))
        // 23 Dec 2026 is a Wednesday: a Mondays-only goal says nothing.
        assertNull(Goals.leftToday(Goal(true, 150, "day", setOf(MONDAY)), "School", today))
        assertEquals("30m left today", Goals.leftToday(Goal(false, 90, "day"), "School", today))
    }
}
