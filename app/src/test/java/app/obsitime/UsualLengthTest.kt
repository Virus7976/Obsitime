package app.obsitime

import app.obsi.core.time.Now
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.UsualLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsualLengthTest {
    private val dates = (14..20).map { "2026-12-%02d".format(it) }

    /** One [path] entry a day of [lengths] minutes, at 9:00. */
    private fun history(path: String, lengths: List<Int>) =
        days(dates.take(lengths.size), lengths.mapIndexed { i, m -> e(dates[i], "x$i", hm(9), hm(9) + m, path) })

    @Test fun tooLittleHistoryHasNoUsual() {
        assertNull(UsualLength.of(history("Read", listOf(30, 40, 50)), "Read"))
    }

    @Test fun medianAndLongFromFinishedEntries() {
        val u = UsualLength.of(history("Read", listOf(30, 40, 50, 60, 200)), "Read")!!
        assertEquals(50, u.median)
        assertEquals(200, u.long)
        assertEquals(5, u.samples)
    }

    @Test fun otherPathsMisTapsAndTheRunningOneDoNotCount() {
        val d = "2026-12-20"
        val list = days(
            listOf(d),
            listOf(
                e(d, "a", hm(6), hm(6, 40), "Read"), e(d, "b", hm(7), hm(7, 40), "Read"),
                e(d, "c", hm(8), hm(8, 40), "Read"), e(d, "t", hm(9), hm(9, 1), "Read"),
                e(d, "o", hm(10), hm(13), "School/Read"), e(d, "r", hm(14), null, "Read"),
            ),
            Now(d, hm(18)),
        )
        // Three real entries of Read: the one-minute tap, School/Read and the running one are left out.
        assertNull(UsualLength.of(list, "Read"))
        assertEquals(40, UsualLength.of(list + history("Read", listOf(40)), "read")!!.median)
    }

    @Test fun asksPastNearlyEveryRunWithinFloorAndCeiling() {
        // A path with no history waits the hours set.
        assertEquals(180, UsualLength.askAfter(null, 3))
        // Usually 20m, at most 30m: asks after 45m (30 + 15), not 3 hours.
        assertEquals(45, UsualLength.askAfter(UsualLength.Usual(20, 30, 8), 3))
        // A five-minute habit still gets half an hour.
        assertEquals(UsualLength.FLOOR, UsualLength.askAfter(UsualLength.Usual(5, 8, 8), 3))
        // Sleep: usually 8h, up to 9h. Asks after 12h (1.5 x median) rather than at 3h.
        assertEquals(720, UsualLength.askAfter(UsualLength.Usual(480, 540, 8), 3))
        // Never later than 16 hours.
        assertEquals(UsualLength.CEILING, UsualLength.askAfter(UsualLength.Usual(900, 1000, 8), 3))
    }

    @Test fun theUsualEndIsOfferedOnlyWhenItIsBehindUs() {
        val u = UsualLength.Usual(45, 60, 6)
        assertEquals(45, UsualLength.usualEnd(u, 100))
        assertNull(UsualLength.usualEnd(u, 45))
        assertNull(UsualLength.usualEnd(null, 100))
    }

    @Test fun percentileIsNearestRank() {
        assertEquals(3, UsualLength.percentile(listOf(1, 2, 3, 4, 5), 0.5))
        assertEquals(5, UsualLength.percentile(listOf(1, 2, 3, 4, 5), 0.9))
        assertEquals(0, UsualLength.percentile(emptyList(), 0.5))
    }
}
