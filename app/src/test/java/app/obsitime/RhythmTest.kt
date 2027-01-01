package app.obsitime

import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeSettings
import app.obsi.core.time.TimeShared
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.AwakeDays
import app.obsitime.data.BreakNudge
import app.obsitime.data.BreakNudge.Span
import app.obsitime.data.Hm
import app.obsitime.data.MinEntry
import app.obsitime.data.SetupOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

/** Track C: reminder hours per weekday, break reminders, shortest entry, 12/24-hour display. */
class RhythmTest {
    private val all: (DayEntry) -> Boolean = { true }

    // ------------------------------------------------------------ Awake hours per weekday

    @Test fun aFridayThatRunsPastMidnightStaysAwakeIntoSaturday() {
        val s = TimeSettings(awake = "06:30-22:30", awakeDays = mapOf(DayOfWeek.FRIDAY to "08:00-01:00"))
        val fri = LocalDate.of(2027, 1, 8)
        assertEquals(DayOfWeek.FRIDAY, fri.dayOfWeek)
        assertTrue(s.isAwake(fri.atTime(23, 30)))
        assertTrue(s.isAwake(fri.plusDays(1).atTime(0, 30)))
        assertFalse(s.isAwake(fri.plusDays(1).atTime(1, 30)))
        assertFalse(s.isAwake(fri.minusDays(1).atTime(23, 0)))
        assertTrue(s.isAwakeAt("2027-01-08", hm(23, 59)))
    }

    @Test fun theSummaryNamesTheDaysThatDifferInWeekOrder() {
        val s = TimeSettings(weekStart = DayOfWeek.SUNDAY, awakeDays = mapOf(DayOfWeek.FRIDAY to "08:00-01:00", DayOfWeek.SUNDAY to "09:00-22:00"))
        assertEquals("Sun, Fri", AwakeDays.summary(s, Locale.US))
        assertEquals("Off", AwakeDays.summary(TimeSettings(), Locale.US))
        assertEquals(DayOfWeek.SUNDAY, AwakeDays.order(DayOfWeek.SUNDAY).first())
        assertEquals(7, AwakeDays.order(DayOfWeek.MONDAY).toSet().size)
    }

    @Test fun clearingADayGoesBackToUsual() {
        val m = AwakeDays.with(mapOf(DayOfWeek.FRIDAY to "08:00-01:00"), DayOfWeek.FRIDAY, null)
        assertTrue(m.isEmpty())
        assertEquals("07:00-23:00", AwakeDays.with(emptyMap(), DayOfWeek.MONDAY, "07:00-23:00")[DayOfWeek.MONDAY])
    }

    /** Four Fridays tracked until about 01:00 (entries after midnight filed under Saturday). */
    private fun lateFridays(n: Int = AwakeDays.MIN_TRACKED): List<app.obsi.core.time.Day> {
        val out = ArrayList<app.obsi.core.time.Day>()
        var fri = LocalDate.of(2027, 1, 29)
        repeat(n) {
            val f = fri.toString()
            val sat = fri.plusDays(1).toString()
            out += day(f, listOf(e(f, "a$it", hm(20), hm(23, 59), "Games")))
            out += day(sat, listOf(e(sat, "b$it", hm(0), hm(0, 50), "Games")))
            fri = fri.minusDays(7)
        }
        return out
    }

