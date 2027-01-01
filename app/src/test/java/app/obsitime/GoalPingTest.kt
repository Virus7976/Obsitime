package app.obsitime

import app.obsi.core.time.Now
import app.obsi.core.time.PathRow
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.GoalPing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalPingTest {
    private val d = "2026-12-23"
    private val min = 60_000L
    private val start = 1_000_000_000L

    private fun rows(vararg r: Pair<String, String>) = r.associate { (p, g) -> p.lowercase() to PathRow(p, goal = g) }

    @Test fun pingsWhenTheRunReachesWhatIsLeft() {
        // 20 minutes of Read this morning; Read runs again from 10:00; the goal is 1h: 40 more minutes.
        val x = day(d, listOf(e(d, "a", hm(8), hm(8, 20), "Read"), e(d, "r", hm(10), null, "Read")), Now(d, hm(10, 5)))
        val run = x.entries.first { it.running }
        val p = GoalPing.next(run, rows("Read" to "1h day"), x, start, start + 5 * min)!!
        assertEquals(start + 40 * min, p.atMs)
        assertEquals("Read: 1h today", GoalPing.title(p))
    }

    @Test fun noPingOnADayOff() {
        val x = day(d, listOf(e(d, "r", hm(10), null, "Read")), Now(d, hm(10, 5)))
        val run = x.entries.single()
        assertNull(GoalPing.next(run, rows("Read" to "1h day"), x, start, start, off = { it == d }))
        assertTrue(GoalPing.next(run, rows("Read" to "1h day"), x, start, start, off = { false }) != null)
    }

    @Test fun aParentsGoalCountsEverythingUnderIt() {
        val x = day(d, listOf(e(d, "a", hm(8), hm(9), "School/Math"), e(d, "r", hm(10), null, "School/Read")), Now(d, hm(10)))
        val run = x.entries.first { it.running }
        val p = GoalPing.next(run, rows("School" to "≥ 3h day"), x, start, start)!!
        assertEquals(start + 120 * min, p.atMs)
    }

    @Test fun aLimitSaysSo() {
        val x = day(d, listOf(e(d, "r", hm(10), null, "Phone")), Now(d, hm(10)))
        val p = GoalPing.next(x.entries.single(), rows("Phone" to "under 30m"), x, start, start)!!
        assertTrue(p.limit)
        assertEquals("Phone: 30m today, at your limit", GoalPing.title(p))
    }

    @Test fun noPingWhenPassedWeeklyOrNotToday() {
        val x = day(d, listOf(e(d, "a", hm(8), hm(9, 30), "Read"), e(d, "r", hm(10), null, "Read")), Now(d, hm(10)))
        val run = x.entries.first { it.running }
        // Already past the goal before this run.
        assertNull(GoalPing.next(run, rows("Read" to "1h day"), x, start, start))
        // A week goal has no daily moment.
        assertNull(GoalPing.next(run, rows("Read" to "10h week"), x, start, start))
        // 23 Dec 2026 is a Wednesday: a weekend goal does not count.
        assertNull(GoalPing.next(run, rows("Read" to "2h day weekends"), x, start, start))
        // No goal anywhere up the path.
        assertNull(GoalPing.next(run, rows("Gym" to "1h day"), x, start, start))
    }

    @Test fun aLateAlarmStillFindsItsGoalButALongPassedOneIsQuiet() {
        val x = day(d, listOf(e(d, "r", hm(10), null, "Read")), Now(d, hm(10)))
        val run = x.entries.single()
        val g = rows("Read" to "1h day")
        assertNull(GoalPing.next(run, g, x, start, start + 70 * min))
        assertEquals(start + 60 * min, GoalPing.next(run, g, x, start, start + 70 * min, lateMs = 90 * min)!!.atMs)
    }
}
