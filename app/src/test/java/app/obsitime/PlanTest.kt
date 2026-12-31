package app.obsitime

import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Plan
import app.obsi.core.time.TimeDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTest {
    /** Exactly what Hours writes (core/plan.ts writePlan), CRLF and a note line between the markers too. */
    private val note = "---\ntags: daily\n---\n# Thu\n\n## Plan\n%% hours-plan %%\r\n" +
        "- [ ] 09:30 – 11:00 **School/Math**\r\n" +
        "- [x] 08:00 – 08:30 **Exercise**\r\n" +
        "- [ ] 09:00 – 09:30 **Business/Outreach** #critical\r\n" +
        "a note of mine\r\n" +
        "%% /hours-plan %%\n\n## Notes\n- 10:00 – 11:00 **Not/Plan** ^t1\n"

    @Test fun readsWhatHoursWrites() {
        val p = Plan.parse(note)
        assertEquals(listOf("Exercise", "Business/Outreach", "School/Math"), p.map { it.path })
        assertEquals(Plan.Item(hm(9), hm(9, 30), "Business/Outreach", critical = true, done = false), p[1])
        assertTrue(p[0].done)
        assertEquals(hm(11), p[2].end)
    }

    @Test fun noMarkersNoPlan() {
        assertEquals(emptyList<Plan.Item>(), Plan.parse("- [ ] 09:00 – 09:30 **A**\n"))
        assertEquals(emptyList<Plan.Item>(), Plan.parse("%% hours-plan %%\n- [ ] 09:00 – 09:30 **A**\n"))
    }

    @Test fun dueSkipsTickedRunningAndStarted() {
        val p = Plan.parse(note)
        // 07:50: Exercise is ticked, Outreach starts in 70 minutes: nothing yet.
        assertNull(Plan.due(p, hm(7, 50), null, null))
        assertEquals("Business/Outreach", Plan.due(p, hm(8, 50), null, null)?.path)
        assertEquals("School/Math", Plan.due(p, hm(9, 20), null, "Business/Outreach")?.path)
        val started = day("2026-12-31", listOf(e("2026-12-31", "t1", hm(9, 2), null, "Business/Outreach")))
        assertEquals("School/Math", Plan.due(p, hm(9, 20), started, null)?.path)
    }

    @Test fun thenIsTheNextBlock() {
        val p = Plan.parse(note)
        assertEquals("School/Math", Plan.after(p, hm(9, 5), "Business/Outreach")?.path)
        assertNull(Plan.after(p, hm(11), null))
    }

    @Test fun plannedSlotsAreMarked() {
        val s = Plan.slots(Plan.parse(note))
        assertEquals(2, s.size)
        assertTrue(s.all { Plan.isPlanned(it) })
    }
    // ------------------------------------------------------------ Ported from Hours test/plan.test.ts

    private fun item(start: String, end: String, path: String, critical: Boolean = false): Plan.Item {
        fun m(t: String) = t.substring(0, 2).toInt() * 60 + t.substring(3).toInt()
        return Plan.Item(m(start), m(end), path, critical, false)
    }

    @Test fun aPlanIsWrittenBetweenMarkersAndReadBack() {
        val plan = listOf(item("09:30", "11:00", "School/Math"), item("09:00", "09:30", "Business/Outreach", true))
        val before = "---\ntags: daily\n---\n# Thursday\n\nSome words.\n"
        val text = Plan.write(before, plan)
        assertEquals(
            "---\ntags: daily\n---\n# Thursday\n\nSome words.\n\n%% hours-plan %%\n- [ ] 09:00 – 09:30 **Business/Outreach** #critical\n" +
                "- [ ] 09:30 – 11:00 **School/Math**\n%% /hours-plan %%\n",
            text,
        )
        assertEquals(listOf(plan[1], plan[0]), Plan.parse(text))
        assertTrue(Plan.onlyPlanChanged(before, text))
    }

    @Test fun planLinesNeverReadAsTrackedEntries() {
        val text = Plan.write("", listOf(item("09:00", "09:30", "Business/Outreach")))
        assertEquals(0, TimeDoc.parseDoc(text, "2026-12-31").entries.size)
    }

    @Test fun aPlanHeadingGetsThePlanUnderItAndRewritingKeepsTheRest() {
        val note = "# Day\n\n## Plan\n\n## Notes\nhello\n"
        val once = Plan.write(note, listOf(item("09:00", "10:00", "A")))
        assertTrue(once, once.endsWith("## Plan\n%% hours-plan %%\n- [ ] 09:00 – 10:00 **A**\n%% /hours-plan %%\n\n## Notes\nhello\n"))
        val twice = Plan.write(once, listOf(item("10:00", "10:30", "B", true)))
        assertEquals(1, Plan.parse(twice).size)
        assertTrue(twice.contains("## Notes\nhello"))
        assertTrue(Plan.onlyPlanChanged(once, twice))
        // An empty plan takes the markers away.
        assertEquals("# Day\n\n## Plan\n\n## Notes\nhello\n", Plan.write(twice, emptyList()))
    }

    @Test fun crlfNotesStayCrlfAndATickedLineStaysTicked() {
        val t = Plan.write("a\r\nb\r\n", listOf(item("09:00", "09:30", "A").copy(done = true)))
        assertFalse(Regex("[^\r]\n").containsMatchIn(t))
        assertTrue(Plan.parse(t)[0].done)
    }

    @Test fun aChangeOutsideThePlanIsCaught() {
        val a = Plan.write("words\n", listOf(item("09:00", "09:30", "A")))
        assertFalse(Plan.onlyPlanChanged(a, a.replace("words", "other")))
    }

    @Test fun addingGrowsABlockOfTheSamePathAndCutsWhatItCovers() {
        var p = Plan.add(emptyList(), "A", 540, 30, false)
        p = Plan.add(p, "A", 570, 30, false)
        assertEquals(listOf(Triple(540, 600, "A")), p.map { Triple(it.start, it.end, it.path) })
        p = Plan.add(p, "B", 555, 15, true)
        assertEquals(listOf(Triple(540, 555, "A"), Triple(555, 570, "B"), Triple(570, 600, "A")), p.map { Triple(it.start, it.end, it.path) })
        assertEquals(600, Plan.nextFree(p, 500))
        assertEquals(570, Plan.nextFree(emptyList(), 545))
    }

    @Test fun planAgainstWhatWasTracked() {
        val plan = listOf(item("09:00", "10:00", "Business/Outreach", true), item("10:00", "11:00", "School"))
        val d = day(
            "2026-12-31",
            listOf(e("2026-12-31", "t1", hm(9, 10), hm(9, 40), "Business/Outreach"), e("2026-12-31", "t2", hm(10), hm(12), "School/Math")),
        )
        assertEquals(30, Plan.doneMinutes(plan[0], d))
        assertEquals(60, Plan.doneMinutes(plan[1], d))
        assertEquals(Plan.Score(planned = 120, done = 90, critical = 60, criticalDone = 30), Plan.score(plan, d))
        assertEquals(75, Plan.score(plan, d).percent)
        assertNull(Plan.score(emptyList(), d).percent)
    }

    @Test fun nowAndNext() {
        val plan = listOf(item("09:00", "10:00", "A"), item("10:00", "11:00", "B"), item("14:00", "15:00", "C"))
        assertEquals("A", Plan.at(plan, 570)?.first?.path)
        assertEquals(true, Plan.at(plan, 570)?.second)
        assertEquals("C", Plan.at(plan, 700)?.first?.path)
        assertEquals(false, Plan.at(plan, 700)?.second)
        assertNull(Plan.at(plan, 900))
        assertEquals("B", Plan.after(plan, 570, "A")?.path)
        assertNull(Plan.after(plan, 660, null, 90))
    }

    @Test fun countGoalsGrowByAStepEachWeek() {
        val g = Plan.parseCount("5 times a day +1 a week from 2026-12-31")!!
        assertEquals(Plan.CountGoal(5, 1, "2026-12-31"), g)
        assertEquals(5, Plan.countTarget(g, "2026-12-31"))
        assertEquals(5, Plan.countTarget(g, "2027-01-06"))
        assertEquals(6, Plan.countTarget(g, "2027-01-07"))
        assertEquals(8, Plan.countTarget(g, "2027-01-21"))
        assertNull(Plan.parseCount("≥ 4h day"))
        assertEquals(Plan.CountGoal(3, 0, null), Plan.parseCount("3x day"))
        assertEquals("cold-outreach", Plan.countKey("Business/Cold Outreach"))
        assertEquals("5 times a day +1 a week from 2026-12-31", Plan.formatCount(g))
    }

    @Test fun touchingBlocksOfOnePathJoinIntoOne() {
        fun a(start: Int, end: Int, path: String = "school", critical: Boolean = false) = Plan.Item(start, end, path, critical, false)
        assertEquals(listOf(480 to 570), Plan.join(listOf(a(540, 570), a(480, 540))).map { it.start to it.end })
        assertEquals(1, Plan.join(listOf(a(480, 540), a(540, 570, "School"))).size)
        assertEquals(2, Plan.join(listOf(a(480, 540), a(540, 570, "school", true))).size)
        assertEquals(2, Plan.join(listOf(a(480, 540), a(570, 600))).size)
        assertEquals(1, Plan.add(listOf(a(480, 540)), "school", 540, 30, false).size)
    }

    @Test fun aPlanTypedByHandUnderPlanIsReadAndWrittenBackInItsPlace() {
        val typed = "# Thu\n\n## Plan\n- [ ] 9-10:30 School #critical\n- [x] 2pm gym\n- [ ] 14:30 Outreach\nJust a thought\n- 5 calls\n\n## Notes\n- [ ] 18:00 not plan\n"
        val p = Plan.parse(typed)
        assertEquals(
            listOf(listOf<Any>(540, 630, "School", true, false), listOf<Any>(840, 870, "gym", false, true), listOf<Any>(870, 900, "Outreach", false, false)),
            p.map { listOf(it.start, it.end, it.path, it.critical, it.done) },
        )
        val next = Plan.write(typed, p)
        assertTrue(next, Plan.onlyPlanChanged(typed, next))
        assertTrue(next, next.contains("## Plan\n%% hours-plan %%\n- [ ] 09:00 – 10:30 **School** #critical\n- [x] 14:00 – 14:30 **gym**\n- [ ] 14:30 – 15:00 **Outreach**\n%% /hours-plan %%\nJust a thought\n- 5 calls\n"))
        assertTrue(next.contains("## Notes\n- [ ] 18:00 not plan"))
        assertEquals(listOf("School", "gym", "Outreach"), Plan.parse(next).map { it.path })
    }

    @Test fun aBareNumberIsNotATimeInsideTheMarkersLooseLinesCount() {
        assertNull(Plan.line("- [ ] 5 calls"))
        assertEquals(660, Plan.line("- [ ] 9 to 11 Deep work")?.end)
        assertEquals(-1, Plan.line("- [ ] 9:00 Deep work")?.end)
        val p = Plan.parse("%% hours-plan %%\n10:00 Math\n11:30 Lunch\n%% /hours-plan %%\n")
        assertEquals(listOf(600 to 690, 690 to 720), p.map { it.start to it.end })
    }

    @Test fun usualDayFillsOnlyFreeTimeFromNowOn() {
        fun a(start: Int, end: Int, path: String) = Plan.Item(start, end, path, false, false)
        val blocks = Plan.usualBlocks(listOf("School" to 485, "Lunch" to 722, "Gym" to 1050), { p -> if (p == "School") 200 else 40 })
        assertEquals(listOf(480 to 660, 720 to 750, 1050 to 1080), blocks.map { it.start to it.end })
        val out = Plan.placeFree(listOf(a(690, 735, "Call")), blocks, 600)
        // Lunch (12:00) starts during the Call, so it starts when the Call ends: the 15 minutes left of it.
        assertEquals(listOf(Triple(600, 660, "School"), Triple(690, 735, "Call"), Triple(735, 750, "Lunch"), Triple(1050, 1080, "Gym")), out.map { Triple(it.start, it.end, it.path) })
    }

    @Test fun fillingFreeTimeNeverJoinsBlocks() {
        fun a(start: Int, end: Int, path: String) = Plan.Item(start, end, path, false, false)
        // A copied School right after a planned School stays its own block, as do two touching copies.
        val out = Plan.placeFree(listOf(a(480, 540, "School")), listOf(a(540, 600, "School"), a(600, 660, "School")), 0)
        assertEquals(listOf(480 to 540, 540 to 600, 600 to 660), out.map { it.start to it.end })
        // And the result is in time order, whatever order the blocks came in.
        val mixed = Plan.placeFree(listOf(a(600, 660, "Gym")), listOf(a(480, 540, "School")), 0)
        assertEquals(listOf(480, 600), mixed.map { it.start })
    }

    @Test fun onlyFrontMatterWrittenWhenTheNoteIsOnlyFrontMatter() {
        assertEquals("---\na: 1\n---\n%% hours-plan %%\n- [ ] 09:00 – 09:30 **A**\n%% /hours-plan %%\n", Plan.write("---\na: 1\n---\n", listOf(item("09:00", "09:30", "A"))))
        assertEquals("%% hours-plan %%\n- [ ] 09:00 – 09:30 **A**\n%% /hours-plan %%\n", Plan.write("", listOf(item("09:00", "09:30", "A"))))
    }
}
