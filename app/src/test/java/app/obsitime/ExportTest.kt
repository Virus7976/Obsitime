package app.obsitime

import app.obsi.core.time.Entry
import app.obsi.core.time.PathRow
import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimeShared
import app.obsitime.data.Backup
import app.obsitime.data.CsvImport
import app.obsitime.data.Export
import app.obsitime.data.ExportOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** The export writers and the backup reader: CSV, JSON, Calendar, Markdown, and a restore that never doubles. */
class ExportTest {
    // A fixed offset, not a named zone: time zone rules change (Edmonton is -06:00 in newer tz data).
    private val zone: ZoneId = java.time.ZoneOffset.ofHours(-7)
    private val o = ExportOptions(zone, mapOf("desk" to "Europe/London"))

    private fun e(id: String, date: String, start: Int, end: Int?, path: String, rating: Int? = null, note: String = "", device: String = "phone") =
        Entry(id, start, end, path, rating, note, true, device, date)

    private val sleep = e("t7k2m1", "2026-12-18", 23 * 60 + 12, 24 * 60 + 6 * 60 + 48, "Body/Sleep")
    private val math = e("t7k2m3", "2026-12-19", 7 * 60 + 5, 9 * 60 + 3, "School/Math/Homework/Ch 1", 5, "Finished the 1.8 worksheet, \"all\" of it #focus #with-josiah")
    private val desk = e("t8a1c4", "2026-12-19", 19 * 60 + 30, 20 * 60 + 15, "Café/Écrire", 3, "Wrote ☕ 🙂\non two lines", "desk")
    private val running = e("t7k2m9", "2026-12-19", 21 * 60, null, "Phone")

    // ------------------------------------------------------------ CSV

    @Test fun csvHeaderIsExact() {
        val text = Export.csv(emptyList(), o)
        assertEquals("date,start,end,minutes,path,level_1,level_2,level_3,rating,tags,note,device,id,start_iso,end_iso\r\n", text)
    }

