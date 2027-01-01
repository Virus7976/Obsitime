package app.obsitime

import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeShared
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.GoalNow
import app.obsitime.data.Goals
import app.obsitime.data.Ranges
import app.obsitime.data.SetupOffer
import app.obsitime.data.Streaks
import app.obsitime.data.WakePlan
import app.obsitime.data.WeekRules
import app.obsitime.data.WeekRules.Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.util.Locale

class WeekRulesTest {
    private fun dates(from: String, n: Int) = (0 until n).map { TimeDates.addDays(from, it) }

    // ------------------------------------------------------------ Week start, shared

    @Test fun weekStartComesFromTheSharedKey() {
        val s = TimeShared.readShared("---\nweek-start: sun\n---\n")
        assertEquals(0, WeekRules.of(s).weekStart)
        assertEquals(6, WeekRules.of(TimeShared.readShared("---\nweek-start: sat\n---\n")).weekStart)
        assertEquals(1, WeekRules.of(TimeShared.readShared("---\nrating: faces\n---\n")).weekStart)
        assertEquals(1, WeekRules.jsDay(DayOfWeek.MONDAY))
        assertEquals(0, WeekRules.jsDay(DayOfWeek.SUNDAY))
    }

    @Test fun reviewWeeksFollowTheWeekStart() {
        // Thursday 31 Dec 2026.
        assertEquals("2026-12-28", Ranges.of("week", "2026-12-31", 1).from)
        assertEquals("2026-12-27", Ranges.of("week", "2026-12-31", 0).from)
        assertEquals("2026-12-26", Ranges.of("week", "2026-12-31", 6).from)
        assertEquals("2027-01-01", Ranges.of("week", "2026-12-31", 6).to)
        // A step keeps the week's own start.
        assertEquals("2027-01-02", Ranges.step(Ranges.of("week", "2026-12-31", 6), 1).from)
    }

