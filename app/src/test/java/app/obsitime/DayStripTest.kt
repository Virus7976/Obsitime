package app.obsitime

import app.obsi.core.time.Now
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.DayStrip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayStripTest {
    private val d1 = "2026-12-18"
    private val d2 = "2026-12-19"

    @Test fun entriesSitAtTheirTimeOfDayInOrder() {
        val day = days(listOf(d2), listOf(e(d2, "b", hm(10), hm(11), "Read"), e(d2, "a", hm(9), hm(10), "School"))).first()
        val segs = DayStrip.segments(day)
        assertEquals(listOf(hm(9) to hm(10), hm(10) to hm(11)), segs.map { it.start to it.end })
        assertEquals(listOf("a", "b"), segs.map { it.entry?.id })
    }

    @Test fun anEntryOverMidnightIsCutAndCarriesOn() {
        // Sleep 23:00 to 07:00 the next day ("+1" end: 1860).
        val sleep = e(d1, "s", hm(23), 1440 + hm(7), "Body/Sleep")
        val (first, second) = days(listOf(d1, d2), listOf(sleep, e(d2, "m", hm(7), hm(8), "School")))
        val a = DayStrip.segments(first).single()
        assertEquals(hm(23) to 1440, a.start to a.end)
        assertTrue(a.continues)
        val b = DayStrip.segments(second)
        assertEquals(0 to hm(7), b[0].start to b[0].end)
        assertTrue(b[0].spill)
        assertEquals("s", b[0].entry?.id)
        assertEquals("m", b[1].entry?.id)
    }

    @Test fun theRunningEntryGrowsToNow() {
        val day = days(listOf(d2), listOf(e(d2, "r", hm(9), null, "School")), Now(d2, hm(9, 30))).first()
        assertEquals(hm(9, 30), DayStrip.segments(day).single().end)
        // The screen ticks on: the strip follows without a new read.
        assertEquals(hm(10, 15), DayStrip.segments(day, nowMin = hm(10, 15)).single().end)
    }

    @Test fun gapsShowOnlyWhenAsked() {
        val day = days(listOf(d2), listOf(e(d2, "a", hm(9), hm(10), "School"), e(d2, "b", hm(11), hm(12), "Read"))).first()
        assertEquals(2, DayStrip.segments(day).size)
        val withGaps = DayStrip.segments(day, gaps = true)
        assertEquals(3, withGaps.size)
        assertNull(withGaps[1].entry)
        assertEquals(hm(10) to hm(11), withGaps[1].start to withGaps[1].end)
    }

    @Test fun overlappingEntriesFromTwoDevicesBothShow() {
        val day = days(listOf(d2), listOf(e(d2, "a", hm(9), hm(11), "School", device = "phone"), e(d2, "b", hm(10), hm(12), "Read", device = "desk"))).first()
        val segs = DayStrip.segments(day)
        assertEquals(setOf("a", "b"), segs.mapNotNull { it.entry?.id }.toSet())
    }

    @Test fun aTapFindsTheEntryAndAShortOneWithSlop() {
        val day = days(listOf(d2), listOf(e(d2, "a", hm(9), hm(10), "School"), e(d2, "t", hm(12), hm(12, 2), "Phone"))).first()
        val segs = DayStrip.segments(day, gaps = true)
        assertEquals("a", DayStrip.hit(segs, hm(9, 30))?.entry?.id)
        // A gap is found when nothing else is there.
        assertNull(DayStrip.hit(segs, hm(11))?.entry)
        assertTrue(DayStrip.hit(segs, hm(11)) != null)
        // Five minutes off a two-minute entry: missed without slop, found with it.
        assertNull(DayStrip.hit(segs.filter { it.entry != null }, hm(12, 7)))
        assertEquals("t", DayStrip.hit(segs.filter { it.entry != null }, hm(12, 7), slop = 6)?.entry?.id)
    }

    @Test fun xIsAShareOfTheDay() {
        assertEquals(50f, DayStrip.x(720, 100f), 0.001f)
        assertEquals(100f, DayStrip.x(2000, 100f), 0.001f)
    }

    @Test fun talkBackReadsPathTimesAndRating() {
        val day = days(listOf(d2), listOf(e(d2, "a", hm(9), hm(10, 30), "School/Math", rating = 5))).first()
        val s = DayStrip.segments(day).single()
        assertEquals("School, Math, 09:00 to 10:30, Good", DayStrip.spoken(s) { r -> if (r == 5) "Good" else null })
    }

    @Test fun onlyTouchingEndedEntriesMakeADraggableLine() {
        val day = days(listOf(d2), listOf(
            e(d2, "a", hm(9), hm(10), "School"),
            e(d2, "b", hm(10), hm(11), "Read"),
            e(d2, "c", hm(12), hm(13), "Gym"),
        )).first()
        val joins = DayStrip.joins(DayStrip.segments(day, gaps = true))
        assertEquals(1, joins.size)
        assertEquals("a" to "b", joins[0].left.id to joins[0].right.id)
        assertEquals(hm(10), joins[0].minute)
    }

    @Test fun aDraggedLineSnapsToFiveAndStaysInsideBoth() {
        val day = days(listOf(d2), listOf(e(d2, "a", hm(9), hm(10), "School"), e(d2, "b", hm(10), hm(11), "Read"))).first()
        val j = DayStrip.joins(DayStrip.segments(day)).single()
        assertEquals(hm(10, 25), DayStrip.snap(j, hm(10, 23)))
        assertEquals(hm(9) + 1, DayStrip.snap(j, hm(8)))
        assertEquals(hm(11) - 1, DayStrip.snap(j, hm(12)))
        val moved = DayStrip.moved(DayStrip.segments(day), j, hm(9, 40))
        assertEquals(listOf(hm(9) to hm(9, 40), hm(9, 40) to hm(11)), moved.map { it.start to it.end })
    }

    @Test fun theRunningEntryCanOnlyBeOnTheRightOfALine() {
        val day = days(listOf(d2), listOf(e(d2, "a", hm(9), hm(10), "School"), e(d2, "r", hm(10), null, "Read")), Now(d2, hm(10, 30))).first()
        val j = DayStrip.joins(DayStrip.segments(day, nowMin = hm(10, 30))).single()
        assertEquals("r", j.right.id)
    }
}
