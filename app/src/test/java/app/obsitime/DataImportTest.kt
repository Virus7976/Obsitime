package app.obsitime

import app.obsi.core.time.Entry
import app.obsi.core.time.Lines
import app.obsi.core.time.TimeDoc
import app.obsi.core.time.TimeLine
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeActions.Act
import app.obsitime.data.Backup
import app.obsitime.data.CsvImport
import app.obsitime.data.DataTools
import app.obsitime.data.Export
import app.obsitime.data.ExportOptions
import app.obsitime.system.Automation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** Each import preset on a small sample, undo of exactly what went in, and automation that is off by default. */
class DataImportTest {
    private fun read(csv: String): CsvImport.Result {
        val rows = CsvImport.parse(csv)
        return CsvImport.entries(rows, CsvImport.guess(rows.first()))
    }

    // ------------------------------------------------------------ Presets

    @Test fun togglTrackDetailed() {
        val csv = "User,Email,Client,Project,Task,Description,Billable,Start date,Start time,End date,End time,Duration,Tags,Amount (USD)\n" +
            "Jake,j@example.com,,School,,Math homework,No,2026-12-18,23:30:00,2026-12-19,00:45:00,01:15:00,\"focus, late\",\n" +
            "Jake,j@example.com,,Body,,,No,2026-12-19,07:00:00,2026-12-19,07:20:00,00:20:00,,\n"
        assertEquals("toggl", CsvImport.detect(CsvImport.parse(csv).first())?.id)
        val r = read(csv)
        assertEquals(0, r.skipped)
        val a = r.entries[0]
        assertEquals("2026-12-18", a.date)
        assertEquals("School/Math homework", a.entry.path)
        assertEquals(23 * 60 + 30, a.entry.start)
        assertEquals(24 * 60 + 45, a.entry.end)
        assertEquals("#focus #late", a.entry.note)
        assertEquals("Body", r.entries[1].entry.path)
    }

    @Test fun clockifyDetailed() {
        val csv = "Project,Client,Description,Task,User,Group,Email,Tags,Billable,Start Date,Start Time,End Date,End Time,Duration (h),Duration (decimal),Billable Rate (USD),Billable Amount (USD)\n" +
            "Work,Acme,Report,,Jake,,j@example.com,deep,No,12/19/2026,09:00:00 AM,12/19/2026,10:30:00 AM,01:30:00,1.50,0.00,0.00\n"
        assertEquals("clockify", CsvImport.detect(CsvImport.parse(csv).first())?.id)
        val e = read(csv).entries.single()
        assertEquals("2026-12-19", e.date)
        assertEquals("Work/Report", e.entry.path)
        assertEquals(540, e.entry.start)
        assertEquals(630, e.entry.end)
        assertEquals("#deep", e.entry.note)
    }

    @Test fun simpleTimeTracker() {
        val csv = "activity name,time started,time ended,comment,categories,record tags,duration,duration minutes\n" +
            "Reading,2026-12-19 20:00:00,2026-12-19 21:15:00,Chapter 3,\"Study, Fun\",calm,01:15:00,75\n"
        assertEquals("stt", CsvImport.detect(CsvImport.parse(csv).first())?.id)
        val e = read(csv).entries.single()
        assertEquals("Study/Reading", e.entry.path)
        assertEquals(1200, e.entry.start)
        assertEquals(1275, e.entry.end)
        assertEquals("Chapter 3 #calm", e.entry.note)
    }

    @Test fun aTimeLogger() {
        val csv = "Activity type,Duration,From,To,Comment\nSleep,7:36,2026-12-18 23:12,2026-12-19 06:48,\nWalk,0:30,2026-12-19 07:00,2026-12-19 07:30,park\n"
        assertEquals("atimelogger", CsvImport.detect(CsvImport.parse(csv).first())?.id)
        val r = read(csv)
        assertEquals("Sleep", r.entries[0].entry.path)
        assertEquals("2026-12-18", r.entries[0].date)
        assertEquals(23 * 60 + 12, r.entries[0].entry.start)
        // Past midnight: stays under the day it started, as "+1".
        assertEquals(24 * 60 + 6 * 60 + 48, r.entries[0].entry.end)
        assertTrue(TimeLine.formatLine(r.entries[0].entry).contains("06:48+1"))
        assertEquals("park", r.entries[1].entry.note)
    }

