package app.obsitime

import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeShared
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Alongside
import app.obsitime.data.Overlaps
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AlongsideTest {
    private val d = "2027-03-10"
    private val rows = mapOf("podcast" to PathRow.empty("Podcast").copy(alongside = true))

    @After fun reset() { Alongside.rows = emptyMap() }

    @Test fun stoppingMovesTheRunToTheWaitingListInOneStepWithAFixedId() {
        val runs = listOf(Alongside.encodeRun(Alongside.Run("Podcast", "2026-12-20", 600, 0L)), Alongside.encodeRun(Alongside.Run("Drive", "2026-12-20", 610, 0L)))
        val (left, dones, d) = Alongside.stopIn(runs, emptyList(), "podcast", "2026-12-20", 640, 1, "t123456")
        assertEquals(listOf("Drive"), Alongside.runs(left).map { it.path })
        assertEquals(Alongside.Done("Podcast", "2026-12-20", 600, 640, "t123456"), d)
        // The id survives the phone file, so a second flush finds the entry already written.
        assertEquals(d, Alongside.decodeDone(dones.single()))
        // Lines from before ids still read.
        assertEquals(Alongside.Done("Podcast", "2026-12-20", 600, 640), Alongside.decodeDone("Podcast\t2026-12-20\t600\t640"))
        // Too short: the run goes, nothing waits. Not running: nothing changes.
        val (left2, dones2, d2) = Alongside.stopIn(runs, emptyList(), "Drive", "2026-12-20", 610, 1, "x")
        assertEquals(1, left2.size); assertTrue(dones2.isEmpty()); assertNull(d2)
        assertEquals(Triple(runs, emptyList<String>(), null), Alongside.stopIn(runs, emptyList(), "Gym", "2026-12-20", 700, 1, "x"))
    }

    @Test fun aPathAndThoseUnderItRunAlongside() {
        assertTrue(Alongside.isOn("Podcast", rows))
        assertTrue(Alongside.isOn("Podcast/History", rows))
        assertFalse(Alongside.isOn("Driving", rows))
    }

    @Test fun runsAndWaitingEntriesSurviveTheirText() {
        val r = Alongside.Run("Podcast/History", d, hm(8, 10), 123L)
        assertEquals(r, Alongside.decodeRun(Alongside.encodeRun(r)))
        val w = Alongside.Done("Podcast", d, hm(8, 10), hm(8, 40))
        assertEquals(w, Alongside.decodeDone(Alongside.encodeDone(w)))
        assertNull(Alongside.decodeRun("junk"))
        assertNull(Alongside.decodeDone("Podcast\t$d\t50\t40"))
        assertEquals(listOf(r), Alongside.runs(listOf(Alongside.encodeRun(r), "bad")))
        assertEquals(r, Alongside.find(listOf(r), "podcast/history"))
    }

    @Test fun stoppingKeepsWhatRanUnlessTooShort() {
        val r = Alongside.Run("Podcast", d, hm(8, 10), 0L)
        assertEquals(Alongside.Done("Podcast", d, hm(8, 10), hm(8, 40)), Alongside.stop(r, d, hm(8, 40), 1))
        // Past midnight it stays in the note of the day it started, as core keeps a long run.
        assertEquals(hm(24) + hm(0, 30), Alongside.stop(Alongside.Run("Podcast", d, hm(23), 0L), "2027-03-11", hm(0, 30), 1)!!.end)
        // Shortest entry to keep applies to alongside runs too.
        assertNull(Alongside.stop(r, d, hm(8, 13), 5))
        assertNotNull(Alongside.stop(r, d, hm(8, 15), 5))
        assertNull(Alongside.stop(r, d, hm(8, 10), 1))
        assertEquals(30, Alongside.minutes(r, d, hm(8, 40)))
    }

    /** An open entry that began before a finished one would end where it starts, so the finished one waits. */
    @Test fun waitsWhileAnEarlierRunIsOpen() {
        val w = Alongside.Done("Podcast", d, hm(8, 10), hm(8, 40))
        assertTrue(Alongside.writable(w, null, null))
        assertFalse(Alongside.writable(w, d, hm(8))) // Driving since 08:00 still runs
        assertTrue(Alongside.writable(w, d, hm(8, 45))) // a later start is not cut by it
        assertTrue(Alongside.writable(w, "2027-03-11", hm(0, 5)))
        assertFalse(Alongside.writable(w, "2027-03-09", hm(23)))
    }

    @Test fun bothCountAndTheOverlapIsNotFlagged() {
        val x = day(d, listOf(e(d, "drive", hm(8), hm(9), "Driving"), e(d, "pod", hm(8, 10), hm(8, 40), "Podcast")))
        // Totals count both: alongside time is not taken off.
        assertEquals(90, x.total)
        assertTrue(Overlaps.find(x, alongside = { Alongside.isOn(it, rows) }).isEmpty())
        assertEquals(1, Overlaps.find(x, alongside = { false }).size)
        // The same alongside path twice is still a mistake.
        val twice = day(d, listOf(e(d, "a", hm(8), hm(9), "Podcast"), e(d, "b", hm(8, 30), hm(9, 30), "Podcast")))
        assertEquals(1, Overlaps.find(twice, alongside = { Alongside.isOn(it, rows) }).size)
        // Review's own line.
        assertEquals("30m alongside other paths", Alongside.line(listOf(x)) { Alongside.isOn(it, rows) })
        assertNull(Alongside.line(listOf(x)) { false })
    }

    // ------------------------------------------------------------ Learned setup

    private val today = LocalDate.parse("2027-03-20")

    private fun overlapDays(n: Int, perDay: Int = 1) = (1..n).map { "2027-03-1$it" }.let { dates ->
        days(dates, dates.flatMap { dt ->
            (0 until perDay).flatMap { k ->
                val base = hm(8 + k * 3)
                listOf(e(dt, "d$k", base, base + 60, "Driving"), e(dt, "p$k", base + 10, base + 40, "Podcast"))
            }
        })
    }

    @Test fun offersTheShorterPathAfterThreeDays() {
        val o = Alongside.evidence(overlapDays(3, 2), TimeShared.DEFAULT, today, emptyMap()) { true }
        assertNotNull(o)
        assertEquals("alongside:podcast", o!!.id)
        assertEquals("Podcast", o.path)
        assertEquals("Driving", o.target)
        assertEquals("Podcast overlapped Driving 6 times. Let it run alongside?", o.text)
        assertTrue(o.text.length < 60)
    }

    @Test fun noOfferWithTooLittleOrWhenSetOrDeclined() {
        assertNull(Alongside.evidence(overlapDays(2, 2), TimeShared.DEFAULT, today, emptyMap()) { true })
        assertNull(Alongside.evidence(overlapDays(3), TimeShared.DEFAULT, today, rows) { true })
        assertNull(Alongside.evidence(overlapDays(3), TimeShared.DEFAULT.copy(declinedOffers = listOf("alongside:podcast")), today, emptyMap()) { true })
        assertNull(Alongside.evidence(overlapDays(3), TimeShared.DEFAULT, today, emptyMap()) { it.shown != "Podcast" })
        assertNotNull(Alongside.evidence(overlapDays(3), TimeShared.DEFAULT, today, emptyMap()) { true })
    }
}
