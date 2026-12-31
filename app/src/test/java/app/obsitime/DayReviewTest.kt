package app.obsitime

import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.DayReview
import app.obsitime.data.DayReview.Status
import app.obsitime.data.GoalNowItem
import app.obsitime.data.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import app.obsi.core.time.PathRow
import app.obsitime.system.Shortcuts
import org.junit.Test

class DayReviewTest {
    private val date = "2026-12-30"
    private fun item(a: Int, b: Int, path: String) = Plan.Item(a, b, path, critical = false, done = false)

    @Test fun keptWhenHalfIsTrackedInside() {
        val plan = listOf(item(hm(9), hm(10), "School/Math"))
        val d = day(date, listOf(e(date, "1", hm(9, 30), hm(10), "School/Math")))
        assertEquals(Status.KEPT, DayReview.blocks(plan, d).single().status)
    }

    @Test fun movedWhenThePathGotTheTimeLater() {
        val plan = listOf(item(hm(9), hm(10), "School/Math"))
        val d = day(date, listOf(e(date, "1", hm(14), hm(15), "School/Math")))
        val b = DayReview.blocks(plan, d).single()
        assertEquals(Status.MOVED, b.status)
        assertEquals(hm(14), b.movedTo)
        assertEquals(30, b.elsewhere)
    }

    @Test fun childPathCountsForTheBlock() {
        val plan = listOf(item(hm(9), hm(10), "School"))
        val d = day(date, listOf(e(date, "1", hm(16), hm(17), "School/Math")))
        assertEquals(Status.MOVED, DayReview.blocks(plan, d).single().status)
    }

    @Test fun missedWhenNothingWasTrackedOnThePath() {
        val plan = listOf(item(hm(9), hm(10), "School/Math"))
        val d = day(date, listOf(e(date, "1", hm(9), hm(10), "Reading")))
        assertEquals(Status.MISSED, DayReview.blocks(plan, d).single().status)
    }

    @Test fun aheadWhileTheBlockHasNotEnded() {
        val plan = listOf(item(hm(9), hm(10), "A"), item(hm(20), hm(21), "B"))
        val d = day(date, listOf(e(date, "1", hm(9), hm(10), "A")))
        assertEquals(listOf(Status.KEPT, Status.AHEAD), DayReview.blocks(plan, d, nowMin = hm(19)).map { it.status })
        // Once the day is over, the same block was missed.
        assertEquals(listOf(Status.KEPT, Status.MISSED), DayReview.blocks(plan, d).map { it.status })
    }

    @Test fun oneStretchOfMovedTimeIsNotCountedTwice() {
        // Two hour blocks of Math missed in their windows, and only 30 minutes of Math later: one moved, one missed.
        val plan = listOf(item(hm(9), hm(10), "Math"), item(hm(11), hm(12), "Math"))
        val d = day(date, listOf(e(date, "1", hm(15), hm(15, 30), "Math")))
        assertEquals(listOf(Status.MOVED, Status.MISSED), DayReview.blocks(plan, d).map { it.status })
    }

    @Test fun timeInsideAnotherBlockOfThePathIsNotMoved() {
        // Math tracked fully in the 11:00 block does not make the missed 9:00 block "moved".
        val plan = listOf(item(hm(9), hm(10), "Math"), item(hm(11), hm(12), "Math"))
        val d = day(date, listOf(e(date, "1", hm(11), hm(12), "Math")))
        assertEquals(listOf(Status.MISSED, Status.KEPT), DayReview.blocks(plan, d).map { it.status })
    }

    @Test fun noDayMeansEveryPastBlockMissed() {
        val plan = listOf(item(hm(9), hm(10), "A"))
        assertEquals(Status.MISSED, DayReview.blocks(plan, null).single().status)
    }

    @Test fun wordsLeaveOutZerosAndNullWithNoPlan() {
        val plan = listOf(item(hm(9), hm(10), "A"), item(hm(10), hm(11), "B"), item(hm(11), hm(12), "C"))
        val d = day(date, listOf(e(date, "1", hm(9), hm(10), "A"), e(date, "2", hm(13), hm(14), "B")))
        val s = DayReview.summary(plan, d, emptyList())
        assertEquals("1 kept · 1 moved · 1 missed", s.words)
        assertNull(DayReview.summary(emptyList(), d, emptyList()).words)
    }

    @Test fun goalsSplitIntoHitAndOpen() {
        val reached = GoalNowItem("Read", false, true, "day", 60, 60, "1h a day")
        val behind = GoalNowItem("Math", false, true, "day", 20, 60, "1h a day")
        val limitKept = GoalNowItem("Games", false, false, "day", 30, 60, "at most 1h")
        val limitOver = GoalNowItem("Phone", false, false, "day", 90, 60, "at most 1h")
        val (hit, open) = DayReview.goals(listOf(reached, behind, limitKept, limitOver))
        assertEquals(listOf("Read", "Games"), hit.map { it.path })
        assertEquals(listOf("Math", "Phone"), open.map { it.path })
    }

    @Test fun gapsAreLongEnoughAndPastOnly() {
        val d = day(date, listOf(e(date, "1", hm(9), hm(10), "A"), e(date, "2", hm(10, 10), hm(11), "B"), e(date, "3", hm(12), hm(13), "C")))
        val gaps = DayReview.gaps(d)
        assertEquals(listOf(hm(11) to hm(12)), gaps.map { it.start to it.end })
    }

    @Test fun outsideCutsWindowsOut() {
        assertEquals(listOf(9 to 10, 12 to 14), DayReview.outside(9, 14, listOf(10 to 12)))
        assertEquals(emptyList<Pair<Int, Int>>(), DayReview.outside(10, 12, listOf(9 to 13)))
    }

    @Test fun sameAsFillsOnlyFreeTime() {
        val tomorrow = listOf(item(hm(9), hm(10), "Gym"))
        val today = listOf(Plan.Item(hm(9), hm(10), "Math", false, true), Plan.Item(hm(11), hm(12), "Read", false, true))
        val next = DayReview.sameAs(tomorrow, today)
        assertEquals(listOf("Gym", "Read"), next.sortedBy { it.start }.map { it.path })
        assertEquals(false, next.any { it.done })
    }

    @Test fun reviewTimeIsThePhonesOwnElseHours() {
        val shared = "---\nrate-at: \"21:30\"\n---\n"
        assertEquals(hm(19), DayReview.reviewMinute("19:00", shared))
        assertEquals(hm(21, 30), DayReview.reviewMinute("", shared))
        assertEquals(hm(20), DayReview.reviewMinute("", null))
        assertEquals("a bad phone time falls back", hm(21, 30), DayReview.reviewMinute("25:00", shared))
    }

    @Test fun reviewShortcutOnlyInTheEveningAfterPlanToday() {
        val rows = emptyMap<String, PathRow>()
        val ranked = listOf("School", "Phone", "Body", "Music")
        assertEquals(listOf("School", "Phone", Shortcuts.PLAN, Shortcuts.REVIEW), Shortcuts.plan(ranked, rows, null, withPlan = true, withReview = true))
        assertEquals(listOf("stop:Work", "School", Shortcuts.PLAN, Shortcuts.REVIEW), Shortcuts.plan(ranked, rows, "Work", withPlan = true, withReview = true))
        assertTrue(Shortcuts.reviewDue(rated = false, rateAt = hm(20), minute = hm(20, 5)))
        assertFalse("before the review time", Shortcuts.reviewDue(rated = false, rateAt = hm(20), minute = hm(19)))
        assertFalse("once rated", Shortcuts.reviewDue(rated = true, rateAt = hm(20), minute = hm(21)))
    }
}
