package app.obsitime

import app.obsi.core.time.TimeOffClock
import app.obsi.core.export.ExportDoc
import app.obsi.core.time.Entry
import app.obsitime.data.DataTools
import app.obsitime.data.DateSpan
import app.obsitime.data.Export
import app.obsitime.data.OffClock
import app.obsitime.data.TimeReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** The report behind Save and share: totals per area and path, the Markdown note, the PDF's document, and names. */
class TimeReportTest {
    private val en = Locale.ENGLISH

    private fun e(id: String, date: String, start: Int, end: Int?, path: String, rating: Int? = null, note: String = "") =
        Entry(id, start, end, path, rating, note, true, "phone", date)

    private fun hm(h: Int, m: Int = 0) = h * 60 + m

    private val sleep = e("a1", "2026-12-18", hm(23, 12), hm(30, 48), "Body/Sleep")
    private val math = e("a2", "2026-12-19", hm(7, 5), hm(9, 3), "School/Math/Homework", 5, "#focus done")
    private val read = e("a3", "2026-12-19", hm(10), hm(10, 30), "Old/Thing", 1, "#focus | pipes")
    private val walk = e("a4", "2026-12-20", hm(12), hm(13), "Body/Walk", 4)
    private val running = e("a5", "2026-12-20", hm(21), null, "Phone")
    private val later = e("a6", "2026-12-25", hm(12), hm(13), "Body/Walk")
    private val all = listOf(walk, later, running, read, sleep, math)
    private val resolve: (String) -> String = { if (it == "Old/Thing") "School/Reading" else it }

    // These reports belong to someone who switched Sleep to count (Off the clock off), so Body/Sleep is in them.
    private val counts = TimeOffClock.Clock(mapOf("body/sleep" to false))
    private fun summarize(entries: List<Entry>, from: String?, to: String?, resolve: (String) -> String = { it }) =
        TimeReport.summarize(entries, from, to, resolve, counts)

    private fun week() = summarize(all, "2026-12-14", "2026-12-20", resolve)

    // ------------------------------------------------------------ Totals

    @Test fun totalsCountOnlyFinishedEntriesInTheRange() {
        val s = week()
        assertEquals(456 + 118 + 30 + 60, s.total)
        assertEquals(3, s.trackedDays)
        assertEquals(7, s.days)
        assertEquals(4, s.entries.size)
        assertTrue(s.entries.none { it.path == "Phone" })
    }

    @Test fun totalsPerAreaAndPathBiggestFirst() {
        val s = week()
        assertEquals(listOf(TimeReport.Total("Body", 516, 78), TimeReport.Total("School", 148, 22)), s.byArea)
        assertEquals(listOf("Body/Sleep", "School/Math/Homework", "Body/Walk", "School/Reading"), s.byPath.map { it.name })
        assertEquals(listOf(456, 118, 60, 30), s.byPath.map { it.minutes })
        // Old names count under the name they have now.
        assertTrue(s.byPath.none { it.name == "Old/Thing" })
        assertEquals(listOf(TimeReport.Total("focus", 148, 22)), s.byTag)
    }

    @Test fun goodIsRatedFourOrMore() {
        val s = week()
        assertEquals(118 + 60, s.good)
        assertEquals(118 + 30 + 60, s.rated)
    }

    @Test fun everyDayOfTheRangeHasARow() {
        val s = week()
        assertEquals(7, s.byDay.size)
        assertEquals("2026-12-14" to 0, s.byDay.first())
        assertEquals("2026-12-18" to 456, s.byDay[4])
        // A year lists no day rows.
        assertTrue(summarize(all, "2026-01-01", "2026-12-31").byDay.isEmpty())
    }

    @Test fun openEndsTakeTheFirstAndLastEntry() {
        val s = summarize(all, null, null)
        assertEquals("2026-12-18", s.from)
        assertEquals("2026-12-25", s.to)
    }

    @Test fun shareAndHours() {
        assertEquals(0, TimeReport.percent(5, 0))
        assertEquals("11.07", TimeReport.hours(664))
        assertEquals("0.50", TimeReport.hours(30))
    }

    // ------------------------------------------------------------ Words

    @Test fun spansReadNaturally() {
        assertEquals("Sat 19 Dec 2026", TimeReport.span("2026-12-19", "2026-12-19", en))
        assertEquals("14 to 20 Dec 2026", TimeReport.span("2026-12-14", "2026-12-20", en))
        assertEquals("28 Nov to 4 Dec 2026", TimeReport.span("2026-11-28", "2026-12-04", en))
        assertEquals("1 Dec 2025 to 3 Jan 2026", TimeReport.span("2025-12-01", "2026-01-03", en))
        assertEquals("December 2026", TimeReport.span("2026-12-01", "2026-12-31", en))
    }

    @Test fun leadLine() {
        assertEquals("11h 4m tracked on 3 of 7 days, 3h 41m a day. 86% of rated time was good.", TimeReport.lead(week()))
        val day = summarize(all, "2026-12-19", "2026-12-19", resolve)
        assertEquals("2h 28m tracked. 80% of rated time was good.", TimeReport.lead(day))
        assertEquals("Nothing tracked in these dates.", TimeReport.lead(summarize(emptyList(), "2026-12-01", "2026-12-01")))
    }

    @Test fun tableCellsNeverBreakARow() {
        assertEquals("a \\| b c", TimeReport.cell("a | b\nc"))
    }

    // ------------------------------------------------------------ Markdown

