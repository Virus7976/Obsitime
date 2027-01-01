package app.obsitime

import app.obsi.core.time.Now
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeShared
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.DayStart
import app.obsitime.data.DayStrip
import app.obsitime.data.Hm
import app.obsitime.data.Overlaps
import app.obsitime.data.SetupOffer
import app.obsitime.data.WallLayout
import app.obsitime.widget.WidgetStrip
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class DayStartTest {
    private val d1 = "2027-03-13"
    private val d2 = "2027-03-14"
    private val d3 = "2027-03-15"
    private val four = 4 * 60

    @Before fun h24() { Hm.h24 = true; DayStart.current = 0 }
    @After fun reset() { DayStart.current = 0 }

    @Test fun anEditNeverTrimsAnEntryOfAnotherDateAtTheSameClockTime() {
        // Day starts at 04:00. The logical day d2 holds d3's 01:00-02:00 (its small hours). Editing d2's own
        // 01:00-01:30 entry (it belongs to d1 as you see it) must not touch d3's entry, though both read 01:00.
        val cal = days(listOf(d1, d2, d3), listOf(
            e(d2, "mine", hm(1), hm(1, 30), "Work"),
            e(d2, "eve", hm(20), hm(22), "Read"),
            e(d3, "late", hm(1), hm(2), "Game"),
        ))
        val logical = DayStart.days(cal, d2, d2, four)
        val others = logical.flatMap { it.entries }
        assertTrue("the logical day holds d3's small hours", others.any { it.id == "late" })
        // Moving "mine" to 00:30-01:50 on d2: nothing of d3 overlaps it.
        assertTrue(DayStart.overlaps(others, "mine", d2, hm(0, 30), hm(1, 50)).isEmpty())
        // A new entry on the logical day d2 at 01:15-01:45 (lifted to d2 + 1440, in d3's note) does cut d3's Game,
        // and the trim is in d3's own minutes.
        val trims = DayStart.overlaps(others, null, d2, DayStart.lift(hm(1, 15), four), DayStart.endFrom(DayStart.lift(hm(1, 15), four), hm(1, 45)))
        assertEquals(1, trims.size)
        val t = trims.single()
        assertEquals("late", t.other.id)
        assertTrue(t is app.obsitime.data.Trim.Cut)
        assertEquals(hm(1, 15), (t as app.obsitime.data.Trim.Cut).cutFrom)
        // An evening entry of the day before still trims across midnight (its own date, its own minutes).
        val prev = DayStart.overlaps(cal.flatMap { it.entries }, null, d3, hm(0, 0), hm(0, 30))
        assertTrue(prev.none { it.other.id == "late" })
    }

    @Test fun aNewEntrysClockTimeGoesAfterTheDayStart() {
        assertEquals(hm(1, 30) + 1440, DayStart.lift(hm(1, 30), four))
        assertEquals(hm(5), DayStart.lift(hm(5), four))
        assertEquals(hm(1, 30), DayStart.lift(hm(1, 30), 0))
        // The end of a lifted start stays after it, in the same night.
        assertEquals(hm(2) + 1440, DayStart.endFrom(hm(1, 30) + 1440, hm(2)))
        assertEquals(hm(23), DayStart.endFrom(hm(22), hm(23)))
        assertEquals(hm(1) + 1440, DayStart.endFrom(hm(22), hm(1)))
        // Back on the calendar: the next date's note at its clock time.
        assertEquals(Now(d3, hm(1, 30)), DayStart.calendar(d2, DayStart.lift(hm(1, 30), four)))
    }

    @Test fun smallHoursBelongToTheDayBefore() {
        assertEquals(d1, DayStart.today(LocalDateTime.of(2027, 3, 14, 1, 30), four))
        assertEquals(d2, DayStart.today(LocalDateTime.of(2027, 3, 14, 4, 0), four))
        assertEquals(d2, DayStart.today(LocalDateTime.of(2027, 3, 14, 1, 30), 0))
        assertEquals(Now(d1, 1530), DayStart.point(Now(d2, 90), four))
        assertEquals(Now(d2, 300), DayStart.point(Now(d2, 300), four))
        assertEquals(Now(d2, 90), DayStart.calendar(d1, 1530))
        assertEquals(Now(d1, 600), DayStart.calendar(d1, 600))
    }

    @Test fun midnightGivesTheCalendarDaysBack() {
        val cal = days(listOf(d1, d2), listOf(e(d1, "a", hm(9), hm(10), "Work"), e(d2, "b", hm(1), hm(2), "Read")))
        assertEquals(cal, DayStart.days(cal, d1, d2, 0))
    }

    /** 23:00 to 02:00 with the day starting at 04:00 is one evening, and 01:00 to 02:00 of the 14th joins the 13th. */
    @Test fun anEveningPastMidnightIsOneDay() {
        val entries = listOf(
            e(d1, "early", hm(2), hm(3), "Party"), // the night of the 12th
            e(d1, "w", hm(9), hm(17), "Work"),
            e(d1, "n", hm(23), hm(24) + hm(2), "Gaming"), // 23:00 to 02:00, in the 13th's note
            e(d2, "r", hm(2, 30), hm(3), "Read"), // 02:30 on the 14th: still the 13th
            e(d2, "m", hm(9), hm(10), "Work"),
        )
        val cal = days(listOf("2027-03-12", d1, d2, d3), entries)
        val (a, b) = DayStart.days(cal, d1, d2, four)
        assertEquals(listOf("w", "n", "r"), a.entries.map { it.id })
        assertEquals(8 * 60 + 3 * 60 + 30, a.total)
        assertEquals(listOf("m"), b.entries.map { it.id })
        // The 13th's small-hours party belongs to the 12th.
        assertTrue(a.entries.none { it.id == "early" })
        // Entries keep their own note's date and start, so an edit finds them.
        assertEquals(d2 to hm(2, 30), a.entries.last().let { it.date to it.start })
        // Gaps are in minutes of the 13th: 17:00 to 23:00 and 02:00 to 02:30 of the 14th (1560 to 1590).
        assertEquals(listOf(1020 to 1380, 1560 to 1590), a.gaps.map { it.start to it.end })
    }

    @Test fun aNightsSleepSpillsIntoTheNextDay() {
        // Sleep from 02:00 to 09:00 on the 14th: the night of the 13th, spilling into the 14th from 04:00.
        val cal = days(listOf(d1, d2, d3), listOf(e(d2, "s", hm(2), hm(9), "Sleep"), e(d2, "w", hm(9), hm(10), "Work")))
        val b = DayStart.day(cal, d2, four)!!
        assertEquals(listOf("s"), b.spill.map { it.id })
        val segs = DayStrip.segments(b, from = four)
        assertEquals(listOf(four to hm(9), hm(9) to hm(10)), segs.map { it.start to it.end })
        assertTrue(segs.first().spill)
    }

    @Test fun theStripRunsFromTheDayStart() {
        val cal = days(listOf(d1, d2), listOf(e(d1, "n", hm(22), hm(23), "Gaming"), e(d2, "r", hm(1), hm(2), "Read")))
        val a = DayStart.day(cal, d1, four)!!
        val segs = DayStrip.segments(a, from = four)
        assertEquals(listOf(hm(22) to hm(23), 1500 to 1560), segs.map { it.start to it.end })
        assertEquals(0f, DayStrip.x(four, 1440f, four))
        assertEquals(1440f, DayStrip.x(four + 1440, 1440f, four))
        assertEquals(1500, DayStrip.minuteAt(1260f, 1440f, four))
        assertEquals(listOf("04", "10", "16", "22", "04"), DayStrip.labels(four))
        assertEquals(listOf("00", "06", "12", "18", "24"), DayStrip.labels(0))
        // The widget's strip the same, and the wallpaper's clock ring cut at midnight.
        val parts = WidgetStrip.parts(a, 1500, four)
        assertEquals(listOf(hm(22) to hm(23), 1500 to 1560), parts.map { it.start to it.end })
        assertEquals(listOf(60 to 120), WallLayout.clockParts(1500, 1560, "Read").map { it.start to it.end })
        assertEquals(listOf(1380 to 1440, 0 to 60), WallLayout.clockParts(1380, 1500, "Read").map { it.start to it.end })
    }

    @Test fun joinsAcrossMidnightMoveOnTheRightDate() {
        val cal = days(listOf(d1, d2), listOf(e(d2, "a", hm(0, 30), hm(1), "Read"), e(d2, "b", hm(1), hm(2), "Work")))
        val a = DayStart.day(cal, d1, four)!!
        val j = DayStrip.joins(DayStrip.segments(a, from = four)).single()
        assertEquals(hm(1), j.minute) // the note's own minute, for the write
        assertEquals(1500, j.at) // where it sits on the strip
        val moved = DayStrip.moved(DayStrip.segments(a, from = four), j, hm(1, 15))
        assertEquals(1515, moved.first { it.entry?.id == "a" }.end)
    }

    @Test fun overlapsCompareAcrossTheNotesOfOneDay() {
        val cal = days(listOf(d1, d2), listOf(e(d1, "n", hm(23), hm(24) + hm(1, 30), "Gaming"), e(d2, "r", hm(1), hm(2), "Read")))
        val a = DayStart.day(cal, d1, four)!!
        val o = Overlaps.find(a, alongside = { false }).single()
        assertEquals(1500 to 1530, o.from to o.to)
    }

    @Test fun typedTimes() {
        assertEquals("04:30", DayStart.clean("4:30"))
        assertEquals("05:00", DayStart.clean("5"))
        assertEquals("00:00", DayStart.clean("00:00"))
        assertNull(DayStart.clean("13:00"))
        assertNull(DayStart.clean("25"))
        assertNull(DayStart.clean("soon"))
        assertEquals(listOf("00:00", "03:00", "04:00", "05:00", DayStart.OTHER), DayStart.choices("04:00").map { it.first })
        assertEquals("02:30", DayStart.choices("02:30")[4].first)
        assertEquals("Midnight", DayStart.words(0))
    }

    // ------------------------------------------------------------ Learned setup

    private val today = LocalDate.parse("2027-03-20")

    private fun night(date: String, start: Int, end: Int, path: String = "Gaming") = e(date, date + start, start, end, path)

    @Test fun offersAfterThreeLateNights() {
        val cal = days(
            listOf("2027-03-15", "2027-03-16", "2027-03-17", "2027-03-18"),
            listOf(
                night("2027-03-15", hm(22), hm(24) + hm(1, 30)), // past 01:00
                night("2027-03-17", hm(0, 30), hm(1, 20)), // small hours of the 17th: the night of the 16th
                night("2027-03-18", hm(23), hm(24) + hm(2)),
                night("2027-03-16", hm(9), hm(11), "Work"), // a morning is not late
            ),
        )
        val o = DayStart.evidence(cal, TimeShared.DEFAULT, today) { true }
        assertNotNull(o)
        assertEquals("day-starts:04:00", o!!.id)
        assertEquals("You often track past 01:00. Start your day at 04:00?", o.text)
        assertEquals(3, o.days)
        // Yes writes the setting.
        val (field, s) = o.accept(TimeShared.DEFAULT)!!
        assertEquals("dayStarts" to "04:00", field to s.dayStarts)
    }

    @Test fun noOfferForSleepTwoNightsOrWhenSetOrDeclined() {
        val dates = listOf("2027-03-15", "2027-03-16", "2027-03-17")
        val late = days(dates, dates.map { night(it, hm(23), hm(24) + hm(2)) })
        // Off the clock (sleep) is not tracking late.
        assertNull(DayStart.evidence(late, TimeShared.DEFAULT, today) { false })
        // Two nights are not enough.
        assertNull(DayStart.evidence(late.take(2), TimeShared.DEFAULT, today) { true })
        // Already set, or said no to.
        assertNull(DayStart.evidence(late, TimeShared.DEFAULT.copy(dayStarts = "03:00"), today) { true })
        assertNull(DayStart.evidence(late, TimeShared.DEFAULT.copy(declinedOffers = listOf("day-starts:04:00")), today) { true })
        // Older than two weeks.
        assertNull(DayStart.evidence(late, TimeShared.DEFAULT, LocalDate.parse("2027-04-20")) { true })
        assertNotNull(DayStart.evidence(late, TimeShared.DEFAULT, today) { true })
        assertTrue(SetupOffer("x", "day-starts", "", key = "day-starts", value = "9:00").accept(TimeShared.DEFAULT)!!.second.dayStarts == "09:00")
        assertTrue(PathRow.empty("x").alongside.not())
    }

    @Test fun aNightShiftPastFourIsNoEvidence() {
        val dates = listOf("2027-03-15", "2027-03-16", "2027-03-17", "2027-03-18")
        // 19:00 to 07:00: a 04:00 day start would cut it in two.
        val shift = days(dates, dates.map { night(it, hm(19), hm(24) + hm(7), "Work") })
        assertNull(DayStart.evidence(shift, TimeShared.DEFAULT, today) { true })
        assertEquals(hm(4), DayStart.ENDS_BY)
    }
}
