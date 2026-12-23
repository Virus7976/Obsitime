package app.obsitime

import app.obsitime.TimeFixtures.hm
import app.obsitime.data.WallClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Midnight, daylight saving and time zone travel: entry minutes are the wall clock, moments are real. */
class WallClockTest {
    // New York in 2026: clocks go forward on 8 March at 02:00 and back on 1 November at 02:00.
    private val ny = ZoneId.of("America/New_York")
    private val hour = 3_600_000L

    @Test fun aFixedOffsetIsPlain() {
        val z = ZoneOffset.ofHours(-7)
        assertEquals(Instant.parse("2026-12-22T07:00:00Z").toEpochMilli(), WallClock.msOf("2026-12-22", 0, z))
        assertEquals(Instant.parse("2026-12-22T16:30:00Z").toEpochMilli(), WallClock.msOf("2026-12-22", hm(9, 30), z))
    }

    @Test fun tenOClockIsTenOClockOnTheMorningTheClocksGoForward() {
        val d = "2026-03-08"
        val ten = WallClock.msOf(d, hm(10), ny)
        // Nine real hours after midnight, since 02:00 to 03:00 never happened.
        assertEquals(9 * hour, ten - WallClock.msOf(d, 0, ny))
        assertEquals(d to hm(10), WallClock.pointOf(ten, ny))
        // The old way (real minutes added to the zoned midnight) lands at 11:00: the timer showed an hour too little.
        val old = LocalDate.parse(d).atStartOfDay(ny).plusMinutes(hm(10).toLong()).toInstant().toEpochMilli()
        assertNotEquals(old, ten)
        assertEquals(hour, old - ten)
    }

    @Test fun tenOClockIsTenOClockOnTheMorningTheClocksGoBack() {
        val d = "2026-11-01"
        assertEquals(11 * hour, WallClock.msOf(d, hm(10), ny) - WallClock.msOf(d, 0, ny))
        assertEquals(d to hm(10), WallClock.pointOf(WallClock.msOf(d, hm(10), ny), ny))
    }

    @Test fun aNightOverTheChangeIsShorterOrLongerInRealTime() {
        assertEquals(7 * 60, WallClock.realMinutes("2026-03-07", hm(23), "2026-03-08", hm(7), ny))
        assertEquals(8 * 60, WallClock.wallMinutes("2026-03-07", hm(23), "2026-03-08", hm(7)))
        assertEquals(9 * 60, WallClock.realMinutes("2026-10-31", hm(23), "2026-11-01", hm(7), ny))
    }

    @Test fun aMinutePastMidnightIsOnTheNextDay() {
        assertEquals(WallClock.msOf("2026-12-23", 30, ny), WallClock.msOf("2026-12-22", hm(24, 30), ny))
        assertEquals("2026-12-23" to 30, WallClock.pointOf(WallClock.msOf("2026-12-22", hm(24, 30), ny), ny))
        // Over the year's end too.
        assertEquals(WallClock.msOf("2027-01-01", hm(1), ny), WallClock.msOf("2026-12-31", hm(25), ny))
    }

    @Test fun aTimeInTheSkippedHourMovesForward() {
        assertEquals(WallClock.msOf("2026-03-08", hm(3, 30), ny), WallClock.msOf("2026-03-08", hm(2, 30), ny))
    }

    @Test fun aTimeInTheRepeatedHourTakesTheFirst() {
        val first = Instant.parse("2026-11-01T05:30:00Z").toEpochMilli() // 01:30 EDT
        assertEquals(first, WallClock.msOf("2026-11-01", hm(1, 30), ny))
    }

    @Test fun aTimerNeverStartsInTheFuture() {
        // Started at 15:00 in Tokyo, now flown to Honolulu: the wall clock reads earlier than the start.
        val now = Instant.parse("2026-12-22T00:00:00Z").toEpochMilli() // 14:00 in Honolulu on 21 Dec
        val honolulu = ZoneId.of("Pacific/Honolulu")
        assertEquals(now, WallClock.startMs("2026-12-21", hm(15), honolulu, now))
        // An ordinary start is kept as it is.
        assertEquals(WallClock.msOf("2026-12-21", hm(13), honolulu), WallClock.startMs("2026-12-21", hm(13), honolulu, now))
    }
}
