package app.obsitime

import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Plan
import org.junit.Assert.assertEquals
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
}
