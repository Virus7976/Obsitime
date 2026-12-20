package app.obsitime

import app.obsi.core.time.Entry
import app.obsitime.data.DataTools
import app.obsitime.data.Imported
import app.obsitime.data.SettingChoices
import app.obsitime.system.MorningTime
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

/** "Only days with a daily note" on import, and the "Make the daily note" choices. */
class DailyNoteChoicesTest {
    private fun im(date: String, start: Int) = Imported(date, Entry("t$start", start, start + 30, "Read", null, ""))

    @Test fun daysWithNoNoteAreLeftOutAndCounted() {
        val notes = setOf("2026-12-18", "2026-12-20")
        val list = listOf(im("2026-12-17", 60), im("2026-12-18", 60), im("2026-12-18", 120), im("2026-12-19", 60), im("2026-12-19", 120), im("2026-12-20", 60))
        val (keep, missing) = DataTools.onlyNotedDays(list, { it in notes }) { it.date }
        assertEquals(listOf("2026-12-18", "2026-12-18", "2026-12-20"), keep.map { it.date })
        assertEquals("the order is kept", listOf(60, 120, 60), keep.map { it.entry.start })
        // Two days (the 17th and the 19th) have no note; days are counted, not entries.
        assertEquals(2, missing)
    }

    @Test fun eachDateIsAskedOnce() {
        val asked = ArrayList<String>()
        val list = (0 until 50).map { im(if (it % 2 == 0) "2026-12-18" else "2026-12-19", it) }
        val (keep, missing) = DataTools.onlyNotedDays(list, { asked += it; it == "2026-12-18" }) { it.date }
        assertEquals(listOf("2026-12-18", "2026-12-19"), asked)
        assertEquals(25, keep.size)
        assertEquals(1, missing)
    }

    @Test fun nothingToImportAndEveryDayNoted() {
        assertEquals(emptyList<Imported>() to 0, DataTools.onlyNotedDays(emptyList<Imported>(), { false }) { it.date })
        val list = listOf(im("2026-12-18", 60), im("2026-12-19", 60))
        assertEquals(list to 0, DataTools.onlyNotedDays(list, { true }) { it.date })
        assertEquals(emptyList<Imported>() to 2, DataTools.onlyNotedDays(list, { false }) { it.date })
    }

    @Test fun makeTheDailyNoteChoices() {
        assertEquals(listOf("track", "morning", "never"), SettingChoices.MAKE_DAILY.map { it.first })
        assertEquals("When I track", SettingChoices.MAKE_DAILY.first().second)
    }

    @Test fun theMorningAlarmIsTheNextTimeItComes() {
        val at = { s: String -> LocalDateTime.parse(s) }
        assertEquals(at("2026-12-19T06:00"), MorningTime.nextAt(at("2026-12-19T05:59"), "06:00"))
        assertEquals("at the minute itself it is tomorrow", at("2026-12-20T06:00"), MorningTime.nextAt(at("2026-12-19T06:00"), "06:00"))
        assertEquals(at("2026-12-20T07:30"), MorningTime.nextAt(at("2026-12-19T14:00"), "07:30"))
        assertEquals("a bad time falls back to 06:00", at("2026-12-20T06:00"), MorningTime.nextAt(at("2026-12-19T14:00"), "soon"))
    }
}
