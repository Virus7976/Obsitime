package app.obsitime

import app.obsi.core.time.Now
import app.obsi.core.time.PathRow
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.DayNote
import app.obsitime.data.GoalCell
import app.obsitime.data.GoalNow
import app.obsitime.data.Goals
import app.obsitime.data.Plan
import app.obsitime.data.Streaks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class GoalNowTest {
    // Wednesday 23 Dec 2026.
    private val d = "2026-12-23"
    private val utc = ZoneOffset.UTC

    private fun rows(vararg r: Pair<String, String>) = r.associate { (p, g) -> p.lowercase() to PathRow(p, goal = g) }

    /** Midnight of [date] in UTC, in ms, plus [minute]. */
    private fun ms(date: String, minute: Int) = java.time.LocalDate.parse(date).atStartOfDay(utc).toInstant().toEpochMilli() + minute * 60_000L

    // ---------------------------------------------------------------- One cell, time or count

    @Test fun aCellIsATimeGoalOrACountNeverBoth() {
        assertTrue(GoalCell.parse("≥ 1h day Mon-Fri") is GoalCell.Time)
        assertTrue(GoalCell.parse("5 times a day") is GoalCell.Count)
        assertTrue(GoalCell.parse("5 times a day +1 a week from 2026-12-01") is GoalCell.Count)
        assertNull(GoalCell.parse(""))
        assertNull(GoalCell.parse("someday"))
    }

    @Test fun cellsGoBackInTheFormHoursWrites() {
        assertEquals("≥ 1h day Mon-Fri", GoalCell.parse("1h day weekdays")!!.cell)
        assertEquals("≤ 30m day", GoalCell.parse("under 30m")!!.cell)
        assertEquals("5 times a day +1 a week from 2026-12-01", GoalCell.parse("5x a day +1 a week from 2026-12-01")!!.cell)
        assertEquals("5 times a day, +1 a week", GoalCell.parse("5 times a day +1 a week from 2026-12-01")!!.words)
        assertEquals("Once a day", GoalCell.parse("1 times a day")!!.words)
    }

    // ---------------------------------------------------------------- Progress over its own span

    @Test fun aDailyGoalCountsTodayAndEverythingUnderItsPath() {
        val t = day(d, listOf(e(d, "a", hm(8), hm(8, 40), "School/Math"), e(d, "b", hm(9), hm(9, 20), "School/Read"), e(d, "c", hm(10), hm(11), "Gym")))
        val g = GoalNow.forPath("School/Math", rows("School" to "1h day"), t, null)!!
        assertEquals("School", g.path)
        assertEquals(60, g.done)
        assertEquals(60, g.target)
        assertTrue(g.reached)
        assertEquals("Done", g.status)
    }

    @Test fun aWeekdayGoalSaysNothingAtTheWeekend() {
        val sat = "2026-12-26"
        val t = day(sat, listOf(e(sat, "a", hm(8), hm(9), "Read")))
        assertNull(GoalNow.forPath("Read", rows("Read" to "1h day Mon-Fri"), t, null))
        assertEquals(1, GoalNow.all(rows("Read" to "1h day Mon-Fri", "Gym" to "30m day"), t, null, emptyList()).size)
    }

    @Test fun aWeekGoalCountsTheWholeTargetOverTheWeekSoFar() {
        val dates = GoalNow.weekSoFar(d, 1) // Mon 21 .. Wed 23
        assertEquals(listOf("2026-12-21", "2026-12-22", d), dates)
        val week = days(dates, listOf(e("2026-12-21", "a", hm(8), hm(10), "Read"), e(d, "b", hm(8), hm(9), "Read")))
        val g = GoalNow.forPath("Read", rows("Read" to "10h week"), week.last(), week)!!
        assertEquals(180, g.done)
        assertEquals(600, g.target)
        assertEquals("7h to go", g.status)
        // While the week is still being read, a week goal shows nothing rather than a wrong number.
        assertNull(GoalNow.forPath("Read", rows("Read" to "10h week"), week.last(), null))
    }

    @Test fun theWeekStartsWhereSettingsSay() {
        // Sunday 27 Dec: a Monday week began on the 21st, a Sunday week begins that very day.
        assertEquals("2026-12-21", GoalNow.weekSoFar("2026-12-27", 1).first())
        assertEquals(listOf("2026-12-27"), GoalNow.weekSoFar("2026-12-27", 0))
        assertEquals("2026-12-20", GoalNow.weekSoFar(d, 0).first())
        assertEquals(1, GoalNow.weekStart(true))
        assertEquals(0, GoalNow.weekStart(false))
    }

    @Test fun weekStreaksFollowTheWeekStart() {
        val g = Goals.parse("2h week")!!
        // Sun 20 Dec has 2h. A Sunday week (20-26) is reached; a Monday week (21-27) is not yet.
        val dates = (0..3).map { app.obsi.core.time.TimeDates.addDays("2026-12-20", it) }
        val h = days(dates, listOf(e("2026-12-20", "a", hm(8), hm(10), "Read")))
        assertEquals(1, Streaks.of(g, "Read", h, d, weekStart = 0))
        assertEquals(0, Streaks.of(g, "Read", h, d, weekStart = 1))
    }

    @Test fun countGoalsTakeTodaysCount() {
        val t = day(d, emptyList())
        val counts = listOf(DayNote.Count("Outreach", "outreach", 3, 5))
        val g = GoalNow.all(rows("Outreach" to "5 times a day"), t, null, counts).single()
        assertTrue(g.count)
        assertEquals("3 of 5", g.value)
        assertEquals("2 more", g.status)
        assertEquals(0.6f, g.fill, 0.001f)
    }

    @Test fun aLimitSaysWhatIsLeftThenHowFarOver() {
        val t = day(d, listOf(e(d, "a", hm(8), hm(8, 20), "Phone")))
        val g = GoalNow.forPath("Phone", rows("Phone" to "under 30m day"), t, null)!!
        assertEquals("10m left", g.status)
        assertFalse(g.over)
        val t2 = day(d, listOf(e(d, "a", hm(8), hm(8, 45), "Phone")))
        val over = GoalNow.forPath("Phone", rows("Phone" to "under 30m day"), t2, null)!!
        assertTrue(over.over)
        assertEquals("15m over", over.status)
    }

    @Test fun goalsComeFirstOpenOnesFirstNearestFirst() {
        val t = day(d, listOf(e(d, "a", hm(8), hm(8, 50), "A"), e(d, "b", hm(9), hm(9, 10), "B"), e(d, "c", hm(10), hm(11), "C"), e(d, "x", hm(12), hm(12, 5), "Phone")))
        val list = GoalNow.all(rows("A" to "1h", "B" to "1h", "C" to "1h", "Phone" to "under 1h"), t, null, emptyList())
        assertEquals(listOf("A", "B", "C", "Phone"), list.map { it.path })
    }

    // ---------------------------------------------------------------- The running notification's words

    @Test fun runningLineSaysWhenTheGoalWillBeReached() {
        // 20 minutes of Read this morning; Read runs again from 10:00; the goal is 1h: reached at 10:40.
        val t = day(d, listOf(e(d, "a", hm(8), hm(8, 20), "Read"), e(d, "r", hm(10), null, "Read")), Now(d, hm(10, 5)))
        val run = t.entries.first { it.running }
        assertEquals("1h goal at 10:40", GoalNow.runningLine(run, rows("Read" to "1h day"), t, null, ms(d, hm(10)), utc))
    }

    @Test fun runningLineOnceReachedOrOverALimit() {
        val t = day(d, listOf(e(d, "a", hm(8), hm(9, 10), "Read"), e(d, "r", hm(10), null, "Read")), Now(d, hm(10, 5)))
        val run = t.entries.first { it.running }
        assertEquals("1h goal reached", GoalNow.runningLine(run, rows("Read" to "1h day"), t, null, ms(d, hm(10)), utc))
        assertEquals("Over the 1h limit", GoalNow.runningLine(run, rows("Read" to "under 1h day"), t, null, ms(d, hm(10)), utc))
        assertEquals("2h limit at 10:50", GoalNow.runningLine(run, rows("Read" to "under 2h day"), t, null, ms(d, hm(10)), utc))
    }

    @Test fun runningLineForAWeekGoalOnlyWhenItIsReachedToday() {
        val dates = GoalNow.weekSoFar(d, 1)
        val near = days(dates, listOf(e("2026-12-21", "a", hm(8), hm(17), "Read"), e(d, "r", hm(10), null, "Read")), Now(d, hm(10)))
        val run = near.last().entries.first { it.running }
        assertEquals("10h week goal at 11:00", GoalNow.runningLine(run, rows("Read" to "10h week"), near.last(), near, ms(d, hm(10)), utc))
        val far = days(dates, listOf(e(d, "r", hm(10), null, "Read")), Now(d, hm(10)))
        assertNull(GoalNow.runningLine(far.last().entries.first { it.running }, rows("Read" to "20h week"), far.last(), far, ms(d, hm(10)), utc))
        // Week not read yet: nothing.
        assertNull(GoalNow.runningLine(run, rows("Read" to "10h week"), near.last(), null, ms(d, hm(10)), utc))
    }

    // ---------------------------------------------------------------- Evening nudge

    @Test fun theEveningNudgeNamesWhatIsBehind() {
        val t = day(d, listOf(e(d, "a", hm(8), hm(8, 20), "Read"), e(d, "b", hm(9), hm(10), "Gym"), e(d, "c", hm(11), hm(11, 10), "Phone")))
        val counts = listOf(DayNote.Count("Outreach", "outreach", 3, 5))
        val all = GoalNow.all(rows("Read" to "1h day", "Gym" to "1h day", "Phone" to "under 1h", "Outreach" to "5 times a day", "Write" to "5h week"), t, emptyList(), counts)
        val behind = GoalNow.behind(all)
        assertEquals(listOf("Outreach", "Read"), behind.map { it.path }.sorted())
        assertEquals("2 goals to go today" to "Read 40m to go, Outreach 2 more", GoalNow.nudgeWords(behind.sortedByDescending { it.path }))
        assertEquals("Read: 40m to go today" to "Your goal is 1h a day.", GoalNow.nudgeWords(behind.filter { it.path == "Read" }))
        assertNull(GoalNow.nudgeWords(emptyList()))
    }

    // ---------------------------------------------------------------- Plan

    @Test fun thePlanCoversWhatIsLeftFromNowOn() {
        val t = day(d, listOf(e(d, "a", hm(8), hm(8, 30), "Read")))
        val plan = listOf(
            Plan.Item(hm(7), hm(8), "Read", false, false), // past: not counted again
            Plan.Item(hm(13), hm(13, 30), "Read/Book", false, false),
            Plan.Item(hm(14), hm(15), "Gym", false, false),
        )
        val c = GoalNow.cover(rows("Read" to "2h day", "Gym" to "30m day", "Phone" to "under 1h"), d, plan, t, hm(12))
        assertEquals(listOf("Gym", "Read"), c.map { it.path })
        val read = c.first { it.path == "Read" }
        assertEquals(30, read.planned)
        assertEquals(60, read.short)
        assertEquals("Goal 2h a day · 1h more to plan", read.line)
        assertEquals("Goal 30m a day · planned", c.first { it.path == "Gym" }.line)
        assertEquals("Read needs 1h more", GoalNow.coverWords(c))
        assertEquals("Read", GoalNow.coverFor("Read/Book", c)!!.path)
        assertEquals(listOf("Read", "Gym", "Work"), GoalNow.suggestFirst(listOf("Gym", "Work", "read"), c))
    }

    @Test fun aDayAheadCountsItsWholePlanAndNothingDone() {
        val tomorrow = "2026-12-24"
        val t = day(d, listOf(e(d, "a", hm(8), hm(10), "Read")))
        val c = GoalNow.cover(rows("Read" to "2h day"), tomorrow, listOf(Plan.Item(hm(7), hm(8), "Read", false, false)), t, null).single()
        assertEquals(0, c.done)
        assertEquals(60, c.short)
    }

    @Test fun theEditorKeepsWhatItCannotShow() {
        // 1h 32m from Hours shows as 1h 30m on the wheels; untouched, the 32 minutes are kept.
        assertEquals(92, app.obsitime.data.Goals.wheelMinutes(92, 1, 6, 1, 6))
        assertEquals(95, app.obsitime.data.Goals.wheelMinutes(92, 1, 6, 1, 7))
        assertEquals(120, app.obsitime.data.Goals.wheelMinutes(null, 1, 0, 2, 0))
        // A week can hold more than 40 hours; a day only 24.
        assertEquals(168, app.obsitime.data.Goals.maxHours("week"))
        assertEquals(168, app.obsitime.data.Goals.maxHours("month"))
        assertEquals(24, app.obsitime.data.Goals.maxHours("day"))
    }

    @Test fun anUntouchedGoalWritesNothing() {
        val hours = GoalCell.parse("≥ 1 hr day")
        val same = GoalCell.parse("≥ 1h day")
        assertFalse(GoalNow.changed(hours, same))
        // All seven days is every day.
        val all = (hours as GoalCell.Time).copy(goal = hours.goal.copy(days = java.time.DayOfWeek.values().toSet()))
        assertFalse(GoalNow.changed(hours, all))
        assertTrue(GoalNow.changed(hours, GoalCell.parse("≥ 2h day")))
        assertTrue(GoalNow.changed(hours, null))
        assertFalse(GoalNow.changed(null, null))
        // A month goal stays a month goal and its cell is one Hours reads.
        val month = GoalCell.parse("≥ 20h month") as GoalCell.Time
        assertEquals("month", month.goal.per)
        assertEquals("≥ 20h month", month.cell)
        assertEquals(month, GoalCell.parse(month.cell))
    }
}