    @Test fun alarmDaysFollowTheWeekStart() {
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), WakePlan.order(1))
        assertEquals(listOf(7, 1, 2, 3, 4, 5, 6), WakePlan.order(0))
        assertEquals(listOf(6, 7, 1, 2, 3, 4, 5), WakePlan.order(6))
        assertEquals(WakePlan.order(true), WakePlan.order(1))
        assertEquals(WakePlan.order(false), WakePlan.order(0))
    }

    // ------------------------------------------------------------ Days off pause streaks and goals

    @Test fun aRangeCountsEveryDayInIt() {
        val r = Rules(1, listOf("2026-12-25", "2027-01-02..2027-01-05"))
        assertTrue(r.isOff("2026-12-25"))
        assertTrue(r.isOff("2027-01-02"))
        assertTrue(r.isOff("2027-01-04"))
        assertTrue(r.isOff("2027-01-05"))
        assertFalse(r.isOff("2027-01-06"))
        assertFalse(r.isOff("2026-12-26"))
        assertFalse(r.isOff("garbage"))
    }

    @Test fun aDayOffNeitherAddsNorBreaksADailyRun() {
        val g = Goals.parse("1h day")!!
        // Mon 21 to Thu 24 Dec: 1h each day but Wed 23, which is a day off.
        val ds = dates("2026-12-21", 4)
        val h = days(ds, ds.filter { it != "2026-12-23" }.map { e(it, it, hm(9), hm(10), "Read") })
        assertEquals(1, Streaks.of(g, "Read", h, "2026-12-24", off = { false }))
        assertEquals(3, Streaks.of(g, "Read", h, "2026-12-24", off = Rules(1, listOf("2026-12-23"))::isOff))
        // A range pauses every day in it.
        assertEquals(2, Streaks.of(g, "Read", h, "2026-12-24", off = Rules(1, listOf("2026-12-22..2026-12-23"))::isOff))
    }

    @Test fun aDailyGoalDoesNotShowOnADayOff() {
        val g = Goals.parse("1h day")!!
        val d = days(listOf("2026-12-23"), emptyList()).first()
        assertNull(GoalNow.progress(g, "Read", d, null, Rules(1, listOf("2026-12-23"))))
        assertEquals(0 to 60, GoalNow.progress(g, "Read", d, null, Rules(1, emptyList())))
    }

    @Test fun aWeekWithDaysOffAsksForLess() {
        val g = Goals.parse("7h week")!!
        assertEquals(420, WeekRules.weekTarget(g, "2026-12-21") { false })
        assertEquals(300, WeekRules.weekTarget(g, "2026-12-21", Rules(1, listOf("2026-12-26..2026-12-27"))::isOff))
        assertNull(WeekRules.weekTarget(g, "2026-12-21", Rules(1, listOf("2026-12-21..2026-12-27"))::isOff))
        // A limit stays as it is.
        val limit = Goals.parse("under 7h week")!!
        assertEquals(420, WeekRules.weekTarget(limit, "2026-12-21", Rules(1, listOf("2026-12-26"))::isOff))
    }

    @Test fun aWeekStreakSkipsAWholeWeekOff() {
        val g = Goals.parse("2h week")!!
        // Two Monday weeks with 2h each, a whole week off between them, and this week reached.
        val ds = dates("2026-11-30", 31)
        val entries = listOf("2026-11-30", "2026-12-07", "2026-12-21", "2026-12-28").map { e(it, it, hm(8), hm(10), "Read") }
        val h = days(ds, entries)
        val off = Rules(1, listOf("2026-12-14..2026-12-20"))
        assertEquals(4, Streaks.of(g, "Read", h, "2026-12-30", 1, off::isOff))
        assertEquals(2, Streaks.of(g, "Read", h, "2026-12-30", 1) { false })
    }

    @Test fun hitsLeaveDaysOffOut() {
        val g = Goals.parse("1h day")!!
        val ds = dates("2026-12-21", 5)
        val h = days(ds, ds.take(3).map { e(it, it, hm(9), hm(10), "Read") })
        assertEquals("Hit 3 of 5 days", Goals.hits(g, "Read", h, "2026-12-26", 1) { false }?.words)
        assertEquals("Hit 3 of 3 days", Goals.hits(g, "Read", h, "2026-12-26", 1, Rules(1, listOf("2026-12-24..2026-12-25"))::isOff)?.words)
    }

    // ------------------------------------------------------------ Ranges

    @Test fun addRangeWritesOneRangeAndSwallowsWhatIsInside() {
        assertEquals(listOf("2027-01-02..2027-01-05"), WeekRules.addRange(emptyList(), "2027-01-02", "2027-01-05"))
        assertEquals(listOf("2026-12-25", "2027-01-02..2027-01-05"), WeekRules.addRange(listOf("2026-12-25", "2027-01-03"), "2027-01-05", "2027-01-02"))
        // Touching ranges join.
        assertEquals(listOf("2027-01-01..2027-01-09"), WeekRules.addRange(listOf("2027-01-01..2027-01-03", "2027-01-08..2027-01-09"), "2027-01-04", "2027-01-07"))
        assertEquals(listOf("2027-01-02"), WeekRules.addRange(emptyList(), "2027-01-02", "2027-01-02"))
        assertEquals(listOf("x"), WeekRules.addRange(listOf("x"), "bad", "2027-01-02"))
    }

    @Test fun turningOneDayBackOnSplitsTheRange() {
        val r = WeekRules.addRange(emptyList(), "2027-01-02", "2027-01-09")
        assertEquals(listOf("2027-01-02..2027-01-04", "2027-01-06..2027-01-09"), TimeShared.setDayOff(r, "2027-01-05", false))
        assertEquals(listOf("2027-01-03..2027-01-09"), TimeShared.setDayOff(r, "2027-01-02", false))
    }

    @Test fun startSaysHowLongTheDaysOffRun() {
        val r = Rules(1, listOf("2026-12-31..2027-01-03"))
        assertEquals("2027-01-03", WeekRules.offUntil("2026-12-31", r))
        assertEquals("Off until Sun", WeekRules.offWords("2026-12-31", r, Locale.ENGLISH))
        assertEquals("No reminders today", WeekRules.offWords("2027-01-03", r, Locale.ENGLISH))
        assertNull(WeekRules.offWords("2027-01-04", r, Locale.ENGLISH))
        // Touching entries read as one run; far off says the date.
        val far = Rules(1, listOf("2026-12-31", "2027-01-01..2027-01-20"))
        assertEquals("Off until 20 Jan", WeekRules.offWords("2026-12-31", far, Locale.ENGLISH))
    }

    // ------------------------------------------------------------ Learned setup: days off in a row

    @Test fun threeDaysOffInARowOfferTheRestOfTheWeek() {
        // Tue 29, Wed 30, Thu 31 Dec off, one at a time; Monday weeks end on Sunday 3 Jan.
        val r = Rules(1, listOf("2026-12-29", "2026-12-30", "2026-12-31"))
        val o = WeekRules.evidence("2026-12-31", r, locale = Locale.ENGLISH)
        assertNotNull(o)
        assertEquals("You marked 3 days off in a row. Mark until Sunday?", o!!.text)
        assertEquals("2027-01-03", o.target)
        assertEquals(SetupOffer.DAYS_OFF, o.kind)
        assertTrue(o.text.length < 60)
        // Sunday weeks end on Saturday.
        assertEquals("2027-01-02", WeekRules.evidence("2026-12-31", r.copy(weekStart = 0))?.target)
    }

    @Test fun noDaysOffOfferWithoutEvidence() {
        // Two in a row only.
        assertNull(WeekRules.evidence("2026-12-31", Rules(1, listOf("2026-12-30", "2026-12-31"))))
        // Already a range set by hand.
        assertNull(WeekRules.evidence("2026-12-31", Rules(1, listOf("2026-12-29..2027-01-03"))))
        // The rest of the week is off already.
        assertNull(WeekRules.evidence("2026-12-31", Rules(1, listOf("2026-12-29", "2026-12-30", "2026-12-31", "2027-01-01..2027-01-03"))))
        // The last day of the week: nothing left to mark.
        assertNull(WeekRules.evidence("2027-01-03", Rules(1, listOf("2027-01-01", "2027-01-02", "2027-01-03"))))
        // Declined: never again.
        assertNull(WeekRules.evidence("2026-12-31", Rules(1, listOf("2026-12-29", "2026-12-30", "2026-12-31")), declined = { it == "days-off:2027-01-03" }))
    }
}

class WeekStartMoveTest {
    @Test fun aSundayPhoneWritesWeekStartSunOnce() {
        assertEquals(DayOfWeek.SUNDAY, WeekRules.moveFrom(planWeekMonday = false, moved = false, shared = DayOfWeek.MONDAY))
        // Once only.
        assertNull(WeekRules.moveFrom(false, moved = true, shared = DayOfWeek.MONDAY))
        // A Monday phone has nothing to move.
        assertNull(WeekRules.moveFrom(true, false, DayOfWeek.MONDAY))
        // Hours set it already: kept.
        assertNull(WeekRules.moveFrom(false, false, DayOfWeek.SATURDAY))
    }

    @Test fun anOldPhoneSettingsFileStillReads() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val p = json.decodeFromString(app.obsitime.data.PhoneSettings.serializer(), "{\"planWeekMonday\":false}")
        assertFalse(p.planWeekMonday)
        assertFalse(p.weekStartMoved)
        assertEquals("", p.offerId)
    }
}
