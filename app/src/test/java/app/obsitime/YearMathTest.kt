package app.obsitime

import app.obsi.core.time.TimeDates
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.WidgetState
import app.obsitime.data.YearMath
import app.obsitime.system.RunningNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The year heatmap per path, the Now widget's quick starts, and the running card's Start buttons. */
class YearMathTest {
    private fun year(mins: Map<String, Int>, path: String = "School/Piano") =
        days(TimeDates.dateRange("2026-01-01", "2026-01-10"), mins.map { (d, m) -> e(d, "p$d", hm(9), hm(9) + m, path) })

    @Test fun cellsRunsAndTotals() {
        val list = year(mapOf("2026-01-02" to 30, "2026-01-03" to 30, "2026-01-04" to 60, "2026-01-07" to 15, "2026-01-08" to 20))
        val y = YearMath.pathYear(list, 2026, "2026-01-08", "School")
        assertEquals(8, y.cells.size)
        assertEquals(5, y.days)
        assertEquals(155, y.minutes)
        assertEquals(3, y.longest)
        assertEquals(2, y.current)
        assertEquals("5 days · 2h 35m · best run 3 days · 2 in a row now", y.words)
        assertEquals(0f, y.cells[0].fill)
        assertTrue(y.cells.filter { it.minutes > 0 }.all { it.fill in 0.2f..1f })
    }

    @Test fun todayWithNothingYetDoesNotBreakTheRun() {
        val list = year(mapOf("2026-01-06" to 30, "2026-01-07" to 30))
        assertEquals(2, YearMath.pathYear(list, 2026, "2026-01-08", "School/Piano").current)
    }

    @Test fun aDailyGoalFillsTheCellsThatReachedIt() {
        val list = year(mapOf("2026-01-02" to 30, "2026-01-03" to 15))
        val y = YearMath.pathYear(list, 2026, "2026-01-10", "School/Piano", dailyGoal = 30)
        assertEquals(1f, y.cells.first { it.date == "2026-01-02" }.fill)
        assertTrue(y.cells.first { it.date == "2026-01-03" }.fill < 1f)
    }

    @Test fun nowWidgetQuickStarts() {
        val q = WidgetState.quick(listOf("Work", "Read"), listOf("Read", "Gym", "Old"), listOf("Cook", "Walk", "Sleep"), running = "Work", archived = setOf("old"))
        assertEquals(listOf("Read", "Gym", "Cook", "Walk"), q)
    }

    @Test fun runningCardOffersTheTwoLikeliestOthers() {
        assertEquals(listOf("Read", "Gym"), RunningNotice.switchPicks("Work", listOf("work", "Read", "read", "Gym", "Cook")))
        assertEquals(emptyList<String>(), RunningNotice.switchPicks("Work", listOf("Work")))
    }
}