    @Test fun markdownWeekHasFrontMatterAndTables() {
        val md = TimeReport.markdown(week(), en)
        assertTrue(md.startsWith("---\ntags:\n  - obsitime\n  - time-report\nfrom: 2026-12-14\nto: 2026-12-20\ntracked: \"11h 4m\"\nhours: 11.07\ngood: 86\n---\n"))
        assertTrue(md.contains("\n# Time, 14 to 20 Dec 2026\n"))
        assertTrue(md.contains("\n| Body | 8h 36m | 8.60 | 78% |\n"))
        assertTrue(md.contains("\n| **Total** | **11h 4m** | **11.07** | |\n"))
        assertTrue(md.contains("\n## By path\n"))
        assertTrue(md.contains("\n| School/Reading | 30m | 0.50 | 5% |\n"))
        assertTrue(md.contains("\n| `#focus` | 2h 28m | 22% |\n"))
        assertTrue(md.contains("\n| Mon 14 Dec |  |  |\n"))
        assertTrue(md.contains("\n| Fri 18 Dec | 7h 36m | 7.60 |\n"))
        assertFalse(md.contains("## Entries"))
        // Tags are written so Obsidian does not tag the report itself.
        assertFalse(Regex("""(^|\s)#focus""").containsMatchIn(md))
    }

    @Test fun markdownDayListsEachEntry() {
        val md = TimeReport.markdown(summarize(all, "2026-12-19", "2026-12-19", resolve), en)
        assertTrue(md.contains("\n# Time, Sat 19 Dec 2026\n"))
        assertTrue(md.contains("\n| 07:05 | 09:03 | 1h 58m | School/Math/Homework | Good | focus done |\n"))
        assertTrue(md.contains("\n| 10:00 | 10:30 | 30m | School/Reading | Bad | focus \\| pipes |\n"))
        assertFalse(md.contains("## By day"))
    }

    @Test fun markdownDayPastMidnightShowsTheClock() {
        val md = TimeReport.markdown(summarize(all, "2026-12-18", "2026-12-18"), en)
        assertTrue(md.contains("\n| 23:12 | 06:48 | 7h 36m | Body/Sleep |  |  |\n"))
    }

    @Test fun markdownWithOneLevelSkipsPaths() {
        val md = TimeReport.markdown(summarize(listOf(e("w", "2026-12-19", hm(9), hm(10), "Work")), "2026-12-19", "2026-12-19"), en)
        assertTrue(md.contains("## By area"))
        assertFalse(md.contains("## By path"))
    }

    @Test fun markdownEmptyRangeSaysSo() {
        val md = TimeReport.markdown(summarize(emptyList(), "2026-12-01", "2026-12-07"), en)
        assertTrue(md.contains("Nothing tracked in these dates."))
        assertFalse(md.contains("## By area"))
    }

    // ------------------------------------------------------------ PDF document

    @Test fun docForThePdf() {
        val d = TimeReport.doc(week(), en)
        assertEquals("Time, 14 to 20 Dec 2026", d.title)
        assertEquals(TimeReport.lead(week()), d.summary)
        assertTrue(d.blocks.contains(ExportDoc.Block.Heading("By area")))
        assertTrue(d.blocks.contains(ExportDoc.Block.Bullet("Body:  8h 36m  (78%, 8.60 h)")))
        assertTrue(d.blocks.contains(ExportDoc.Block.Bullet("Body / Sleep:  7h 36m  (69%, 7.60 h)")))
        assertTrue(d.blocks.contains(ExportDoc.Block.Bullet("Mon 14 Dec:  nothing")))
        val day = TimeReport.doc(summarize(all, "2026-12-19", "2026-12-19", resolve), en)
        assertTrue(day.blocks.contains(ExportDoc.Block.Bullet("07:05 to 09:03  School / Math / Homework  (1h 58m). Good, #focus done")))
    }

    // ------------------------------------------------------------ Names and files

    @Test fun baseNames() {
        assertEquals("ObsiTime", Export.baseName(null, null))
        assertEquals("ObsiTime report 2026-12-19", Export.baseName("2026-12-19", "2026-12-19", "report"))
        assertEquals("ObsiTime files 2026-12-01 to 2026-12-31", Export.baseName("2026-12-01", "2026-12-31", "files"))
    }

    @Test fun reportNotesStayUnderTheAppFolder() {
        assertEquals("Obsi/ObsiTime/Reports/ObsiTime report 2026-12-14 to 2026-12-20.md", DataTools.reportPath("ObsiTime report 2026-12-14 to 2026-12-20"))
        val odd = DataTools.reportPath("../a/b: c")
        assertTrue(odd.startsWith("Obsi/ObsiTime/Reports/"))
        assertFalse(odd.removePrefix("Obsi/ObsiTime/Reports/").contains('/'))
        assertTrue(odd.endsWith(".md"))
    }

    @Test fun timeFilesAreTheOnesWithADateInTheRange() {
        val files = listOf("a" to listOf("2026-12-01"), "b" to listOf("2026-11-30"), "a" to listOf("2026-12-02"), "w" to emptyList())
        assertEquals(listOf("a"), DataTools.filesIn(files, DateSpan("2026-12-01", "2026-12-31")))
        assertEquals(listOf("a", "b"), DataTools.filesIn(files, DateSpan.ALL))
    }

    @Test fun calendarHasOneEventPerFinishedEntryOfTheRange() {
        val span = DateSpan("2026-12-14", "2026-12-20")
        val ics = Export.ics(all.filter { span.has(it.date) }, app.obsitime.data.ExportOptions(java.time.ZoneOffset.ofHours(-7)))
        assertEquals(4, Regex("BEGIN:VEVENT").findAll(ics).count())
    }
}
