package app.obsitime

import app.obsi.core.time.Now
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.LastSeen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LastSeenTest {
    private val dates = listOf("2026-12-20", "2026-12-21", "2026-12-22")
    private val read = days(
        dates,
        listOf(
            e("2026-12-20", "a", hm(9), hm(10), "Read", rating = 5, note = "#calm chapter 3"),
            e("2026-12-21", "b", hm(8), hm(12), "Work"),
            e("2026-12-22", "c", hm(9), hm(11), "Math"),
            e("2026-12-22", "d", hm(22, 4), null, "School"),
        ),
        Now("2026-12-22", hm(23)),
    ).associateBy { it.date }

    @Test fun keepsTheDaysAndTheRunningEntryCountsUpToNow() {
        val text = LastSeen.encode(read, "2026-12-22")!!
        // Read back the next morning: the run from last night still runs, up to now.
        val back = LastSeen.decode(text, "2026-12-23", hm(7))!!
        assertEquals(listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23"), back.map { it.date })
        val run = back.flatMap { it.entries }.single { it.running }
        assertEquals("d", run.id)
        assertEquals("School", run.shown)
        assertTrue(run.min >= 8 * 60)
        val a = back.first().entries.single()
        assertEquals(5, a.rating)
        assertEquals("#calm chapter 3", a.note)
        assertEquals(60, back.first().total)
    }

    @Test fun aDayWithNothingLoggedDoesNotEndTheCopy() {
        val withHole = read - "2026-12-21"
        val back = LastSeen.decode(LastSeen.encode(withHole, "2026-12-22")!!, "2026-12-22", hm(23))!!
        assertEquals(listOf("2026-12-20", "2026-12-21", "2026-12-22"), back.map { it.date })
        assertEquals(0, back[1].total)
        assertEquals("a", back.first().entries.single().id)
    }

    @Test fun aQuietTodayStillKeepsTheDaysBefore() {
        // Kept on the 24th, with nothing logged on the 23rd or the 24th: the 20th to the 22nd still come back.
        val text = LastSeen.encode(read, "2026-12-24")
        assertNotNull(text)
        val back = LastSeen.decode(text!!, "2026-12-24", hm(9))!!
        assertEquals("2026-12-20", back.first().date)
        assertEquals("2026-12-24", back.last().date)
    }

    @Test fun nothingToKeepOrTooOldOrBrokenGivesNothing() {
        assertNull(LastSeen.encode(emptyMap(), "2026-12-22"))
        val text = LastSeen.encode(read, "2026-12-22")!!
        assertNull(LastSeen.decode(text, "2026-12-30", hm(9)))
        assertNull(LastSeen.decode("{not json", "2026-12-22", hm(9)))
        assertNotNull(LastSeen.decode(text, "2026-12-22", hm(23)))
    }
}