    @Test fun lateFridaysOfferLaterHoursOnFridaysOnly() {
        Hm.h24 = true
        val today = LocalDate.of(2027, 2, 1)
        val o = AwakeDays.evidence(lateFridays(), TimeSettings(), today, all, Locale.US)
        assertNotNull(o)
        o!!
        assertEquals("awake-fri", o.key)
        assertEquals("06:30-01:00", o.value)
        assertEquals("${o.days} Fridays ran to 01:00. Move Friday's hours?", o.text)
        assertTrue(o.text.length < 60)
        // Taken: Friday ends at 01:00 and Saturday is untouched.
        val (field, next) = o.accept(TimeSettings())!!
        assertEquals("awakeDays", field)
        assertEquals("06:30-01:00", next.awakeDays[DayOfWeek.FRIDAY])
        assertNull(next.awakeDays[DayOfWeek.SATURDAY])
        // Already that late by hand, declined, too few nights, or all off the clock: nothing.
        assertNull(AwakeDays.evidence(lateFridays(), next, today, all))
        assertNull(AwakeDays.evidence(lateFridays(), TimeSettings(declinedOffers = listOf("awake-day:fri")), today, all))
        assertNull(AwakeDays.evidence(lateFridays(2), TimeSettings(), today, all))
        assertNull(AwakeDays.evidence(lateFridays(), TimeSettings(), today, { false }))
        // Nights before learn-from do not count.
        assertNull(AwakeDays.evidence(lateFridays(), TimeSettings(learnFrom = LocalDate.of(2027, 1, 20)), today, all))
    }

    // ------------------------------------------------------------ Shortest entry

    @Test fun shortStopsUnderTheSettingAreDropped() {
        assertFalse(MinEntry.drops(1, 1))
        assertFalse(MinEntry.drops(0, 2)) // core's own: already gone
        assertTrue(MinEntry.drops(1, 2))
        assertTrue(MinEntry.drops(4, 5))
        assertFalse(MinEntry.drops(5, 5))
        assertEquals(1, MinEntry.of(TimeSettings(minEntry = 7)))
        assertEquals("Under a minute, not kept", MinEntry.words(1))
        assertEquals("Under 5 min, not kept", MinEntry.words(5))
        assertEquals(hm(9, 4), MinEntry.keptEnd(hm(9), 4))
        assertEquals(hm(9, 1), MinEntry.keptEnd(hm(9), 0))
    }

    @Test fun manyDeletedShortEntriesOfferTwoMinutes() {
        val today = LocalDate.of(2027, 2, 1)
        val gone = listOf("2027-01-25", "2027-01-25", "2027-01-27", "2027-01-30", "2027-01-31")
        val o = MinEntry.evidence(gone, TimeSettings(), today)!!
        assertEquals("min-entry", o.key)
        assertEquals("2", o.value)
        assertTrue(o.text.length < 80)
        assertEquals(2, o.accept(TimeSettings())!!.second.minEntry)
        assertNull(MinEntry.evidence(gone.take(4), TimeSettings(), today))
        assertNull(MinEntry.evidence(List(6) { "2027-01-31" }, TimeSettings(), today)) // one bad day is not a pattern
        assertNull(MinEntry.evidence(gone, TimeSettings(minEntry = 2), today))
        assertNull(MinEntry.evidence(gone, TimeSettings(declinedOffers = listOf("min-entry:2")), today))
        assertNull(MinEntry.evidence(listOf("2026-11-01", "2026-11-02", "2026-11-03", "2026-11-04", "2026-11-05"), TimeSettings(), today))
        assertEquals(MinEntry.KEEP, (1..100).fold(emptyList<String>()) { l, _ -> MinEntry.remember(l, "2027-01-01") }.size)
    }

    // ------------------------------------------------------------ Break reminders

    private val min = 60_000L
    private fun span(a: Int, b: Int, path: String = "Work", off: Boolean = false, alongside: Boolean = false) = Span(a * min, b * min, path, off, alongside)

    @Test fun aStretchRunsBackThroughSwitchesAndStopsAtAGap() {
        val spans = listOf(span(0, 50), span(60, 120, "Email"), span(121, 200, "Math"), span(200, 300, "Reading"))
        // 60 to 300 with no gap of 5 minutes; the 10-minute gap before 60 ends it.
        assertEquals(60 * min, BreakNudge.stretchStart(spans, 300 * min))
        assertNull(BreakNudge.stretchStart(spans, 310 * min)) // nothing runs
    }

