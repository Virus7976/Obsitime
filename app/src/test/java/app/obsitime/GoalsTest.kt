package app.obsitime

import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Goal
import app.obsitime.data.Goals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY

class GoalsTest {
    private val weekdays = setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)

    @Test fun readsTheColumnStyle() {
        assertEquals(Goal(true, 240, "day", weekdays), Goals.parse("≥ 4h day Mon-Fri"))
        assertEquals(Goal(false, 60, "day"), Goals.parse("≤ 1h day"))
        assertEquals(Goal(true, 600, "week"), Goals.parse(">= 10h week"))
    }

    @Test fun readsLooseWriting() {
        assertEquals(Goal(false, 90, "day"), Goals.parse("max 1h30m"))
        assertEquals(Goal(false, 45, "day", setOf(SATURDAY, SUNDAY)), Goals.parse("under 45 min weekends"))
        assertEquals(Goal(true, 150, "day", weekdays), Goals.parse("2.5 hours weekdays"))
        assertEquals(Goal(true, 60, "day", setOf(FRIDAY, SATURDAY, SUNDAY, MONDAY)), Goals.parse("1h fri-mon"))
        assertEquals(Goal(true, 30, "day", setOf(MONDAY, WEDNESDAY)), Goals.parse("30m mon wed"))
    }

    @Test fun nothingReadableIsNoGoal() {
        assertNull(Goals.parse(""))
        assertNull(Goals.parse("lots"))
        assertNull(Goals.parse("0h"))
    }

    @Test fun formatRoundTrips() {
        listOf("≥ 4h day Mon-Fri", "≤ 1h day", "≥ 10h week", "≤ 1h30m day Sat Sun").forEach {
            assertEquals(it, Goals.format(Goals.parse(it)!!))
        }
    }

    @Test fun wordsArePlain() {
        assertEquals("4h a day, Mon to Fri", Goals.parse("≥ 4h day Mon-Fri")!!.words)
        assertEquals("Under 1h a day", Goals.parse("≤ 1h day")!!.words)
    }

    @Test fun aDailyGoalCountsOnlyItsWeekdays() {
        // 2026-12-14 is a Monday; 12-19 a Saturday.
        val g = Goals.parse("≥ 2h day Mon-Fri")!!
        assertTrue(g.countsOn("2026-12-14"))
        assertFalse(g.countsOn("2026-12-19"))
        val dates = listOf("2026-12-14", "2026-12-15", "2026-12-19")
        val list = days(dates, listOf(
            e("2026-12-14", "a", hm(9), hm(11), "School/Math"),
            e("2026-12-15", "b", hm(9), hm(10), "School"),
            e("2026-12-19", "c", hm(9), hm(12), "School"),
        ))
        // Saturday's 3h does not count; two weekdays make a 4h target.
        assertEquals(180 to 240, Goals.progress(g, "school", list))
        assertNull(Goals.progress(g, "school", list.takeLast(1)))
    }

    @Test fun aLimitIsOverWhenPassed() {
        val g = Goals.parse("≤ 1h day")!!
        assertTrue(Goals.over(g, 61, 60))
        assertFalse(Goals.over(g, 60, 60))
        assertFalse(Goals.over(Goals.parse("≥ 1h day")!!, 90, 60))
        assertEquals(1f, Goals.fill(90, 60), 0.001f)
        assertEquals(0.5f, Goals.fill(30, 60), 0.001f)
    }

    @Test fun aWeeklyGoalOverADayIsASeventh() {
        val g = Goals.parse("≥ 7h week")!!
        val list = days(listOf("2026-12-19"), listOf(e("2026-12-19", "a", hm(9), hm(10), "Read")))
        assertEquals(60 to 60, Goals.progress(g, "read", list))
    }
}
