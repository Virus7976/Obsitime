package app.obsitime

import app.obsi.core.time.Entry
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Goal
import app.obsitime.data.Goals
import app.obsitime.data.Streaks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreaksTest {
    // Wednesday 23 Dec 2026.
    private val today = "2026-12-23"

    /** The last [n] days up to today, with [minutes] of [path] each (a map from date to minutes). */
    private fun history(n: Int, minutes: Map<String, Int>, path: String = "Read", other: Map<String, Int> = emptyMap()): List<app.obsi.core.time.Day> {
        val dates = (n - 1 downTo 0).map { app.obsi.core.time.TimeDates.addDays(today, -it) }
        val entries = ArrayList<Entry>()
        for (d in dates) {
            minutes[d]?.takeIf { it > 0 }?.let { entries += e(d, "r$d", hm(8), hm(8) + it, path) }
            other[d]?.takeIf { it > 0 }?.let { entries += e(d, "o$d", hm(18), hm(18) + it, "Gym") }
        }
        return days(dates, entries)
    }

    @Test fun daysInARowEndingYesterdayWhileTodayIsStillOpen() {
        val g = Goals.parse("1h day")!!
        val h = history(6, mapOf("2026-12-18" to 70, "2026-12-19" to 20, "2026-12-20" to 60, "2026-12-21" to 90, "2026-12-22" to 60, today to 30))
        // 20, 21, 22 reached; 19 was short. Today is still open (30 of 60).
        assertEquals(3, Streaks.of(g, "Read", h, today))
    }

    @Test fun todayCountsOnceReached() {
        val g = Goals.parse("1h day")!!
        val h = history(3, mapOf("2026-12-21" to 60, "2026-12-22" to 60, today to 61))
        assertEquals(3, Streaks.of(g, "Read", h, today))
        assertEquals("3 days in a row", Streaks.words(g, 3))
    }

    @Test fun weekdayGoalsSkipTheWeekend() {
        val g = Goals.parse("1h day mon-fri")!!
        // Fri 18 and Mon 21, Tue 22 reached; Sat and Sun nothing, and they do not count.
        val h = history(6, mapOf("2026-12-18" to 60, "2026-12-21" to 60, "2026-12-22" to 60))
        assertEquals(3, Streaks.of(g, "Read", h, today))
    }

    @Test fun aLimitPassedTodayBreaksAtOnce() {
        val g = Goals.parse("under 1h day")!!
        val ok = history(4, mapOf("2026-12-20" to 30, "2026-12-21" to 30, "2026-12-22" to 30, today to 10))
        assertEquals(3, Streaks.of(g, "Read", ok, today))
        val over = history(4, mapOf("2026-12-20" to 30, "2026-12-21" to 30, "2026-12-22" to 30, today to 70))
        assertEquals(0, Streaks.of(g, "Read", over, today))
    }

    @Test fun aLimitNeedsSomethingTrackedThatDay() {
        val g = Goals.parse("under 1h day")!!
        // The 21st has no Read but Gym was tracked: kept. The 20th has nothing at all: the run stops there.
        val h = history(4, mapOf("2026-12-22" to 20), other = mapOf("2026-12-21" to 30))
        assertEquals(2, Streaks.of(g, "Read", h, today))
    }

    @Test fun weeksInARow() {
        val g = Goal(true, 120, "week")
        // Week of 7 Dec: 2h; week of 14 Dec: 2h; this week so far: 1h (still open).
        val h = history(17, mapOf("2026-12-08" to 120, "2026-12-15" to 60, "2026-12-17" to 60, "2026-12-22" to 60))
        assertEquals(2, Streaks.of(g, "Read", h, today))
        assertEquals("2 weeks in a row", Streaks.words(g, 2))
    }

    @Test fun oneIsNotARunAndMonthsAreNotCounted() {
        assertNull(Streaks.words(Goal(true, 60, "day"), 1))
        assertEquals(0, Streaks.of(Goal(true, 60, "month"), "Read", history(3, mapOf(today to 600)), today))
        assertEquals(0, Streaks.of(Goal(true, 60, "day"), "Read", emptyList(), today))
    }
}