    @Test fun offTheClockAndBreakPathsResetAndAlongsideDoesNotCount() {
        assertEquals(100 * min, BreakNudge.stretchStart(listOf(span(0, 100, "Sleep", off = true), span(100, 200)), 200 * min))
        assertEquals(130 * min, BreakNudge.stretchStart(listOf(span(0, 120), span(120, 130, "Break"), span(130, 200)), 200 * min))
        assertNull(BreakNudge.stretchStart(listOf(span(0, 200, "Body/Rest")), 200 * min))
        // A podcast alongside neither fills the 30-minute gap nor ends the stretch.
        assertEquals(0L, BreakNudge.stretchStart(listOf(span(0, 92), span(50, 100, "Podcast", alongside = true), span(90, 200)), 200 * min))
        assertEquals(90 * min, BreakNudge.stretchStart(listOf(span(0, 60), span(55, 95, "Podcast", alongside = true), span(90, 200)), 200 * min))
    }

    @Test fun theLineComesOncePerStretchAndRespectsQuietTimes() {
        val from = 1_000 * min
        val now = from + 125 * min
        assertNull(BreakNudge.block(120, from, now, awake = true, dnd = false, critical = false, shownFor = 0, snooze = 0))
        assertEquals("off", BreakNudge.block(null, from, now, true, false, false, 0, 0))
        assertEquals("early", BreakNudge.block(120, from, from + 100 * min, true, false, false, 0, 0))
        assertEquals("shown", BreakNudge.block(120, from, now, true, false, false, from, 0))
        assertEquals("asleep", BreakNudge.block(120, from, now, false, false, false, 0, 0))
        assertEquals("critical block", BreakNudge.block(120, from, now, true, true, true, 0, 0))
        assertEquals("do not disturb", BreakNudge.block(120, from, now, true, true, false, 0, 0))
        // Snooze 15 holds it, then lets it come back once for the same stretch.
        assertEquals("snoozed", BreakNudge.block(120, from, now, true, false, false, from, now + 5 * min))
        assertNull(BreakNudge.block(120, from, now, true, false, false, from, now - min))
        assertTrue(BreakNudge.retries("do not disturb"))
        assertFalse(BreakNudge.retries("asleep"))
        assertEquals(from + 90 * min, BreakNudge.dueAt(from, 90))
        assertNull(BreakNudge.dueAt(from, null))
    }

    @Test fun breakTakesTheBreakPathWhenThereIsOne() {
        assertEquals("Break", BreakNudge.breakPath(listOf("Work", "Body/Rest", "Break")))
        assertNull(BreakNudge.breakPath(listOf("Work", "Breakfast")))
    }

    @Test fun longStretchesMostDaysOfferABreakReminder() {
        val today = LocalDate.of(2027, 2, 1)
        val days = (1..7).map { back ->
            val d = today.minusDays(back.toLong()).toString()
            day(d, listOf(e(d, "a", hm(9), hm(10), "Work"), e(d, "b", hm(10), hm(11, 30), "Email")))
        }
        val o = BreakNudge.evidence(days, TimeSettings(), today, { false }, { false })!!
        assertEquals("break-after", o.key)
        assertEquals(90, o.accept(TimeSettings())!!.second.breakAfter)
        assertTrue(o.text.length < 60)
        assertNull(BreakNudge.evidence(days, TimeSettings(breakAfter = 60), today, { false }, { false }))
        assertNull(BreakNudge.evidence(days.take(4), TimeSettings(), today, { false }, { false }))
        assertNull(BreakNudge.evidence(days, TimeSettings(declinedOffers = listOf("break-after:90")), today, { false }, { false }))
        assertEquals(150, BreakNudge.longest(days[0], { false }, { false }))
    }

    @Test fun breakAfterRoundTripsThroughTheSettingsFile() {
        val s = TimeShared.readShared("---\nbreak-after: 90\nmin-entry: 5\nawake-fri: 08:00-01:00\n---\n")
        assertEquals(90, s.breakAfter)
        assertEquals(5, s.minEntry)
        assertEquals("08:00-01:00", s.awakeOn(LocalDate.of(2027, 1, 8)))
        assertNull(SetupOffer("x", "x", "", key = "nope", value = "1", days = 1).accept(s))
    }

    // ------------------------------------------------------------ 12/24-hour display

