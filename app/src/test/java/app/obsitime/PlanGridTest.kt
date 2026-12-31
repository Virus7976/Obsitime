package app.obsitime

import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Plan
import app.obsitime.data.PlanGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanGridTest {
    private fun item(s: Int, e: Int, path: String, critical: Boolean = false, done: Boolean = false) = Plan.Item(s, e, path, critical, done)

    @Test fun snapsToTheSlot() {
        assertEquals(hm(9), PlanGrid.floorTo(hm(9, 29), 30))
        assertEquals(hm(9, 30), PlanGrid.roundTo(hm(9, 15), 30))
        assertEquals(hm(9), PlanGrid.roundTo(hm(9, 14), 30))
        assertEquals(hm(9, 15), PlanGrid.roundTo(hm(9, 8), 15))
        assertEquals(hm(10), PlanGrid.roundTo(hm(9, 31), 60))
    }

    @Test fun aDragDownMakesTheBlockItCovered() {
        // Pressed at 09:10, dragged to 10:40, 30 minute slots: 09:00 to 11:00.
        val r = PlanGrid.createRange(hm(9, 10), hm(10, 40), 30)
        assertEquals(hm(9), r.first)
        assertEquals(hm(11), r.last + 1)
    }

    @Test fun aDragUpWorksTooAndAHoldIsOneSlot() {
        val up = PlanGrid.createRange(hm(14, 5), hm(12, 50), 15)
        assertEquals(hm(12, 45), up.first)
        assertEquals(hm(14, 15), up.last + 1)
        val hold = PlanGrid.createRange(hm(8, 20), hm(8, 25), 60)
        assertEquals(hm(8), hold.first)
        assertEquals(hm(9), hold.last + 1)
    }

    @Test fun aDragNeverLeavesTheDay() {
        val r = PlanGrid.createRange(hm(23, 10), 2000, 30)
        assertEquals(hm(23), r.first)
        assertEquals(24 * 60, r.last + 1)
        val early = PlanGrid.createRange(hm(0, 20), -50, 30)
        assertEquals(0, early.first)
    }

    @Test fun moveKeepsTheGrabPointUnderTheFinger() {
        val p = item(hm(9), hm(10), "School/Math")
        // Grabbed 20 minutes in, finger at 13:00: start 12:40, snapped to the nearest slot, 12:30.
        assertEquals(hm(12, 30), PlanGrid.movedStart(p, hm(13), 20, 30))
        assertEquals(hm(13), PlanGrid.movedStart(p, hm(13, 20), 20, 30))
        // Never past the day's end.
        assertEquals(hm(23), PlanGrid.movedStart(p, hm(23, 59), 0, 30))
        assertEquals(0, PlanGrid.movedStart(p, 5, 30, 30))
    }

    @Test fun resizeSnapsAndKeepsOneSlot() {
        val p = item(hm(9), hm(10), "A")
        assertEquals(hm(11, 30), PlanGrid.resized(p, top = false, finger = hm(11, 20), slot = 30).end)
        assertEquals(hm(9, 30), PlanGrid.resized(p, top = false, finger = hm(8), slot = 30).end)
        assertEquals(hm(8, 15), PlanGrid.resized(p, top = true, finger = hm(8, 10), slot = 15).start)
        assertEquals(hm(9, 30), PlanGrid.resized(p, top = true, finger = hm(12), slot = 30).start)
    }

    @Test fun movingOverABlockCutsItBackAndKeepsTheTick() {
        val a = item(hm(9), hm(10), "A", done = true)
        val b = item(hm(10), hm(12), "B")
        val next = PlanGrid.replaced(listOf(a, b), a, a.copy(start = hm(10), end = hm(11)))
        assertEquals(listOf(item(hm(10), hm(11), "A", done = true), item(hm(11), hm(12), "B")), next)
    }

    @Test fun moveToAnotherDayChangesBothDays() {
        val a = item(hm(9), hm(10), "A", critical = true)
        val b = item(hm(9, 30), hm(11), "B")
        val plans = mapOf("2027-01-01" to listOf(a), "2027-01-02" to listOf(b))
        val out = PlanGrid.moveAcross(plans, "2027-01-01", "2027-01-02", a, hm(8))
        assertEquals(emptyList<Plan.Item>(), out["2027-01-01"])
        assertEquals(listOf(item(hm(8), hm(9), "A", critical = true), b), out["2027-01-02"])
        // Within one day only that day changes.
        assertEquals(setOf("2027-01-01"), PlanGrid.moveAcross(plans, "2027-01-01", "2027-01-01", a, hm(14)).keys)
    }

    /** Both days' notes get Hours' exact block: the old day keeps its other lines, a day with no note gets a new one. */
    @Test fun aMoveWritesBothDailyNotesAsHoursDoes() {
        val a = item(hm(9), hm(10), "School/Math")
        val keep = item(hm(13), hm(14), "Gym")
        val dayOne = "---\ntags: daily\n---\n# Fri\n\n%% hours-plan %%\n- [ ] 09:00 – 10:00 **School/Math**\n- [ ] 13:00 – 14:00 **Gym**\n%% /hours-plan %%\n\n## Notes\nmine\n"
        val out = PlanGrid.moveAcross(mapOf("2027-01-01" to listOf(a, keep), "2027-01-05" to emptyList()), "2027-01-01", "2027-01-05", a, hm(10, 30))
        val one = Plan.write(dayOne, out.getValue("2027-01-01"))
        assertTrue(Plan.onlyPlanChanged(dayOne, one))
        assertEquals("---\ntags: daily\n---\n# Fri\n\n%% hours-plan %%\n- [ ] 13:00 – 14:00 **Gym**\n%% /hours-plan %%\n\n## Notes\nmine\n", one)
        // The far day had no note: savePlan makes it from the template, else writes this into a new file.
        val five = Plan.write("", out.getValue("2027-01-05"))
        assertEquals("%% hours-plan %%\n- [ ] 10:30 – 11:30 **School/Math**\n%% /hours-plan %%", five.trimEnd())
        assertEquals(out["2027-01-05"], Plan.parse(five))
    }

    @Test fun duplicateGoesInTheFirstFreeTimeAfterAndNeverJoins() {
        val a = item(hm(9), hm(10), "A")
        val b = item(hm(10), hm(10, 30), "B")
        // B ends at 10:30; one slot apart from A's end is 10:30, free and not touching another A: 10:30 to 11:30.
        val next = PlanGrid.duplicate(listOf(a, b), a, 30)!!
        assertEquals(item(hm(10, 30), hm(11, 30), "A"), next.last())
        assertEquals(3, next.size)
        // Alone, the copy stays one slot away so it does not join the original.
        val alone = PlanGrid.duplicate(listOf(a), a, 30)!!
        assertEquals(listOf(a, item(hm(10, 30), hm(11, 30), "A")), alone)
        assertNull(PlanGrid.duplicate(listOf(item(hm(22, 30), hm(24), "Late")), item(hm(22, 30), hm(24), "Late"), 30))
    }

    @Test fun nextGapSkipsBusyTime() {
        val plan = listOf(item(hm(9), hm(10), "A"), item(hm(10, 15), hm(11), "B"))
        assertEquals(hm(11), PlanGrid.nextGap(plan, hm(9), 60, 30))
        assertEquals(hm(8), PlanGrid.nextGap(plan, hm(8), 60, 30))
    }

    @Test fun viewsShowTheRightDays() {
        // 2026-12-31 is a Thursday.
        assertEquals(listOf("2026-12-31"), PlanGrid.visibleDates(PlanGrid.DAY_VIEW, "2026-12-31", true))
        assertEquals(listOf("2026-12-31", "2027-01-01", "2027-01-02"), PlanGrid.visibleDates(PlanGrid.THREE_DAYS, "2026-12-31", true))
        val mon = PlanGrid.visibleDates(PlanGrid.WEEK, "2026-12-31", true)
        assertEquals("2026-12-28", mon.first())
        assertEquals("2027-01-03", mon.last())
        assertEquals("2026-12-27", PlanGrid.visibleDates(PlanGrid.WEEK, "2026-12-31", false).first())
        // A Sunday opens its own week when weeks start on Sunday, the week before when they start on Monday.
        assertEquals("2027-01-03", PlanGrid.weekStart("2027-01-03", mondayFirst = false))
        assertEquals("2026-12-28", PlanGrid.weekStart("2027-01-03", mondayFirst = true))
    }

    @Test fun planAheadLimit() {
        assertTrue(PlanGrid.canPlan("2026-12-31", "2027-06-01", 0))
        assertTrue(PlanGrid.canPlan("2026-12-31", "2027-01-01", 1))
        assertFalse(PlanGrid.canPlan("2026-12-31", "2027-01-02", 1))
        assertTrue(PlanGrid.canPlan("2026-12-31", "2026-12-01", 1))
        assertEquals(7, PlanGrid.daysBetween("2026-12-31", "2027-01-07"))
    }

    @Test fun gridHoursStretchToFit() {
        // Settings say 07:00 to midnight; a 05:30 block and now at 06:10 pull the start earlier.
        assertEquals(hm(7), PlanGrid.firstMinute(7, emptyList(), -1))
        assertEquals(hm(5), PlanGrid.firstMinute(7, listOf(item(hm(5, 30), hm(6), "A")), -1))
        assertEquals(hm(5), PlanGrid.firstMinute(7, emptyList(), hm(6, 10)))
        assertEquals(hm(18), PlanGrid.lastMinute(18, emptyList(), hm(7)))
        assertEquals(hm(20), PlanGrid.lastMinute(18, listOf(item(hm(19), hm(19, 30), "A")), hm(7)))
        assertEquals(24 * 60, PlanGrid.lastMinute(24, emptyList(), hm(7)))
    }
}
