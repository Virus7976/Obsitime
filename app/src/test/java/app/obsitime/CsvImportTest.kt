package app.obsitime

import app.obsi.core.time.TimeLine
import app.obsitime.data.Col
import app.obsitime.data.CsvImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvImportTest {
    @Test fun parseQuotesCommasAndLineBreaks() {
        val rows = CsvImport.parse("a,b,c\n\"x, y\",\"say \"\"hi\"\"\",\"two\nlines\"\n")
        assertEquals(listOf(listOf("a", "b", "c"), listOf("x, y", "say \"hi\"", "two\nlines")), rows)
    }

    @Test fun parseCrlfBomAndBlankLines() {
        val rows = CsvImport.parse("\uFEFFa,b\r\n1,2\r\n\r\n3,4")
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2"), listOf("3", "4")), rows)
    }

    @Test fun parseSemicolonsAndTabs() {
        assertEquals(listOf(listOf("a", "b"), listOf("1,5", "2")), CsvImport.parse("a;b\n1,5;2"))
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2")), CsvImport.parse("a\tb\n1\t2"))
    }

    @Test fun detectsKnownApps() {
        assertEquals("stt", CsvImport.detect(listOf("activity name", "time started", "time ended", "comment", "categories", "record tags"))?.id)
        assertEquals("toggl", CsvImport.detect(listOf("Project", "Description", "Start date", "Start time", "End date", "End time", "Duration", "Tags"))?.id)
        assertEquals("clockify", CsvImport.detect(listOf("Project", "Description", "Start Date", "Start Time", "End Date", "End Time", "Duration (h)", "Tags"))?.id)
        assertEquals("atimelogger", CsvImport.detect(listOf("Activity type", "Duration", "From", "To", "Comment"))?.id)
        assertNull(CsvImport.detect(listOf("when", "what")))
        // A plain file that shares a few words with one app is not that app.
        assertNull(CsvImport.detect(listOf("start", "end", "notes", "task")))
    }

    @Test fun guessesUnknownHeaders() {
        assertEquals(listOf(Col.Start, Col.End, Col.Activity, Col.Category, Col.Note, Col.Skip), CsvImport.guess(listOf("Start", "End", "Task", "Group", "Notes", "Whatever")))
    }

    @Test fun minutesInEveryShape() {
        assertEquals(90, CsvImport.minutes("1:30"))
        assertEquals(90, CsvImport.minutes("01:30:00"))
        assertEquals(91, CsvImport.minutes("1:30:30"))
        assertEquals(90, CsvImport.minutes("1h 30m"))
        assertEquals(45, CsvImport.minutes("45 min"))
        assertEquals(120, CsvImport.minutes("2h"))
        assertEquals(90, CsvImport.minutes("90"))
        assertEquals(90, CsvImport.minutes("1.5", hours = true))
        assertEquals(90, CsvImport.minutes("1,5", hours = true))
        assertNull(CsvImport.minutes(""))
        assertNull(CsvImport.minutes("soon"))
    }

    @Test fun ratings() {
        assertEquals(4, CsvImport.rating("4"))
        assertEquals(5, CsvImport.rating("★5"))
        assertEquals(4, CsvImport.rating("4/5"))
        assertEquals(1, CsvImport.rating("0/10"))
        assertEquals(4, CsvImport.rating("80%"))
        assertNull(CsvImport.rating("9"))
        assertNull(CsvImport.rating(""))
    }

    @Test fun pathFromCategoryAndActivity() {
        assertEquals("School/Math", CsvImport.pathOf("School", "Math", emptyMap()))
        assertEquals("Math", CsvImport.pathOf("", "Math", emptyMap()))
        assertEquals("Work/a-b", CsvImport.pathOf("Work", "a/b", emptyMap()))
        assertEquals("School/Math", CsvImport.pathOf("", "maths", mapOf("Maths" to "School/Math")))
    }

    @Test fun entriesFromStartAndEnd() {
        val rows = CsvImport.parse(
            """
            activity name,time started,time ended,comment,categories,record tags
            Math,2026-03-02 09:00,2026-03-02 10:15,chapter 4,School,"focus, exam"
            Sleep,2026-03-02 23:30,2026-03-03 07:00,,,
            Broken,,2026-03-02 10:00,,,
            Backwards,2026-03-02 10:00,2026-03-02 09:00,,,
            """.trimIndent(),
        )
        val r = CsvImport.entries(rows, CsvImport.guess(rows.first()))
        assertEquals(2, r.entries.size)
        assertEquals(2, r.skipped)
        val math = r.entries[0]
        assertEquals("2026-03-02", math.date)
        assertEquals(9 * 60, math.entry.start)
        assertEquals(10 * 60 + 15, math.entry.end)
        assertEquals("School/Math", math.entry.path)
        assertEquals("chapter 4 #focus #exam", math.entry.note)
        // Past midnight it stays under its start day, as over 1440.
        val sleep = r.entries[1]
        assertEquals("2026-03-02", sleep.date)
        assertEquals(24 * 60 + 7 * 60, sleep.entry.end)
    }

    @Test fun entriesFromDateTimeAndDuration() {
        val rows = listOf(
            listOf("Date", "Start time", "Duration", "Description"),
            listOf("2026-03-02", "14:00", "1:30", "Read"),
            listOf("2026-03-02", "16:00", "", "Read"),
        )
        val r = CsvImport.entries(rows, listOf(Col.Date, Col.StartTime, Col.Duration, Col.Activity))
        assertEquals(1, r.entries.size)
        assertEquals(1, r.skipped)
        assertEquals(15 * 60 + 30, r.entries[0].entry.end)
    }

    @Test fun idsAreStableSoASecondImportAddsNothing() {
        val rows = listOf(listOf("start", "end", "task"), listOf("2026-03-02 09:00", "2026-03-02 10:00", "Read"), listOf("2026-03-02 09:00", "2026-03-02 10:00", "Read"))
        val a = CsvImport.entries(rows, CsvImport.guess(rows.first()))
        val b = CsvImport.entries(rows, CsvImport.guess(rows.first()))
        assertEquals(1, a.entries.size)
        assertEquals(a.entries.map { it.entry.id }, b.entries.map { it.entry.id })
        assertEquals(TimeLine.derivedId(9 * 60, "Read"), a.entries[0].entry.id)
    }

    @Test fun summaryCounts() {
        val rows = listOf(listOf("start", "end", "task"), listOf("2026-03-02 09:00", "2026-03-02 10:00", "Read"), listOf("2026-03-05 09:00", "2026-03-05 10:00", "Walk"), listOf("x", "y", "z"))
        val s = CsvImport.summary(CsvImport.entries(rows, CsvImport.guess(rows.first())))
        assertEquals(2, s.count)
        assertEquals("2026-03-02", s.first)
        assertEquals("2026-03-05", s.last)
        assertEquals(2, s.paths)
        assertEquals(1, s.skipped)
        assertTrue(s.count + s.skipped == rows.size - 1)
    }
}
