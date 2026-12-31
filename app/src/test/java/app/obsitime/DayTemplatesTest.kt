package app.obsitime

import app.obsi.core.time.TimeShared
import app.obsitime.data.DayTemplates
import app.obsitime.data.DayTemplates.Template
import app.obsitime.data.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY

class DayTemplatesTest {
    private fun a(start: Int, end: Int, path: String, critical: Boolean = false, done: Boolean = false) = Plan.Item(start, end, path, critical, done)

    private val school = Template("School day", listOf(a(510, 900, "School", true), a(960, 1020, "Gym")), setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY))
    private val weekend = Template("Weekend", listOf(a(600, 720, "Reading")), setOf(SATURDAY, SUNDAY))

    // ------------------------------------------------------------ The settings note

    @Test fun writtenAfterThePathTableAndReadBack() {
        val base = TimeShared.newSharedFile() + "| Business | #ff0000 |  |  |  |\n"
        val text = DayTemplates.write(base, listOf(school, weekend))
        assertTrue(text, text.endsWith(
            "\n\n## Day templates\n\n### School day\nDays: Mon, Tue, Wed, Thu, Fri\n- [ ] 08:30 – 15:00 **School** #critical\n" +
                "- [ ] 16:00 – 17:00 **Gym**\n\n### Weekend\nDays: Sat, Sun\n- [ ] 10:00 – 12:00 **Reading**\n",
        ))
        assertEquals(listOf(school, weekend), DayTemplates.parse(text))
        assertTrue(DayTemplates.onlyTemplatesChanged(base, text))
    }

    @Test fun hoursStillReadsItsSettingsAndRows() {
        val base = TimeShared.newSharedFile() + "| Business | #ff0000 |  |  |  |\n"
        val text = DayTemplates.write(base, listOf(school))
        assertEquals(TimeShared.readShared(base), TimeShared.readShared(text))
        assertEquals(TimeShared.readRows(base), TimeShared.readRows(text))
        // Plan lines in the settings note are never taken for a day's plan (no hours-plan markers there).
        assertEquals(emptyList<Plan.Item>(), Plan.parse(text))
    }

    @Test fun aTableAddedAfterTheSectionIsNeverTakenInOrRewritten() {
        // Hours adds a missing path table at the end of the file: after our section.
        val text = "---\nstorage: month\n---\n\n## Day templates\n\n### Weekend\n- [ ] 10:00 – 12:00 **Reading**\n" +
            "| Path | Colour | Goal | Keywords | Old names |\n| ---- | ------ | ---- | -------- | --------- |\n| Reading | #00ff00 |  |  |  |\n"
        assertEquals(1, TimeShared.readRows(text).size)
        val next = DayTemplates.write(text, listOf(school))
        assertEquals(TimeShared.readRows(text), TimeShared.readRows(next))
        assertEquals(listOf("School day"), DayTemplates.parse(next).map { it.name })
        assertTrue(DayTemplates.onlyTemplatesChanged(text, next))
    }

    @Test fun removingTheLastTemplateTakesTheSectionOut() {
        val base = TimeShared.newSharedFile()
        val text = DayTemplates.write(base, listOf(weekend))
        assertEquals(base.trimEnd(), DayTemplates.write(text, emptyList()).trimEnd())
        assertEquals(base, DayTemplates.write(base, emptyList()))
    }

    @Test fun anOldSettingsNoteHasNoTemplatesAndNothingBreaks() {
        assertEquals(emptyList<Template>(), DayTemplates.parse(TimeShared.newSharedFile()))
        assertEquals(emptyList<Template>(), DayTemplates.parse(""))
        assertEquals(emptyList<Template>(), DayTemplates.parse("## Day templates\n"))
        // A heading with no blocks is still a template (an empty day you can fill later).
        assertEquals(listOf(Template("Rest", emptyList())), DayTemplates.parse("## Day templates\n### Rest\n"))
    }

    @Test fun handTypedTemplatesReadLikeAPlan() {
        val text = "## day templates\n### Gym day\ndays: monday wed\n- [ ] 9-10:30 Gym #critical\n14:00 Outreach\n### Gym day\n- [ ] 8:00 – 9:00 **Twice**\n"
        val t = DayTemplates.parse(text)
        assertEquals(1, t.size)
        assertEquals(setOf(MONDAY, WEDNESDAY), t[0].days)
        assertEquals(listOf(a(540, 630, "Gym", true), a(840, 870, "Outreach")), t[0].blocks)
    }

    @Test fun otherChangesAreRefused() {
        val base = TimeShared.newSharedFile()
        val text = DayTemplates.write(base, listOf(weekend))
        assertFalse(DayTemplates.onlyTemplatesChanged(base, text.replaceFirst("---\n", "---\nmine: 1\n")))
    }

    // ------------------------------------------------------------ The list

    @Test fun saveRenameRemoveAndNames() {
        val plan = listOf(a(600, 660, "Gym", done = true), a(480, 540, "School"))
        var list = DayTemplates.save(emptyList(), "  #School day ", plan)
        assertEquals("School day", list.single().name)
        assertEquals(listOf(a(480, 540, "School"), a(600, 660, "Gym")), list.single().blocks)
        assertEquals("You already have School day", DayTemplates.nameProblem(list, "school DAY"))
        assertNull(DayTemplates.nameProblem(list, "school day", except = "School day"))
        assertEquals("Give it a name", DayTemplates.nameProblem(list, "  "))
        list = DayTemplates.setDays(list, "School day", setOf(MONDAY))
        // Saving over a template keeps its weekdays.
        list = DayTemplates.save(list, "school day", listOf(a(500, 560, "School")))
        assertEquals(1, list.size)
        assertEquals(setOf(MONDAY), list.single().days)
        list = DayTemplates.rename(list, "School day", "Uni day")
        assertEquals("Uni day", list.single().name)
        assertEquals(emptyList<Template>(), DayTemplates.remove(list, "uni day"))
    }

    @Test fun aWeekdayHasOneDefault() {
        val list = DayTemplates.setDays(listOf(school, weekend), "Weekend", setOf(SATURDAY, SUNDAY, FRIDAY))
        assertEquals(setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY), list[0].days)
        assertEquals("Weekend", DayTemplates.defaultFor(list, "2027-01-01")?.name) // a Friday
        assertEquals("School day", DayTemplates.defaultFor(list, "2026-12-31")?.name) // a Thursday
        assertNull(DayTemplates.defaultFor(listOf(weekend), "2026-12-31"))
    }

    // ------------------------------------------------------------ Applying

    @Test fun applyFillsOnlyFreeTime() {
        val plan = listOf(a(540, 600, "Call"))
        val out = DayTemplates.apply(plan, school.blocks, 0, replace = false)
        // School 08:30 starts in free time and stops at the Call; Gym fits.
        assertEquals(listOf(Triple(510, 540, "School"), Triple(540, 600, "Call"), Triple(960, 1020, "Gym")), out.map { Triple(it.start, it.end, it.path) })
        assertEquals(2, DayTemplates.adds(plan, school.blocks, 0))
    }

    @Test fun applyOnTodayStartsFromNow() {
        val out = DayTemplates.apply(emptyList(), school.blocks, 720, replace = false)
        assertEquals(listOf(720 to 900, 960 to 1020), out.map { it.start to it.end })
    }

    @Test fun replaceKeepsWhatIsOverAndReplacesTheRest() {
        val plan = listOf(a(420, 480, "Run", done = true), a(690, 750, "Lunch"), a(1200, 1260, "TV"))
        val out = DayTemplates.apply(plan, school.blocks, 720, replace = true)
        assertEquals(listOf(Triple(420, 480, "Run"), Triple(690, 720, "Lunch"), Triple(720, 900, "School"), Triple(960, 1020, "Gym")), out.map { Triple(it.start, it.end, it.path) })
        assertTrue(out.first().done)
        // A whole day ahead: everything goes.
        assertEquals(school.blocks, DayTemplates.apply(plan, school.blocks, 0, replace = true))
    }

    @Test fun applyNeverJoins() {
        val plan = listOf(a(480, 510, "School"))
        val out = DayTemplates.apply(plan, listOf(a(510, 600, "School"), a(600, 660, "School")), 0, replace = false)
        assertEquals(3, out.size)
    }

    @Test fun weekFromDefaultsOrOneTemplate() {
        // Mon 2027-01-04 to Sun 2027-01-10.
        val dates = (4..10).map { "2027-01-%02d".format(it) }
        val plans = mapOf("2027-01-05" to listOf(a(510, 600, "Dentist")))
        val byDefault = DayTemplates.applyWeek(plans, dates, listOf(school, weekend), null, replace = false) { 0 }
        assertEquals(dates, byDefault.keys.toList())
        // School starts after the Dentist instead of being left out.
        assertEquals(listOf(Triple(510, 600, "Dentist"), Triple(600, 900, "School"), Triple(960, 1020, "Gym")), byDefault["2027-01-05"]!!.map { Triple(it.start, it.end, it.path) })
        assertEquals(listOf("Reading"), byDefault["2027-01-09"]!!.map { it.path })
        // One template for every day; a day that would not change is left out.
        val all = DayTemplates.applyWeek(mapOf("2027-01-04" to weekend.blocks), dates, listOf(school), weekend, replace = false) { 0 }
        assertEquals(dates.drop(1), all.keys.toList())
        // Without a default a day is skipped.
        assertEquals(listOf("2027-01-09", "2027-01-10"), DayTemplates.applyWeek(emptyMap(), dates, listOf(weekend), null, false) { 0 }.keys.toList())
    }

    @Test fun autoFillOnlyEmptyUnfilledDaysFromToday() {
        val dates = listOf("2026-12-30", "2026-12-31", "2027-01-01", "2027-01-02")
        val plans = mapOf("2026-12-30" to emptyList(), "2026-12-31" to emptyList(), "2027-01-01" to listOf(a(600, 660, "X")), "2027-01-02" to emptyList<Plan.Item>())
        val list = listOf(school, weekend)
        assertEquals(listOf("2026-12-31", "2027-01-02"), DayTemplates.toAutoFill(plans, dates, "2026-12-31", emptyList(), list))
        // A day filled once (and maybe emptied by hand since) is never filled again.
        assertEquals(listOf("2027-01-02"), DayTemplates.toAutoFill(plans, dates, "2026-12-31", listOf("2026-12-31"), list))
        // A day not read yet is not filled.
        assertEquals(listOf("2026-12-30", "2026-12-31", "2027-01-02"), DayTemplates.keepFilled(listOf("2026-12-01", "2026-12-31"), listOf("2027-01-02", "2026-12-30"), "2026-12-31"))
        assertEquals(emptyList<String>(), DayTemplates.toAutoFill(emptyMap(), dates, "2026-12-31", emptyList(), list))
    }
}