    @Test fun obsiTimeJson() {
        val o = ExportOptions(ZoneId.of("America/Edmonton"))
        val list = listOf(
            Entry("t7k2m3", 425, 543, "School/Math", 5, "sheet #focus", true, "phone", "2026-12-19"),
            Entry("t7k2m9", 1260, null, "Phone", null, "", true, "phone", "2026-12-19"),
        )
        val r = CsvImport.fromObsiTime(Backup.read(Export.json(list, null, emptyList(), "x", o)))
        // A running entry has no end to import; it is counted as skipped.
        assertEquals(1, r.skipped)
        val e = r.entries.single()
        assertEquals("2026-12-19", e.date)
        assertEquals("t7k2m3", e.entry.id)
        assertEquals("", e.entry.device)
        assertEquals(5, e.entry.rating)
    }

    @Test fun idsComeFromStartAndPathSoAReimportAddsNothing() {
        val csv = "activity name,time started,time ended,comment,categories,record tags\nRead,2026-12-19 20:00,2026-12-19 21:00,,,\n"
        val a = read(csv).entries.single()
        val b = read(csv).entries.single()
        assertEquals(a, b)
        assertEquals(TimeLine.derivedId(1200, "Read"), a.entry.id)
    }

    // ------------------------------------------------------------ Undo

    @Test fun undoTakesOutOnlyThatDaysLine() {
        // Ids made from start and path repeat on other days; the month file has both.
        val id = TimeLine.derivedId(420, "Read")
        val text = "---\ntags: [hours-log]\n---\n%% hours import %%\n## 2026-12-18\n- 07:00 – 08:00 **Read** ^$id\n## 2026-12-19\n- 07:00 – 08:00 **Read** ^$id\n%% /hours import %%\n"
        val l = Lines(text)
        assertTrue(DataTools.removeOne(l, "import", "2026-12-19", id))
        val left = TimeDoc.parseDoc(l).entries
        assertEquals(listOf("2026-12-18"), left.map { it.date })
        // Its day heading went with it.
        assertFalse(l.toString().contains("## 2026-12-19"))
        assertFalse(DataTools.removeOne(l, "import", "2026-12-19", id))
        // Another device's line with the same id stays.
        assertFalse(DataTools.removeOne(l, "phone", "2026-12-18", id))
    }

    @Test fun undoInADailyNote() {
        val text = "# Time\n%% hours import %%\n- 07:00 – 08:00 **Read** ^tabc123\n- 09:00 – 10:00 **Walk** ^tdef456\n%% /hours import %%\n"
        val l = Lines(text)
        assertTrue(DataTools.removeOne(l, "import", "2026-12-19", "tabc123"))
        assertEquals(listOf("tdef456"), TimeDoc.parseDoc(l, "2026-12-19").entries.map { it.id })
    }

    @Test fun putManyWritesDaysInOrderAndKeepsWhatIsThere() {
        val text = "---\ntags: [hours-log]\n---\n%% hours phone %%\n## 2026-12-19\n- 08:00 – 09:00 **Mine** ^tmine01\n%% /hours phone %%\n\n%% hours import %%\n## 2026-12-18\n- 10:00 – 11:00 **Old** ^told001\n%% /hours import %%\n"
        val l = Lines(text)
        val add = (0 until 30).map { i ->
            val date = if (i % 2 == 0) "2026-12-17" else "2026-12-19"
            app.obsitime.data.Imported(date, Entry(TimeLine.derivedId(600 + i, "New"), 600 + i, 601 + i, "New", null, ""))
        }
        val place = app.obsi.core.time.Place("", true, false)
        assertTrue(DataTools.putMany(l, "import", add, place))
        val p = TimeDoc.parseDoc(l)
        assertEquals(31, p.entries.count { it.device == "import" })
        // The phone's region is not touched.
        assertEquals(listOf("tmine01"), p.entries.filter { it.device == "phone" }.map { it.id })
        val dates = Regex("""## (\d{4}-\d{2}-\d{2})""").findAll(l.toString().substringAfter("%% hours import %%")).map { it.groupValues[1] }.toList()
        assertEquals(listOf("2026-12-17", "2026-12-18", "2026-12-19"), dates)
        val starts = p.entries.filter { it.device == "import" && it.date == "2026-12-17" }.map { it.start }
        assertEquals(starts.sorted(), starts)
        // Undo of all of them leaves the old line and its day, and no empty headings.
        assertEquals(30, DataTools.removeMany(l, add.map { Triple("import", it.date, it.entry.id) }.toSet()))
        val after = l.toString().substringAfter("%% hours import %%")
        assertFalse(after.contains("2026-12-17"))
        assertFalse(after.contains("2026-12-19"))
        assertTrue(after.contains("^told001"))
    }

