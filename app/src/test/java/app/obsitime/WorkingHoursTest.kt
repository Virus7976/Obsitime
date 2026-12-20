package app.obsitime

import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeLine
import app.obsitime.data.WorkingHours
import app.obsitime.data.WorkingHours.Project
import app.obsitime.data.WorkingHours.Role
import app.obsitime.data.WorkingHours.Tag
import app.obsitime.data.WorkingHours.WorkUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

/** The WorkingHours mapping on a made-up database (no real backup). */
class WorkingHoursTest {
    private fun t(y: Int, mo: Int, d: Int, h: Int, mi: Int) = WorkingHours.ticks(LocalDateTime.of(y, mo, d, h, mi))
    private fun min(n: Int) = n * 60L * WorkingHours.TICKS_PER_SECOND

    private val projects = listOf(
        Project(1, "Lessons", "#FF336699", sortIndex = 0),
        Project(2, "Daily stuff", "#FF22AA55", sortIndex = 1),
        Project(3, "Old", "#FF000000", sortIndex = 2, hidden = true),
    )
    private val tags = listOf(
        Tag(10, "Algebra", "#FF0000FF", sortIndex = 0),
        Tag(11, "Chemistry", "#FFFF8800", sortIndex = 1),
        Tag(12, "Lunch", sortIndex = 2),
        Tag(20, "Productive", sortIndex = 5),
        Tag(21, "Waste Time", sortIndex = 6),
        Tag(30, "Group 7", sortIndex = 7),
    )

    private fun unit(id: Long, project: Long, start: Long, worked: Int, wall: Int = worked, tags: List<Long> = emptyList(), desc: String = "", details: String = "") =
        WorkUnit(id, project, start, start + min(wall), min(worked), desc, details, tags)

    private val units = listOf(
        // Algebra: always with Lessons. Chemistry: 4 of 5 with Lessons (80%). Lunch: always Daily stuff.
        unit(1, 1, t(2025, 3, 2, 9, 0), 60, tags = listOf(10, 20), desc = "Worksheet"),
        unit(2, 1, t(2025, 3, 2, 10, 30), 45, wall = 60, tags = listOf(11, 10), desc = "Lab", details = "Read ch 2\nnotes"),
        unit(3, 1, t(2025, 3, 3, 9, 0), 30, tags = listOf(11, 30)),
        unit(4, 1, t(2025, 3, 4, 9, 0), 30, tags = listOf(11)),
        unit(5, 1, t(2025, 3, 5, 9, 0), 30, tags = listOf(11, 20, 21)),
        unit(6, 2, t(2025, 3, 5, 12, 0), 40, tags = listOf(11, 12, 21, 30)),
        unit(7, 2, t(2025, 3, 5, 23, 30), 90, tags = listOf(12)),
        unit(8, 3, t(2025, 3, 6, 8, 0), 20),
        // Under a minute: skipped.
        unit(9, 1, t(2025, 3, 6, 9, 0), 0),
        unit(10, 99, t(2025, 3, 6, 10, 0), 30),
        unit(11, 2, t(2025, 3, 7, 7, 0), 10, tags = listOf(30)),
    )
    private val db = WorkingHours.Db(projects, tags, units)

    @Test fun aTagNamedLikeItsProjectAddsNothing() {
        val d = WorkingHours.Db(projects, tags + Tag(40, "Lessons", sortIndex = 9), listOf(unit(1, 1, t(2025, 3, 2, 9, 0), 60, tags = listOf(40, 10))))
        val plan = WorkingHours.defaultPlan(d)
        assertEquals(WorkingHours.Role.Tag, plan.roles[40L])
        val e = WorkingHours.entries(d, plan).entries.single().entry
        assertEquals("Lessons/Algebra", e.path)
        assertEquals("", e.note)
    }

    @Test fun ticksAreWallClock() {
        assertEquals(LocalDateTime.of(2025, 3, 2, 9, 0), WorkingHours.time(t(2025, 3, 2, 9, 0)))
        // 2025-03-02 09:00 in .NET ticks.
        assertEquals(638765028000000000L, t(2025, 3, 2, 9, 0))
    }

    @Test fun defaultPlan() {
        val p = WorkingHours.defaultPlan(db)
        assertEquals("Lessons", p.paths[1])
        assertEquals("Old", p.paths[3])
        assertEquals(Role.Level, p.roles[10])
        assertEquals(Role.Level, p.roles[11])
        assertEquals(1L, p.home[11])
        assertEquals(Role.Level, p.roles[12])
        assertEquals(2L, p.home[12])
        assertEquals(Role.Good, p.roles[20])
        assertEquals(Role.Bad, p.roles[21])
        // Group 7: 2 of 3 with Daily stuff, under 80%.
        assertEquals(Role.Tag, p.roles[30])
    }

