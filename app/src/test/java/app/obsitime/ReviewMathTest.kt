package app.obsitime

import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.ReviewMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewMathTest {
    private val d1 = "2026-12-18"
    private val d2 = "2026-12-19"

    @Test fun minutesInHourCountsPartsAndThePastMidnightPart() {
        val one = day(d1, listOf(e(d1, "a", hm(9, 30), hm(11, 15), "School"))).entries.single()
        assertEquals(30, ReviewMath.minutesInHour(one, 9))
        assertEquals(60, ReviewMath.minutesInHour(one, 10))
        assertEquals(15, ReviewMath.minutesInHour(one, 11))
        assertEquals(0, ReviewMath.minutesInHour(one, 12))
        val night = day(d1, listOf(e(d1, "s", hm(23, 30), 1440 + hm(1, 20), "Sleep"))).entries.single()
        assertEquals(30, ReviewMath.minutesInHour(night, 23))
        assertEquals(60, ReviewMath.minutesInHour(night, 0))
        assertEquals(20, ReviewMath.minutesInHour(night, 1))
    }

    @Test fun whereItWentIsBiggestFirstAndKnowsWhichHaveKids() {
        val list = days(listOf(d1), listOf(
            e(d1, "a", hm(9), hm(11), "School/Math"),
            e(d1, "b", hm(11), hm(12), "School/Science"),
            e(d1, "c", hm(12), hm(14, 30), "Eat"),
        ))
        val top = ReviewMath.where(list, "")
        assertEquals(listOf("School" to 180, "Eat" to 150), top.map { it.path to it.minutes })
        assertTrue(top[0].hasKids)
        assertEquals(false, top[1].hasKids)
        val school = ReviewMath.where(list, "School")
        assertEquals(listOf(120, 60), school.map { it.minutes })
    }

    @Test fun byTagCountsAnEntryForEachOfItsTags() {
        val list = days(listOf(d1), listOf(
            e(d1, "a", hm(9), hm(10), "School", note = "#focus #home"),
            e(d1, "b", hm(10), hm(10, 30), "Read", note = "#Focus"),
        ))
        assertEquals(listOf("focus" to 90, "home" to 60), ReviewMath.byTag(list))
    }

    @Test fun ratingByHourIsWeightedByMinutes() {
        val list = days(listOf(d1), listOf(
            e(d1, "a", hm(9), hm(9, 45), "School", rating = 5),
            e(d1, "b", hm(9, 45), hm(10), "Phone", rating = 1),
            e(d1, "c", hm(12), hm(13), "Eat"),
        ))
        val h = ReviewMath.ratingByHour(list)
        assertEquals(24, h.size)
        assertEquals(4.0, h[9]!!, 0.001)
        assertNull(h[12])
        assertNull(h[3])
    }

    @Test fun yearHasACellForEveryDayUpToToday() {
        val list = days(listOf(d1, d2), listOf(
            e(d1, "a", hm(9), hm(10), "School", rating = 5),
            e(d1, "b", hm(10), hm(11), "Phone", rating = 1),
            e(d2, "c", hm(9), hm(10), "School"),
        ))
        val cells = ReviewMath.year(list, 2026, d2)
        assertEquals(353, cells.size)
        assertEquals("2026-01-01", cells.first().date)
        assertEquals(d2, cells.last().date)
        assertEquals(0.5f, cells[cells.size - 2].good!!, 0.001f)
        assertNull(cells.last().good)
        assertEquals(60, cells.last().tracked)
        assertEquals(0, cells.first().tracked)
        assertEquals(365, ReviewMath.year(emptyList(), 2025, d2).size)
        assertEquals(emptyList<Any>(), ReviewMath.year(emptyList(), 2027, d2))
    }

    @Test fun percentAndStarsRead() {
        assertEquals(0, ReviewMath.percent(5, 0))
        assertEquals(33, ReviewMath.percent(1, 3))
        assertEquals("4.0", ReviewMath.stars(4.0))
    }

    @Test fun gapsAreNewestFirst() {
        val list = days(listOf(d1, d2), listOf(
            e(d1, "a", hm(9), hm(10), "A"), e(d1, "b", hm(11), hm(12), "B"),
            e(d2, "c", hm(9), hm(10), "A"), e(d2, "d", hm(10, 30), hm(12), "B"),
        ))
        assertEquals(listOf(d2 to 30, d1 to 60), ReviewMath.gaps(list))
    }
}
