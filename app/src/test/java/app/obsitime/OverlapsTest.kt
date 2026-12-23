package app.obsitime

import app.obsi.core.time.Now
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Overlaps
import app.obsitime.data.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlapsTest {
    private val d = "2026-12-21"

    @Test fun twoPhonesTrackingAtOnceOverlap() {
        val x = day(d, listOf(e(d, "a", hm(9), hm(10), "School", device = "Phone"), e(d, "b", hm(9, 20), hm(11), "Read", device = "Desk")))
        val o = Overlaps.find(x).single()
        assertEquals(hm(9, 20) to hm(10), o.from to o.to)
        assertEquals(40, o.minutes)
        assertFalse(o.samePath)
        assertEquals("School and Read, 09:20 to 10:00", Overlaps.words(o))
        assertEquals("Phone and Desk", Overlaps.devices(o))
        assertEquals(40, Overlaps.doubled(listOf(o)))
    }

    @Test fun touchingOrBarelyOverlappingIsFine() {
        val touching = day(d, listOf(e(d, "a", hm(9), hm(10), "School"), e(d, "b", hm(10), hm(11), "Read")))
        assertTrue(Overlaps.find(touching).isEmpty())
        val oneMinute = day(d, listOf(e(d, "a", hm(9), hm(10, 1), "School"), e(d, "b", hm(10), hm(11), "Read")))
        assertTrue(Overlaps.find(oneMinute).isEmpty())
    }

    @Test fun samePathTwiceIsSaidOnceAndJoins() {
        val x = day(d, listOf(e(d, "a", hm(9), hm(10), "Read", rating = 5, note = "ch 3"), e(d, "b", hm(9, 30), hm(10, 30), "read", note = "ch 3")))
        val o = Overlaps.find(x).single()
        assertTrue(o.samePath)
        assertEquals("Read twice, 09:30 to 10:00", Overlaps.words(o))
        assertNull(Overlaps.devices(o))
        val j = Overlaps.join(o.b, o.a)
        assertEquals("a", j.first.id)
        assertEquals(hm(9) to hm(10, 30), j.start to j.end)
        assertEquals(5, j.rating)
        assertEquals("ch 3", j.note)
    }

    @Test fun joiningWithTheRunningOneKeepsItRunning() {
        val x = day(d, listOf(e(d, "a", hm(9), hm(10), "Read"), e(d, "r", hm(9, 30), null, "Read")), Now(d, hm(11)))
        val o = Overlaps.find(x).single()
        assertNull(Overlaps.join(o.a, o.b).end)
    }

    @Test fun keepingOneTrimsTheOtherLikeTheEntrySheet() {
        val x = day(d, listOf(e(d, "a", hm(9), hm(10), "School"), e(d, "b", hm(9, 20), hm(11), "Read")))
        val o = Overlaps.find(x).single()
        // Keep School: Read starts at 10:00.
        assertEquals(Trim.Start::class, Overlaps.keep(o.a, o.b).single()::class)
        assertEquals(hm(10), (Overlaps.keep(o.a, o.b).single() as Trim.Start).start)
        // Keep Read: School ends at 9:20.
        assertEquals(hm(9, 20), (Overlaps.keep(o.b, o.a).single() as Trim.End).end)
    }

    @Test fun oneInsideTheOtherGoesOrCuts() {
        val x = day(d, listOf(e(d, "a", hm(9), hm(12), "School"), e(d, "b", hm(10), hm(11), "Read")))
        val o = Overlaps.find(x).single()
        assertTrue(Overlaps.keep(o.a, o.b).single() is Trim.Remove)
        val cut = Overlaps.keep(o.b, o.a).single() as Trim.Cut
        assertEquals(hm(10) to hm(11), cut.cutFrom to cut.cutTo)
    }

    @Test fun threeAtOnceGiveEveryPair() {
        val x = day(d, listOf(e(d, "a", hm(9), hm(12), "School"), e(d, "b", hm(10), hm(11), "Read"), e(d, "c", hm(10, 30), hm(13), "Gym")))
        val pairs = Overlaps.find(x).map { it.a.id + it.b.id }
        assertEquals(listOf("ab", "ac", "bc"), pairs)
    }

    @Test fun anEntryPastMidnightOverlapsOnItsOwnDay() {
        val x = day(d, listOf(e(d, "s", hm(23), 1440 + hm(7), "Sleep"), e(d, "p", hm(23, 30), hm(23, 50), "Phone")))
        assertEquals(20, Overlaps.find(x).single().minutes)
    }
}