    @Test fun ratingWords() {
        assertEquals(Role.Good, WorkingHours.ratingOf("Productive"))
        assertEquals(Role.Good, WorkingHours.ratingOf("Worth it"))
        assertEquals(Role.Bad, WorkingHours.ratingOf("Waste Time"))
        assertEquals(Role.Bad, WorkingHours.ratingOf("bad"))
        assertNull(WorkingHours.ratingOf("Good or bad"))
        assertNull(WorkingHours.ratingOf("Math"))
    }

    @Test fun entriesWithTheDefaultPlan() {
        val r = WorkingHours.entries(db, WorkingHours.defaultPlan(db))
        assertEquals(2, r.skipped)
        val byStart = r.entries.associateBy { it.date + " " + it.entry.start }
        val a = byStart.getValue("2025-03-02 540").entry
        assertEquals("Lessons/Algebra", a.path)
        assertEquals(600, a.end)
        assertEquals(5, a.rating)
        assertEquals("Worksheet", a.note)
        assertEquals(TimeLine.derivedId(540, "Lessons/Algebra"), a.id)
        // Two levels: the lower SortIndex (Algebra) wins, Chemistry becomes a #tag. Worked 45 of 60 minutes.
        val b = byStart.getValue("2025-03-02 630").entry
        assertEquals("Lessons/Algebra", b.path)
        assertEquals(675, b.end)
        assertEquals("Lab · Read ch 2 notes #chemistry", b.note)
        assertNull(b.rating)
        assertEquals("#group-7", byStart.getValue("2025-03-03 540").entry.note)
        assertEquals("Lessons/Chemistry", byStart.getValue("2025-03-03 540").entry.path)
        // Good and Bad on one entry: no rating.
        assertNull(byStart.getValue("2025-03-05 540").entry.rating)
        // Chemistry away from its home project is a #tag; Lunch is the level there.
        val c = byStart.getValue("2025-03-05 720").entry
        assertEquals("Daily stuff/Lunch", c.path)
        assertEquals(1, c.rating)
        assertEquals("#chemistry #group-7", c.note)
        // Past midnight: stays on its start day, as "+1".
        val d = byStart.getValue("2025-03-05 1410").entry
        assertEquals(1500, d.end)
        // Hidden projects come too.
        assertEquals("Old", byStart.getValue("2025-03-06 480").entry.path)
    }

    @Test fun planChangesAreUsed() {
        val p0 = WorkingHours.defaultPlan(db)
        val p = p0.copy(paths = p0.paths + (2L to "Body/Eating"), roles = p0.roles + (10L to Role.Tag))
        val r = WorkingHours.entries(db, p)
        val a = r.entries.first { it.date == "2025-03-02" && it.entry.start == 540 }.entry
        assertEquals("Lessons", a.path)
        assertEquals("Worksheet #algebra", a.note)
        assertEquals("Body/Eating/Lunch", r.entries.first { it.entry.start == 1410 }.entry.path)
    }

    @Test fun reimportGivesTheSameIds() {
        val p = WorkingHours.defaultPlan(db)
        assertEquals(WorkingHours.entries(db, p), WorkingHours.entries(db, p))
    }

    @Test fun rowsCarryColoursAndOldNames() {
        val p0 = WorkingHours.defaultPlan(db)
        val rows = WorkingHours.rows(db, p0.copy(paths = p0.paths + (2L to "Body/Eating")))
        assertEquals(PathRow("Lessons", "#336699"), rows.first { it.path == "Lessons" })
        assertEquals(PathRow("Body/Eating", "#22AA55", aliases = listOf("Daily stuff")), rows.first { it.path == "Body/Eating" })
        assertEquals("#0000FF", rows.first { it.path == "Lessons/Algebra" }.colour)
        assertEquals("#FF8800", rows.first { it.path == "Lessons/Chemistry" }.colour)
        // No colour, no row for the level.
        assertEquals(null, rows.firstOrNull { it.path == "Body/Eating/Lunch" })
    }

    @Test fun coloursAndSlugs() {
        assertEquals("#336699", WorkingHours.colour("#FF336699"))
        assertEquals("#336699", WorkingHours.colour("#336699"))
        assertEquals("", WorkingHours.colour("blue"))
        assertEquals("waste-time", WorkingHours.slug("Waste Time"))
        assertEquals("batch-007", WorkingHours.slug(" Batch 007 "))
    }
}