    @Test fun timesFollowThePhonesSetting() {
        assertEquals("14:05", Hm.of(hm(14, 5), true))
        assertEquals("00:30", Hm.of(hm(0, 30), true))
        assertEquals("2:05 PM", Hm.of(hm(14, 5), false, Locale.US))
        assertEquals("12:30 AM", Hm.of(hm(0, 30), false, Locale.US))
        assertEquals("12:00 PM", Hm.of(hm(12), false, Locale.US))
        assertEquals("1:00 AM", Hm.of(25 * 60, false, Locale.US)) // past midnight wraps
        assertEquals("2p", Hm.short(hm(14), false))
        assertEquals("9:30a", Hm.short(hm(9, 30), false))
        assertEquals("14:00", Hm.short(hm(14), true))
        assertEquals("2:00–3:30 PM", Hm.range(hm(14), hm(15, 30), false, Locale.US))
        assertEquals("11:00 AM–1:00 PM", Hm.range(hm(11), hm(13), false, Locale.US))
        assertEquals("14:00–15:30", Hm.range(hm(14), hm(15, 30), true))
        assertEquals("6:30 AM–10:30 PM", Hm.span("06:30-22:30", false, Locale.US))
        assertEquals("nonsense", Hm.span("nonsense", false, Locale.US))
    }

    @Test fun theLateOfferSpeaksTheSameClock() {
        Hm.h24 = false
        try {
            val o = AwakeDays.evidence(lateFridays(), TimeSettings(), LocalDate.of(2027, 2, 1), all, Locale.US)!!
            assertTrue(o.text, o.text.contains(" ran to 1:00 "))
            assertEquals("06:30-01:00", o.value) // the setting stays 24-hour
        } finally { Hm.h24 = true }
    }

    // ------------------------------------------------------------ Many late weekdays: one offer

    /** [weeks] weeks where [late] weekdays run to [until] (minutes past midnight of the next day). */
    private fun lateNights(weeks: Int, late: Set<DayOfWeek>, until: Int): List<app.obsi.core.time.Day> {
        val out = ArrayList<app.obsi.core.time.Day>()
        val end = LocalDate.of(2027, 1, 31)
        for (back in 1..weeks * 7) {
            val d = end.minusDays(back.toLong())
            val ds = d.toString()
            val next = d.plusDays(1).toString()
            if (d.dayOfWeek in late) {
                out += day(ds, listOf(e(ds, "a$back", hm(20), hm(23, 59), "Games")))
                out += day(next, listOf(e(next, "b$back", hm(0), until, "Games")))
            } else out += day(ds, listOf(e(ds, "c$back", hm(18), hm(19), "Games")))
        }
        return out
    }

    @Test fun lateMostNightsIsOneEveryDayOffer() {
        Hm.h24 = true
        val today = LocalDate.of(2027, 2, 1)
        val nights = lateNights(6, DayOfWeek.entries.toSet(), hm(0, 50))
        val o = AwakeDays.evidence(nights, TimeSettings(), today, all, Locale.US)!!
        assertEquals("awake-day:all", o.id)
        assertEquals("awake", o.key)
        assertEquals("You track until 00:50 most nights. Remind until 01:30?", o.text)
        assertEquals("06:30-01:30", o.value)
        val (field, next) = o.accept(TimeSettings())!!
        assertEquals("awake" to "06:30-01:30", field to next.awake)
        // Taken (or declined): the weekdays are not offered one by one after it.
        assertNull(AwakeDays.evidence(nights, next, today, all))
        // Three late weekdays stay one weekday offer each.
        val three = AwakeDays.evidence(lateNights(6, setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), hm(0, 50)), TimeSettings(), today, all, Locale.US)!!
        assertTrue(three.key, three.key.startsWith("awake-"))
        assertTrue(AwakeDays.EVERY_DAY_MIN > 3)
    }

    @Test fun afewTrackedFridaysAreNotYetARule() {
        // A rotating shift can look late on 3 of 4 Fridays; a weekday rule waits for MIN_TRACKED of them.
        assertNull(AwakeDays.evidence(lateFridays(AwakeDays.MIN_TRACKED - 1), TimeSettings(), LocalDate.of(2027, 2, 1), all))
    }
}