    @Test fun putManyLeavesARegionWithAnUnreadableLine() {
        val text = "%% hours import %%\n## 2026-12-18\n- something odd\n%% /hours import %%\n"
        val l = Lines(text)
        val add = listOf(app.obsitime.data.Imported("2026-12-19", Entry("tabc123", 600, 660, "New", null, "")))
        assertFalse(DataTools.putMany(l, "import", add, app.obsi.core.time.Place("", true, false)))
        assertEquals(text, l.toString())
    }

    // ------------------------------------------------------------ Automation

    @Test fun automationOffDoesNothing() {
        val ex = mapOf("path" to "School/Math")
        assertNull(Automation.fromBroadcast(false, TimeActions.START, ex))
        assertNull(Automation.fromBroadcast(false, TimeActions.STOP, emptyMap()))
        assertNull(Automation.fromBroadcast(false, TimeActions.TOGGLE, ex))
        assertNull(Automation.fromLink(false, "obsitime://start?path=School"))
        assertNull(Automation.fromLink(false, "obsitime://stop"))
    }

    @Test fun automationOnStartsStopsAndToggles() {
        assertEquals(Act.Start("School/Math", 10), Automation.fromBroadcast(true, TimeActions.START, mapOf("path" to "School/Math", "minutes_ago" to "10")))
        assertEquals(Act.Start("School/Math", 0), Automation.fromBroadcast(true, TimeActions.START, mapOf("path" to "School/Math")))
        assertEquals(Act.Stop, Automation.fromBroadcast(true, TimeActions.STOP, emptyMap()))
        assertEquals(Act.Toggle("Phone"), Automation.fromBroadcast(true, TimeActions.TOGGLE, mapOf("path" to "Phone")))
        assertNull(Automation.fromBroadcast(true, TimeActions.START, emptyMap()))
    }

    @Test fun automationTakesOnlyStartStopAndToggle() {
        // Rating, notes and day off stay inside the app.
        assertNull(Automation.fromBroadcast(true, TimeActions.RATE, mapOf("date" to "2026-12-19", "id" to "tabc123", "rating" to "5")))
        assertNull(Automation.fromBroadcast(true, TimeActions.DAY_OFF, emptyMap()))
        assertNull(Automation.fromBroadcast(true, "android.intent.action.BOOT_COMPLETED", emptyMap()))
    }

    @Test fun automationLinks() {
        assertEquals(Act.Start("School/Math", 5), Automation.fromLink(true, "obsitime://start?path=School%2FMath&minutes_ago=5"))
        assertEquals(Act.Start("School/Math Homework"), Automation.fromLink(true, "obsitime://start?path=School/Math Homework"))
        assertEquals(Act.Stop, Automation.fromLink(true, "obsitime://stop"))
        assertEquals(Act.Toggle("Phone"), Automation.fromLink(true, "obsitime://toggle?path=Phone"))
        assertNull(Automation.fromLink(true, "https://example.com/start?path=x"))
        assertNull(Automation.fromLink(true, "obsitime://delete?path=x"))
        assertNull(Automation.fromLink(true, "obsitime://start"))
    }
}
