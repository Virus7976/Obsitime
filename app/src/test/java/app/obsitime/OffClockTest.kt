package app.obsitime

import app.obsi.core.time.TimeOffClock
import app.obsi.core.time.Lines
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeShared
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsi.core.time.Now
import app.obsitime.data.DayReview
import app.obsitime.data.GoalNow
import app.obsitime.data.GoalPing
import app.obsitime.data.OffClock
import app.obsitime.data.Plan
import app.obsitime.data.Ranges
import app.obsitime.data.TimeReport
import app.obsitime.data.UsualSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OffClockTest {
    private val none = TimeOffClock.Clock()

    @Test fun sleepAndNapAreOffByDefaultAtAnyLevel() {
        assertTrue(none.isOff("Sleep"))
        assertTrue(none.isOff("life/SLEEP"))
        assertTrue(none.isOff("Nap"))
        assertTrue(none.isOff("Sleep/Deep"))
        assertFalse(none.isOff("Sleepy podcast"))
        assertFalse(none.isOff("School"))
    }

    @Test fun ownSwitchBeatsParentAndDefault() {
        val c = TimeOffClock.Clock(mapOf("sleep" to false, "rest" to true, "rest/walk" to false))
        assertFalse(c.isOff("Sleep"))
        assertFalse(c.isOff("Sleep/Deep"))
        assertTrue(c.isOff("Rest/Couch"))
        assertFalse(c.isOff("Rest/Walk"))
        // A child named Nap under a path set to count is still off (its own name says so).
        assertTrue(TimeOffClock.Clock(mapOf("life" to false)).isOff("Life/Nap"))
    }

    @Test fun tagTakesOneEntryOff() {
        val d = day("2026-12-30", listOf(e("2026-12-30", "a", hm(9), hm(10), "School", note = "lie down #off")))
        assertTrue(none.isOff(d.entries[0]))
    }

    @Test fun countKeepsEntriesAndGapsButNotTotals() {
        val raw = day(
            "2026-12-30",
            listOf(
                e("2026-12-30", "s", 0, hm(7), "Life/Sleep", rating = 5),
                e("2026-12-30", "w", hm(8), hm(10), "Life/Work", rating = 4),
                e("2026-12-30", "t", hm(10), hm(11), "School", note = "#off"),
            ),
        )
        val d = TimeOffClock.count(raw, none)
        assertEquals(3, d.entries.size)
        assertEquals(raw.gaps, d.gaps)
        assertEquals(raw.untracked, d.untracked)
        assertEquals(120, d.total)
        assertEquals(120, d.rated)
        assertEquals(120, d.good)
        assertEquals(4.0, d.rating!!, 0.001)
        assertEquals(120, d.rolled["life"])
        // A goal on Sleep still sees Sleep's own minutes.
        assertEquals(420, d.rolled["life/sleep"])
        assertNull(d.rolled["school"])
        // Twice is the same as once.
        assertEquals(d, TimeOffClock.count(d, none))
        // Switched back to counting: the counted day is counted again from its entries.
        val back = TimeOffClock.count(d, TimeOffClock.Clock(mapOf("life/sleep" to false)))
        assertEquals(540, back.total)
    }

    @Test fun countedRolledDropsOffPaths() {
        val m = TimeOffClock.countedRolled(mapOf("sleep" to 400, "school" to 60, "life/nap" to 20, "life" to 30), clock = none)
        assertEquals(setOf("school", "life"), m.keys)
    }

    @Test fun readsTheColumnAnyCaseAndKeepsMissingAsDefault() {
        val text = "---\ntotals: true\n---\n| Path | Colour | Goal | Keywords | Old names | Off the clock |\n| --- | --- | --- | --- | --- | --- |\n" +
            "| Sleep |  |  |  |  | no |\n| Rest | #aabbcc |  |  |  | yes |\n| School |  |  |  |  |  |\n"
        val c = TimeOffClock.read(text)
        assertEquals(mapOf("sleep" to false, "rest" to true), c.set)
        assertEquals(TimeOffClock.Clock(), TimeOffClock.read("no table here"))
        assertEquals(TimeOffClock.Clock(), TimeOffClock.read(null))
    }

    @Test fun writeAddsColumnAndRowAndKeepsOtherCells() {
        val text = TimeShared.newSharedFile().replace("| ---- | ------ | ---- | -------- | --------- |\n", "| ---- | ------ | ---- | -------- | --------- |\n| School | #ff0000 | 1h a day | math | Old School |\n")
        val l = Lines(text)
        TimeOffClock.write(l, "Life/Sleep", false)
        TimeOffClock.write(l, "School", true)
        val out = l.toString()
        assertTrue(out, out.contains("| Path | Colour | Goal | Keywords | Old names | Off the clock |"))
        assertEquals(mapOf("life/sleep" to false, "school" to true), TimeOffClock.read(out).set)
        // Core still reads every other cell of the row.
        val school = TimeShared.readRows(out).first { it.path == "School" }
        assertEquals(PathRow("School", "#ff0000", "1h a day", listOf("math"), listOf("Old School"), offClock = true), school)
        // Back to following: the cell empties, the row stays.
        val l2 = Lines(out)
        TimeOffClock.write(l2, "school", null)
        assertEquals(mapOf("life/sleep" to false), TimeOffClock.read(l2.toString()).set)
    }

    @Test fun aRowRewrittenFromWhatWasReadKeepsTheColumn() {
        val text = "| Path | Colour | Goal | Keywords | Old names | Off the clock |\n| --- | --- | --- | --- | --- | --- |\n| Rest |  |  |  |  | yes |\n"
        val l = Lines(text)
        // What the app does: read the row, give it a new colour, add a row of its own.
        val rest = TimeShared.readRows(l).first { it.path == "Rest" }
        assertEquals(true, rest.offClock)
        TimeShared.setRow(l, rest.copy(colour = "#112233"))
        TimeShared.setRow(l, PathRow("Gym"))
        assertEquals(mapOf("rest" to true), TimeOffClock.read(l.toString()).set)
    }

    @Test fun writeKeepsCrlf() {
        val l = Lines("| Path | Colour |\r\n| --- | --- |\r\n| Rest |  |\r\n")
        TimeOffClock.write(l, "Rest", true)
        assertEquals("| Path | Colour | Off the clock |\r\n| --- | --- | ------------- |\r\n| Rest |  | yes |\r\n", l.toString())
    }

    @Test fun offeredOnlyNearItsTime() {
        val awake = "06:30-22:30"
        assertFalse(OffClock.offerable("Sleep", hm(12), emptyList(), awake, none))
        assertTrue(OffClock.offerable("Sleep", hm(22), emptyList(), awake, none))
        assertTrue(OffClock.offerable("Sleep", hm(2), emptyList(), awake, none))
        assertTrue(OffClock.offerable("School", hm(12), emptyList(), awake, none))
        val nap = listOf(UsualSlot("Nap", hm(14), 4, 5))
        assertTrue(OffClock.offerable("Nap", hm(14, 30), nap, awake, none))
        assertFalse(OffClock.offerable("Nap", hm(11), nap, awake, none))
        // Awake hours that cross midnight.
        assertTrue(OffClock.offerable("Sleep", hm(3), emptyList(), "10:00-02:00", none))
        assertFalse(OffClock.offerable("Sleep", hm(20), emptyList(), "10:00-02:00", none))
    }

    // ------------------------------------------------------------ Where it is left out (the default clock: Sleep is off)

    private val d = "2026-12-30"

    @Test fun noGoalPingOrGoalWordsWhileSleepRuns() {
        val x = TimeOffClock.count(day(d, listOf(e(d, "s", hm(22), null, "Sleep")), Now(d, hm(22, 5))), none)
        val run = x.entries.single()
        val rows = mapOf("sleep" to PathRow("Sleep", goal = "8h day"))
        assertNull(GoalPing.next(run, rows, x, 0L, 0L))
        assertNull(GoalNow.runningLine(run, rows, x, null, 0L))
    }

    @Test fun aParentGoalDoesNotCountSleepUnderIt() {
        val x = TimeOffClock.count(day(d, listOf(e(d, "n", hm(13), hm(14), "Life/Nap"), e(d, "r", hm(15), null, "Life/Read")), Now(d, hm(15))), none)
        val run = x.entries.first { it.running }
        val p = GoalPing.next(run, mapOf("life" to PathRow("Life", goal = "2h day")), x, 0L, 0L)!!
        // The nap's hour does not count toward Life: the full 2h is left.
        assertEquals(120 * 60_000L, p.atMs)
    }

    @Test fun planKeptLeavesSleepBlocksOut() {
        val x = TimeOffClock.count(day(d, listOf(e(d, "w", hm(9), hm(10), "Work"))), none)
        val plan = listOf(Plan.Item(0, hm(7), "Sleep", false, false), Plan.Item(hm(9), hm(10), "Work", false, false))
        val sc = Plan.score(plan, x)
        assertEquals(60, sc.planned)
        assertEquals(100, sc.percent)
        assertEquals(1, DayReview.summary(plan, x, emptyList()).blocks.size)
    }

    @Test fun whereItWentAndTheReportLeaveSleepOut() {
        val x = TimeOffClock.count(day(d, listOf(e(d, "s", 0, hm(7), "Sleep", rating = 5), e(d, "w", hm(9), hm(10), "Work", rating = 1))), none)
        assertEquals(listOf("Work" to 60), Ranges.whereItWent(listOf(x), ""))
        assertEquals(listOf("Work"), Ranges.ratings(listOf(x)).map { it.first })
        val s = TimeReport.summarize(x.entries.map { it.entry }, d, d)
        assertEquals(60, s.total)
        assertEquals(listOf("Work"), s.byPath.map { it.name })
    }

    @Test fun switchForWritesOnlyRealChoices() {
        assertNull(none.switchFor("Sleep", true))
        assertEquals(false, none.switchFor("Sleep", false))
        assertEquals(true, none.switchFor("Rest", true))
        assertNull(TimeOffClock.Clock(mapOf("rest" to true)).switchFor("Rest/Couch", true))
    }

    @Test fun quietColourIsSofter() {
        assertEquals(0x73FF0000, OffClock.quiet(0xFFFF0000.toInt()))
        // Toward a black background: about half as bright.
        assertEquals(0xFF730000.toInt(), OffClock.quiet(0xFFFF0000.toInt(), 0xFF000000.toInt()))
    }
}
