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
        assertEquals(listOf("2026-12-31"), PlanGrid.visibleDates(PlanGrid.DAY_VIEW, "2026-12-31", 1))
        assertEquals(listOf("2026-12-31", "2027-01-01", "2027-01-02"), PlanGrid.visibleDates(PlanGrid.THREE_DAYS, "2026-12-31", 1))
        val mon = PlanGrid.visibleDates(PlanGrid.WEEK, "2026-12-31", 1)
        assertEquals("2026-12-28", mon.first())
        assertEquals("2027-01-03", mon.last())
        assertEquals("2026-12-27", PlanGrid.visibleDates(PlanGrid.WEEK, "2026-12-31", 0).first())
        // A Sunday opens its own week when weeks start on Sunday, the week before when they start on Monday.
        assertEquals("2027-01-03", PlanGrid.weekStart("2027-01-03", weekStart = 0))
        assertEquals("2026-12-28", PlanGrid.weekStart("2027-01-03", weekStart = 1))
        // Saturday weeks (week-start: sat): Thursday 31 Dec is in the week from Saturday 26 Dec.
        assertEquals("2026-12-26", PlanGrid.visibleDates(PlanGrid.WEEK, "2026-12-31", 6).first())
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

    // Jake, on the phone: "when I drag a new block after an old one it just extends the other one".

    @Test fun pressingFreeTimeRightAfterTheHeldBlockIsFreeNotItsHandle() {
        val a = item(hm(9), hm(10), "A")
        // A new block is held after it is made. A press 2 minutes below its end (under the old 22dp handle zone) was its handle.
        assertEquals(PlanGrid.Press.Free, PlanGrid.pressAt(listOf(a), a, hm(10) + 2f, 15f))
        // Exactly on its end is the free time after it too.
        assertEquals(PlanGrid.Press.Free, PlanGrid.pressAt(listOf(a), a, hm(10).toFloat(), 15f))
        // And just above its start is free time, never its top handle.
        assertEquals(PlanGrid.Press.Free, PlanGrid.pressAt(listOf(a), a, hm(9) - 1f, 15f))
    }

    @Test fun theHandlesAreInsideTheHeldBlockOnly() {
        val a = item(hm(9), hm(10), "A")
        val b = item(hm(10), hm(11), "B")
        assertEquals(PlanGrid.Press.Edge(a, top = true), PlanGrid.pressAt(listOf(a, b), a, hm(9) + 5f, 15f))
        assertEquals(PlanGrid.Press.Edge(a, top = false), PlanGrid.pressAt(listOf(a, b), a, hm(10) - 5f, 15f))
        assertEquals(PlanGrid.Press.Body(a), PlanGrid.pressAt(listOf(a, b), a, hm(9, 30).toFloat(), 15f))
        // The block right after the held one is that block, not the held one's bottom handle.
        assertEquals(PlanGrid.Press.Body(b), PlanGrid.pressAt(listOf(a, b), a, hm(10) + 2f, 15f))
        // A block that is not held has no handles.
        assertEquals(PlanGrid.Press.Body(b), PlanGrid.pressAt(listOf(a, b), a, hm(10, 59).toFloat(), 15f))
        // A short held block keeps a body to grab: each handle is at most a third of it.
        val short = item(hm(12), hm(12, 15), "S")
        assertEquals(PlanGrid.Press.Body(short), PlanGrid.pressAt(listOf(short), short, hm(12) + 7f, 15f))
    }

    @Test fun aNewBlockStopsAtItsNeighbours() {
        val a = item(hm(9), hm(10), "A")
        val c = item(hm(11), hm(12), "C")
        // Held at 10:00 and dragged down to 12:30: it stops at C's start.
        val r = PlanGrid.createIn(listOf(a, c), hm(10), hm(12, 30), 30)!!
        assertEquals(hm(10), r.first); assertEquals(hm(11), r.last + 1)
        // Dragged up past A: it stops at A's end.
        val up = PlanGrid.createIn(listOf(a, c), hm(10, 40), hm(8), 30)!!
        assertEquals(hm(10), up.first); assertEquals(hm(11), up.last + 1)
        // A block that ends off the grid (09:45, 30 minute slots): a hold at 09:50 starts at 09:45, not 09:30.
        val off = item(hm(9), hm(9, 45), "Off")
        val h = PlanGrid.createIn(listOf(off), hm(9, 50), hm(9, 50), 30)!!
        assertEquals(hm(9, 45), h.first); assertEquals(hm(10), h.last + 1)
        // Inside a block is not free time.
        assertNull(PlanGrid.createIn(listOf(a), hm(9, 30), hm(9, 30), 30))
        // The default length stops at the next block too.
        assertEquals(60, PlanGrid.roomAfter(listOf(a, c), hm(10)))
        assertEquals(0, PlanGrid.roomAfter(listOf(a), hm(9, 30)))
    }

    @Test fun aNewBlockOfTheSamePathNeverJoinsTheOneBefore() {
        val a = item(hm(9), hm(10), "School/Math")
        val next = PlanGrid.created(listOf(a), "School/Math", hm(10), 60)
        assertEquals(listOf(a, item(hm(10), hm(11), "School/Math")), next)
        // Moving or resizing a block against one of the same path does not join them either.
        val b = item(hm(11), hm(12), "School/Math")
        assertEquals(listOf(a, item(hm(10), hm(11), "School/Math")), PlanGrid.replaced(listOf(a, b), b, b.copy(start = hm(10), end = hm(11))))
        // Both stay two lines in the note.
        assertEquals(next, Plan.parse(Plan.write("", next)))
    }

    @Test fun aCreateDragIntoTheNextBlockIsBlockedAndSaysSo() {
        val plan = listOf(item(hm(10), hm(11), "Work"))
        // From 09:00 dragged to 09:40: room enough, not blocked.
        assertFalse(PlanGrid.createBlocked(plan, hm(9), hm(9, 40), 30))
        // Dragged into the 10:00 block: the ghost stops at 10:00 and it is blocked.
        assertEquals(hm(10), PlanGrid.createIn(plan, hm(9), hm(10, 20), 30)!!.last + 1)
        assertTrue(PlanGrid.createBlocked(plan, hm(9), hm(10, 20), 30))
        // Upward into a block that ends at 08:00.
        val before = listOf(item(hm(7), hm(8), "Gym"))
        assertTrue(PlanGrid.createBlocked(before, hm(9), hm(7, 30), 30))
        // A press inside a block makes nothing, so nothing to block.
        assertFalse(PlanGrid.createBlocked(plan, hm(10, 15), hm(12), 30))
    }

    @Test fun addABlockPlansOnTheHeldDayElseTodayElseTheFirst() {
        val week = listOf("2026-12-28", "2026-12-29", "2026-12-30", "2026-12-31", "2027-01-01", "2027-01-02", "2027-01-03")
        assertEquals("2026-12-31", PlanGrid.addDay(week, "2026-12-31", null))
        assertEquals("2027-01-02", PlanGrid.addDay(week, "2026-12-31", "2027-01-02"))
        // A held day that is not shown any more is ignored.
        assertEquals("2026-12-31", PlanGrid.addDay(week, "2026-12-31", "2027-02-01"))
        // Next week: today is not shown, so its first day.
        val next = week.map { app.obsi.core.time.TimeDates.addDays(it, 7) }
        assertEquals(next.first(), PlanGrid.addDay(next, "2026-12-31", null))
    }
}
