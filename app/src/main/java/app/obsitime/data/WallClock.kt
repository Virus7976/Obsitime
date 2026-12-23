package app.obsitime.data

import app.obsi.core.time.TimeDates
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Entry times are wall-clock minutes after the midnight of their date (the line format, shared with the Hours
 * plugin). These turn them into real moments and back, right across a daylight-saving change and a time zone
 * change. No Android in it.
 *
 * - [msOf] reads the minute on the wall clock: 10:00 on the morning the clocks went forward is 10:00, not 11:00.
 *   (Adding minutes to the zoned midnight counts real minutes and lands an hour off on those two days a year.)
 * - A minute past 1440 is on a later day, as an entry that ran past midnight stores it.
 * - A wall time in the skipped hour moves forward by the gap; in the repeated hour it takes the earlier one.
 */
object WallClock {
    fun msOf(date: String, minute: Int, zone: ZoneId): Long {
        val d = TimeDates.parseYmd(date) ?: LocalDate.now(zone)
        return d.atStartOfDay().plusMinutes(minute.toLong()).atZone(zone).toInstant().toEpochMilli()
    }

    /** The date and wall minute of a real moment in [zone]. */
    fun pointOf(ms: Long, zone: ZoneId): Pair<String, Int> {
        val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
        return TimeDates.ymd(t) to TimeDates.minuteOf(t)
    }

    /**
     * When a timer started, for a chronometer. Never in the future: after flying west the stored wall start can be
     * later than the wall clock now; the timer then shows 0:00 and counts up rather than a negative time.
     */
    fun startMs(date: String, minute: Int, zone: ZoneId, nowMs: Long): Long = minOf(msOf(date, minute, zone), nowMs)

    /** Real minutes between two wall points: 8h on the wall over the night the clocks went forward is 7h. */
    fun realMinutes(fromDate: String, fromMin: Int, toDate: String, toMin: Int, zone: ZoneId): Int =
        ((msOf(toDate, toMin, zone) - msOf(fromDate, fromMin, zone)) / 60_000L).toInt()

    /** The wall minutes between two dates' midnights, past [TimeDates.DAY] for each day crossed. */
    fun wallMinutes(fromDate: String, fromMin: Int, toDate: String, toMin: Int): Int =
        TimeDates.daysBetween(fromDate, toDate) * TimeDates.DAY + toMin - fromMin
}