    @Test fun csvQuotesCommasQuotesAndLineBreaks() {
        assertEquals("plain", Export.csvCell("plain"))
        assertEquals("\"a,b\"", Export.csvCell("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", Export.csvCell("say \"hi\""))
        assertEquals("\"two\nlines\"", Export.csvCell("two\nlines"))
        assertEquals("\" padded \"", Export.csvCell(" padded "))
        assertEquals("Café ☕", Export.csvCell("Café ☕"))
    }

    @Test fun csvRowsReadBackWithOurOwnParser() {
        val text = Export.csv(listOf(desk, math, sleep), o)
        assertTrue(text.endsWith("\r\n"))
        val rows = CsvImport.parse(text)
        assertEquals(4, rows.size)
        val head = rows[0]
        fun col(r: List<String>, name: String) = r[head.indexOf(name)]
        // Oldest first.
        val (s, m, c) = Triple(rows[1], rows[2], rows[3])
        assertEquals("2026-12-18", col(s, "date"))
        assertEquals("23:12", col(s, "start"))
        assertEquals("06:48", col(s, "end"))
        assertEquals("456", col(s, "minutes"))
        assertEquals("2026-12-18T23:12:00-07:00", col(s, "start_iso"))
        assertEquals("2026-12-19T06:48:00-07:00", col(s, "end_iso"))
        assertEquals("School/Math/Homework/Ch 1", col(m, "path"))
        assertEquals("School", col(m, "level_1"))
        assertEquals("Math", col(m, "level_2"))
        assertEquals("Homework/Ch 1", col(m, "level_3"))
        assertEquals("5", col(m, "rating"))
        assertEquals("focus, with-josiah", col(m, "tags"))
        assertEquals(math.note, col(m, "note"))
        assertEquals("Café/Écrire", col(c, "path"))
        assertEquals("Wrote ☕ 🙂\non two lines", col(c, "note"))
        // The desk's own zone.
        assertEquals("2026-12-19T19:30:00Z", col(c, "start_iso"))
        assertEquals("desk", col(c, "device"))
        assertEquals("t8a1c4", col(c, "id"))
    }

    @Test fun csvRunningEntryHasNoEnd() {
        val rows = CsvImport.parse(Export.csv(listOf(running), o))
        val head = rows[0]
        assertEquals("", rows[1][head.indexOf("end")])
        assertEquals("", rows[1][head.indexOf("minutes")])
        assertEquals("", rows[1][head.indexOf("end_iso")])
    }

    @Test fun csvUsesTheNameAPathCountsUnderNow() {
        val renamed = o.copy(resolve = { if (it == "Body/Sleep") "Rest/Sleep" else it })
        val rows = CsvImport.parse(Export.csv(listOf(sleep), renamed))
        assertEquals("Rest/Sleep", rows[1][rows[0].indexOf("path")])
    }

    @Test fun tagsAreReadFromTheNote() {
        assertEquals(listOf("focus", "with-josiah"), Export.tagsIn("did it #focus and #with-josiah #Focus"))
        assertEquals(emptyList<String>(), Export.tagsIn("issue#3 is not a tag"))
        assertEquals(listOf("café"), Export.tagsIn("#café"))
    }

    // ------------------------------------------------------------ JSON and restore

    private val settings = TimeShared.DEFAULT.copy(storage = StorageMode.Month, keyDepth = 2, daysOff = listOf("2026-12-25"), devices = mapOf("phone" to "America/Edmonton", "desk" to "Europe/London"))
    private val rows = listOf(PathRow("School", "#4C7BD9", "≥ 4h day Mon-Fri", listOf("sch"), emptyList()), PathRow("Body/Eating", keywords = listOf("eat", "food"), aliases = listOf("Mix eating ect")))

    @Test fun jsonRoundTripGivesTheSameEntries() {
        // Notes are one line in the vault, so a note read back is one line too.
        val list = listOf(sleep, math, desk.copy(note = "Wrote ☕ 🙂, \"quoted\" #café"), running)
        val text = Export.json(list, settings, rows, "2026-12-19T22:00:00-07:00", o)
        val file = Backup.read(text)
        assertEquals(1, file.version)
        assertEquals(Export.sorted(list), Export.sorted(file.entries))
        assertEquals(rows, file.rows)
        assertEquals(settings, file.settings)
    }

    @Test fun offTheClockTravelsInTheBackupAndMerges() {
        // Sleep set to count (no) and Work set off the clock (yes): an import into another vault keeps both.
        val r = listOf(PathRow("Sleep", offClock = false), PathRow("Work/Commute", offClock = true), PathRow("Body"))
        val file = Backup.read(Export.json(listOf(math), settings, r, "x", o))
        assertEquals(r, file.rows)
        // A row here with an empty cell takes the backup's; one set here keeps its own.
        assertEquals(false, Backup.mergeRow(PathRow("Sleep"), PathRow("Sleep", offClock = false))?.offClock)
        assertEquals(true, Backup.mergeRow(PathRow("Sleep", offClock = true), PathRow("Sleep", offClock = false))?.offClock ?: true)
    }

    @Test fun jsonHasTheDocumentedShape() {
        val text = Export.json(listOf(math), settings, rows, "2026-12-19T22:00:00-07:00", o)
        for (k in listOf("\"format\": \"obsitime\"", "\"version\": 1", "\"exported\"", "\"settings\"", "\"paths\"", "\"entries\"", "\"tags\": [", "\"minutes\": 118", "\"start\": \"2026-12-19T07:05:00-07:00\"", "\"key-depth\": 2")) {
            assertTrue("missing $k", text.contains(k))
        }
    }

    @Test fun restoreTwiceAddsNothing() {
        val text = Export.json(listOf(sleep, math, desk), settings, rows, "x", o)
        val file = Backup.read(text)
        // Nothing here yet: all go in.
        assertEquals(3, Backup.toAdd(file, emptySet()).size)
        // After the first restore the same file adds nothing, and says so.
        val here = file.entries.map { Backup.keyOf(it) }.toSet()
        assertEquals(0, Backup.toAdd(file, here).size)
        val s = Backup.summary(file, here)
        assertEquals(3, s.already)
        assertEquals(0, s.adding)
    }

    @Test fun sameIdOnAnotherDayIsAnotherEntry() {
        val a = e("tabc123", "2026-12-18", 420, 480, "School")
        val b = a.copy(date = "2026-12-19")
        val file = Backup.read(Export.json(listOf(a, b), null, emptyList(), "x", o))
        assertEquals(2, file.entries.size)
        assertEquals(listOf(b), Backup.toAdd(file, setOf(Backup.keyOf(a))))
    }

    @Test fun summaryReadsLikeTheBrief() {
        val s = app.obsitime.data.RestoreSummary(1284, "2025-03-02", "2026-12-19", 14, 37)
        assertEquals("1,284 entries, 2025-03-02 to 2026-12-19, 14 paths, 37 already here", Backup.summaryText(s))
        assertEquals("1 entry, 2026-12-19, 1 path", Backup.summaryText(app.obsitime.data.RestoreSummary(1, "2026-12-19", "2026-12-19", 1, 0)))
    }

    @Test fun notOursIsSaidPlainly() {
        assertEquals("That file is not an ObsiTime backup.", runCatching { Backup.read("{\"a\":1}") }.exceptionOrNull()?.message)
        assertEquals("That file is not JSON.", runCatching { Backup.read("date,start") }.exceptionOrNull()?.message)
        assertTrue(runCatching { Backup.read("{\"format\":\"obsitime\",\"version\":2}") }.exceptionOrNull() is Backup.NotOurs)
    }

    @Test fun handWrittenJsonIsReadTolerantly() {
        val text = """{"format":"obsitime","entries":[
            {"date":"2026-12-19","start":"07:00","end":"08:30","path":"School / Math","tags":["focus","#late"],"note":"worksheet #focus"},
            {"start":"2026-12-19T23:00:00-07:00","minutes":90,"path":"Body/Sleep"},
            {"start":"nonsense","path":"X"}
        ]}"""
        val f = Backup.read(text)
        assertEquals(2, f.entries.size)
        val m = f.entries.first { it.path == "School/Math" }
        assertEquals(420, m.start)
        assertEquals(510, m.end)
        assertEquals("worksheet #focus #late", m.note)
        val s = f.entries.first { it.path == "Body/Sleep" }
        assertEquals(1380, s.start)
        assertEquals(1470, s.end)
    }

    @Test fun mergeRowKeepsWhatIsHere() {
        val here = PathRow("School", "#111111", "", listOf("sch"), emptyList())
        val from = PathRow("School", "#4C7BD9", "≥ 4h day", listOf("SCH", "study"), listOf("Old school"))
        assertEquals(PathRow("School", "#111111", "≥ 4h day", listOf("sch", "study"), listOf("Old school")), Backup.mergeRow(here, from))
        assertEquals(null, Backup.mergeRow(from, from))
        assertEquals(from, Backup.mergeRow(null, from))
    }

    // ------------------------------------------------------------ Calendar

    @Test fun icsEscapesText() {
        assertEquals("a\\,b\\;c\\\\d\\ne\\nf", Export.icsText("a,b;c\\d\ne\r\nf"))
    }

    @Test fun icsFoldsAt75OctetsWithoutSplittingACharacter() {
        val long = "DESCRIPTION:" + "é☕".repeat(40) + "x".repeat(50)
        val folded = Export.icsFold(long)
        val parts = folded.split("\r\n")
        assertTrue(parts.size > 1)
        parts.forEach { assertTrue("too long: ${it.toByteArray().size}", it.toByteArray(Charsets.UTF_8).size <= 75) }
        parts.drop(1).forEach { assertTrue(it.startsWith(" ")) }
        // Unfolding gives the line back exactly.
        assertEquals(long, folded.replace("\r\n ", ""))
        assertEquals("SUMMARY:short", Export.icsFold("SUMMARY:short"))
    }

    @Test fun icsHasOneEventPerFinishedEntryInUtc() {
        val text = Export.ics(listOf(math, sleep, running, desk), o, LocalDateTime.of(2026, 12, 20, 5, 0))
        assertTrue(text.startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"))
        assertTrue(text.endsWith("END:VCALENDAR\r\n"))
        assertEquals(3, Regex("BEGIN:VEVENT").findAll(text).count())
        val unfolded = text.replace("\r\n ", "")
        assertTrue(unfolded.contains("DTSTART:20261219T140500Z\r\nDTEND:20261219T160300Z"))
        // Past midnight: ends the next morning.
        assertTrue(unfolded.contains("DTSTART:20261219T061200Z\r\nDTEND:20261219T134800Z"))
        // The desk is in London.
        assertTrue(unfolded.contains("DTSTART:20261219T193000Z"))
        assertTrue(unfolded.contains("SUMMARY:School/Math/Homework/Ch 1"))
        assertTrue(unfolded.contains("DESCRIPTION:Finished the 1.8 worksheet\\, \"all\" of it #focus #with-josiah\\nRating: Good"))
        assertTrue(unfolded.contains("CATEGORIES:focus,with-josiah"))
        assertTrue(unfolded.contains("UID:2026-12-19-t7k2m3@obsitime"))
        assertTrue(unfolded.contains("DTSTAMP:20261220T050000Z"))
        assertFalse(unfolded.contains("SUMMARY:Phone"))
        text.split("\r\n").forEach { assertTrue(it.toByteArray(Charsets.UTF_8).size <= 75) }
    }

    // ------------------------------------------------------------ Markdown

    @Test fun markdownIsTheVaultLinesPerDay() {
        val md = Export.markdown(listOf(math, sleep, running))
        assertEquals(
            "## 2026-12-18\n- 23:12 – 06:48+1 **Body/Sleep** ^t7k2m1\n\n" +
                "## 2026-12-19\n- 07:05 – 09:03 **School/Math/Homework/Ch 1** ★5 Finished the 1.8 worksheet, \"all\" of it #focus #with-josiah ^t7k2m3\n" +
                "- 21:00 – **Phone** ^t7k2m9\n",
            md,
        )
    }

    @Test fun fileNames() {
        assertEquals("ObsiTime.csv", Export.fileName(null, null, app.obsitime.data.ExportFormat.Csv))
        assertEquals("ObsiTime 2026-12-01 to 2026-12-19.ics", Export.fileName("2026-12-01", "2026-12-19", app.obsitime.data.ExportFormat.Ics))
        assertEquals("ObsiTime 2026-12-19.md", Export.fileName("2026-12-19", "2026-12-19", app.obsitime.data.ExportFormat.Markdown))
    }
}
