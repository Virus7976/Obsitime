package app.obsitime

import app.obsi.core.time.Now
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.CalEvent
import app.obsitime.data.CalFill
import app.obsitime.data.CalendarFill
import app.obsitime.data.WallClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

class CalendarFillTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val d = "2026-12-22"
    private fun ms(date: String, m: Int) = WallClock.msOf(date, m, utc)
    private fun ev(title: String, from: Int, to: Int, date: String = d, id: Long = title.hashCode().toLong(), allDay: Boolean = false) =
        CalEvent(id, title, ms(date, from), ms(date, to), allDay)

    @Test fun fillsOnlyTimeNothingCovers() {
        // 9:00 to 12:00 meeting; Work was tracked 10:00 to 11:00. Two fills round it, never on top.
        val day = day(d, listOf(e(d, "w", hm(10), hm(11), "Work"), e(d, "x", hm(13), hm(14), "Lunch")))
        val plan = CalendarFill.plan(listOf(ev("Standup", hm(9), hm(12))), listOf(day), utc)
        assertEquals(listOf(hm(9) to hm(10), hm(11) to hm(12)), plan.map { it.start to it.end })
        assertTrue(plan.all { it.title == "Standup" && it.path == null })
    }

    @Test fun twoEventsAtOnceFillOneAfterTheOther() {
        val day = day(d, emptyList())
        val plan = CalendarFill.plan(listOf(ev("Long", hm(9), hm(11)), ev("Overlap", hm(10), hm(12))), listOf(day), utc)
        assertEquals(listOf("Long" to (hm(9) to hm(11)), "Overlap" to (hm(11) to hm(12))), plan.map { it.title to (it.start to it.end) })
    }

    @Test fun allDayEventsSliversAndTheFutureAreLeftOut() {
        val day = day(d, listOf(e(d, "a", hm(9), hm(10), "Work"), e(d, "b", hm(10, 3), hm(11), "Work")))
        val plan = CalendarFill.plan(
            listOf(ev("Holiday", 0, hm(24), allDay = true), ev("Gap", hm(9, 30), hm(10, 30)), ev("Later", hm(15), hm(17))),
            listOf(day), utc, nowDate = d, nowMinute = hm(16),
        )
        // The 3 minutes between the two Work entries are too short; Later stops at now.
        assertEquals(listOf("Later" to (hm(15) to hm(16))), plan.map { it.title to (it.start to it.end) })
    }

    @Test fun anEventOverMidnightIsTwoPieces() {
        val next = "2026-12-23"
        val list = days(listOf(d, next), emptyList())
        val party = CalEvent(1, "Party", ms(d, hm(22)), ms(next, hm(1)))
        val plan = CalendarFill.plan(listOf(party), list, utc)
        assertEquals(listOf(Triple(d, hm(22), hm(24)), Triple(next, 0, hm(1))), plan.map { Triple(it.date, it.start, it.end) })
    }

    @Test fun aNightSpillingInIsCovered() {
        val prev = "2026-12-21"
        val list = days(listOf(prev, d), listOf(e(prev, "s", hm(23), hm(24 + 7), "Sleep")))
        val plan = CalendarFill.plan(listOf(ev("Early call", hm(6), hm(8))), list.filter { it.date == d }, utc)
        assertEquals(listOf(hm(7) to hm(8)), plan.map { it.start to it.end })
    }

    @Test fun aRunningEntryCoversUntilNow() {
        val day = day(d, listOf(e(d, "r", hm(9), null, "Work")), Now(d, hm(11)))
        val plan = CalendarFill.plan(listOf(ev("Call", hm(10), hm(12))), listOf(day), utc, nowDate = d, nowMinute = hm(12))
        assertEquals(listOf(hm(11) to hm(12)), plan.map { it.start to it.end })
    }

    @Test fun rememberedPathsWinThenGuesses() {
        val day = day(d, emptyList())
        val known = listOf("School/Math", "Work/Meetings", "Art")
        val plan = CalendarFill.plan(
            listOf(ev("Math class", hm(9), hm(10)), ev("1:1 with Sam", hm(11), hm(12)), ev("Team sync", hm(13), hm(14))),
            listOf(day), utc, paths = mapOf("team sync" to "Work/Meetings"), known = known,
        )
        assertEquals(listOf("School/Math", null, "Work/Meetings"), plan.map { it.path })
    }

    @Test fun guessesNeedARealWord() {
        val known = listOf("Art", "Meetings", "Deep Work")
        assertEquals("Meetings", CalendarFill.guessPath("meetings", known))
        // Short names never match inside words: "Art" is not in "Party" or "start".
        assertNull(CalendarFill.guessPath("Party start", known))
        assertEquals("Art", CalendarFill.guessPath("art", known))
        assertEquals("Deep Work", CalendarFill.guessPath("Morning deep work block", known))
    }

    @Test fun forGapClipsToTheGap() {
        val day = day(d, emptyList())
        val got = CalendarFill.forGap(listOf(ev("Meeting", hm(9), hm(12))), day, hm(10), hm(11), utc)
        assertEquals(listOf(hm(10) to hm(11)), got.map { it.start to it.end })
    }

    @Test fun titlesAreRememberedLoosely() {
        assertEquals("team sync", CalendarFill.titleKey("  Team   Sync "))
    }

    @Test fun aStaleFillIsFittedToTheDayAsItIsNow() {
        // Planned 9:00 to 12:00 from an empty day; since then Work ran 10:00 to 10:30 and a timer started at 11:00.
        val f = CalFill(d, hm(9), hm(12), "Meeting", 1L, "Work")
        val now = day(d, listOf(e(d, "w", hm(10), hm(10, 30), "Work"), e(d, "r", hm(11), null, "Study")), Now(d, hm(11, 20)))
        val fit = CalendarFill.fit(f, now, Now(d, hm(11)))
        assertEquals(listOf(hm(9) to hm(10), hm(10, 30) to hm(11)), fit.map { it.start to it.end })
        assertTrue(fit.all { it.end <= hm(11) })
    }

    @Test fun nothingIsFilledAfterATimerThatStartedEarlier() {
        val f = CalFill(d, hm(9), hm(10), "Meeting", 1L, "Work")
        assertTrue(CalendarFill.fit(f, day(d, emptyList()), Now("2026-12-21", hm(23))).isEmpty())
        assertEquals(1, CalendarFill.fit(f, day(d, emptyList()), null).size)
        // A sliver left before the running start is dropped.
        assertTrue(CalendarFill.fit(f, day(d, emptyList()), Now(d, hm(9, 3))).isEmpty())
    }
}
