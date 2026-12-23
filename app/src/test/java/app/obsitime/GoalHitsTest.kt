package app.obsitime

import app.obsi.core.time.Entry
import app.obsi.core.time.TimeDates
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.GoalHits
import app.obsitime.data.Goals
import app.obsitime.data.TimeReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalHitsTest {
    /** [minutes] of [path] at 9:00 on each date, plus an hour of Other at 14:00 so every day is tracked. */
    private fun log(path: String, minutes: Map<String, Int>, tracked: Boolean = true): List<Entry> = minutes.flatMap { (d, m) ->
        listOfNotNull(
            if (m > 0) e(d, "p$d", hm(9), hm(9) + m, path) else null,
            if (tracked) e(d, "o$d", hm(14), hm(15), "Other") else null,
        )
    }

    @Test fun dailyGoalCountsTodayOnlyOnceReached() {
        val dates = TimeDates.dateRange("2026-12-01", "2026-12-04") // Tue to Fri
        val g = Goals.parse("≥ 30m day")!!
        val list = days(dates, log("Reading", mapOf("2026-12-01" to 40, "2026-12-02" to 10, "2026-12-03" to 30, "2026-12-04" to 10)))
        assertEquals(GoalHits(2, 3, "day", true), Goals.hits(g, "Reading", list, today = "2026-12-04"))
        val reached = days(dates, log("Reading", mapOf("2026-12-01" to 40, "2026-12-02" to 10, "2026-12-03" to 30, "2026-12-04" to 45)))
        assertEquals(GoalHits(3, 4, "day", true), Goals.hits(g, "Reading", reached, today = "2026-12-04"))
        assertEquals("Hit 3 of 4 days", Goals.hits(g, "Reading", reached, today = "2026-12-04")!!.words)
    }

    @Test fun onlyTheGoalsWeekdaysCount() {
        val dates = TimeDates.dateRange("2026-12-04", "2026-12-07") // Fri, Sat, Sun, Mon
        val g = Goals.parse("≥ 30m day Mon-Fri")!!
        val list = days(dates, log("Work", dates.associateWith { 60 }))
        assertEquals(GoalHits(2, 2, "day", true), Goals.hits(g, "Work", list, today = "2026-12-08"))
    }

    @Test fun aLimitCountsOnlyTrackedDaysAndAPassedLimitTodayAtOnce() {
        val dates = TimeDates.dateRange("2026-12-01", "2026-12-04")
        val g = Goals.parse("≤ 1h day")!!
        val entries = log("Games", mapOf("2026-12-01" to 30, "2026-12-02" to 90, "2026-12-04" to 70))
        val list = days(dates, entries)
        // 3 December had nothing at all tracked: not counted either way. Today is already over: missed.
        assertEquals(GoalHits(1, 3, "day", false), Goals.hits(g, "Games", list, today = "2026-12-04"))
        assertEquals("Kept on 1 of 3 days", Goals.hits(g, "Games", list, today = "2026-12-04")!!.words)
    }

    @Test fun weeklyGoalsCountWholeWeeksAndTheRunningWeekOnceReached() {
        val dates = TimeDates.dateRange("2026-11-30", "2026-12-22")
        val g = Goals.parse("≥ 2h week")!!
        val list = days(dates, log("Piano", mapOf("2026-12-01" to 180, "2026-12-08" to 60, "2026-12-15" to 120), tracked = false))
        assertEquals(GoalHits(2, 3, "week", true), Goals.hits(g, "Piano", list, today = "2026-12-22"))
        // A range that starts mid-week leaves the cut week out.
        val cut = list.filter { it.date >= "2026-12-03" }
        assertEquals(GoalHits(1, 2, "week", true), Goals.hits(g, "Piano", cut, today = "2026-12-22"))
    }

    @Test fun monthlyGoalsAndEmptyRangesHaveNoHits() {
        val dates = TimeDates.dateRange("2026-12-01", "2026-12-04")
        val list = days(dates, log("Reading", mapOf("2026-12-01" to 40)))
        assertNull(Goals.hits(Goals.parse("≥ 10h month")!!, "Reading", list, "2026-12-04"))
        assertNull(Goals.hits(Goals.parse("≥ 30m day")!!, "Reading", emptyList(), "2026-12-04"))
    }

    @Test fun theReportListsEachGoal() {
        val s = TimeReport.summarize(listOf(e("2026-12-01", "a", hm(9), hm(10), "Reading")), "2026-12-01", "2026-12-31")
            .copy(goals = listOf(TimeReport.GoalLine("Reading", "30m a day", 60, 900, "Hit 1 of 30 days")))
        val md = TimeReport.markdown(s)
        assertTrue(md.contains("## Goals"))
        assertTrue(md.contains("| Reading | 30m a day | 1h of 15h | Hit 1 of 30 days |"))
        assertTrue(TimeReport.doc(s).blocks.any { it.toString().contains("Hit 1 of 30 days") })
        // Without goals the report is as it always was.
        assertTrue(!TimeReport.markdown(s.copy(goals = emptyList())).contains("## Goals"))
    }
}
