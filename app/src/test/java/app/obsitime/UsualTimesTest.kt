package app.obsitime

import app.obsi.core.time.Day
import app.obsi.core.time.Entry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.TimeOfDay
import app.obsitime.data.UsualSlot
import app.obsitime.data.UsualTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsualTimesTest {
    // 2026-12-22 is a Tuesday; the Tuesdays before it.
    private val tuesdays = listOf("2026-11-17", "2026-11-24", "2026-12-01", "2026-12-08", "2026-12-15")

    private fun readingTuesdays(starts: Map<String, Int>): List<Day> {
        val list = ArrayList<Entry>()
        tuesdays.forEach { d ->
            list += e(d, "w$d", hm(9), hm(12), "Work")
            starts[d]?.let { s -> list += e(d, "r$d", s, s + 40, "Reading") }
        }
        return days(tuesdays, list)
    }

    @Test fun learnsAUsualTimeFromMostOfTheSameWeekday() {
        val d = readingTuesdays(mapOf("2026-11-24" to hm(19, 20), "2026-12-01" to hm(19, 40), "2026-12-08" to hm(19, 30), "2026-12-15" to hm(19, 35)))
        val slots = UsualTimes.learn(d, "2026-12-22")
        val r = slots.first { it.path == "Reading" }
        assertEquals(4, r.hits)
        assertEquals(5, r.seen)
        assertTrue(r.minute in hm(19, 20)..hm(19, 40))
        assertFalse(r.pooled)
        // Work at 9:00 on all five is usual too.
        assertEquals(hm(9), slots.first { it.path == "Work" }.minute)
        assertEquals("On 4 of the last 5 Tuesdays, around ${TimeDates.hhmm(r.minute)}", UsualTimes.why(r, "2026-12-22"))
    }

    @Test fun twoTimesIsNotAHabit() {
        val d = readingTuesdays(mapOf("2026-12-08" to hm(19, 30), "2026-12-15" to hm(19, 35)))
        assertTrue(UsualTimes.learn(d, "2026-12-22").none { it.path == "Reading" })
    }

    @Test fun scatteredTimesAreNotUsual() {
        val d = readingTuesdays(mapOf("2026-11-24" to hm(8), "2026-12-01" to hm(13), "2026-12-08" to hm(19, 30), "2026-12-15" to hm(22)))
        assertTrue(UsualTimes.learn(d, "2026-12-22").none { it.path == "Reading" })
    }

    @Test fun turnedOffAndArchivedPathsAreNeverOffered() {
        val d = readingTuesdays(tuesdays.associateWith { hm(19, 30) })
        assertTrue(UsualTimes.learn(d, "2026-12-22", off = setOf("reading")).none { it.path == "Reading" })
        val rows = mapOf("work" to PathRow("Work", archived = true))
        assertTrue(UsualTimes.learn(d, "2026-12-22", rows).none { it.path == "Work" })
    }

    @Test fun onlyPastDaysCount() {
        // Today's own entries (and later ones) never teach today.
        val d = readingTuesdays(emptyMap()) + day("2026-12-22", listOf(e("2026-12-22", "t", hm(19, 30), hm(20), "Reading")))
        assertTrue(UsualTimes.learn(d, "2026-12-22").none { it.path == "Reading" })
    }

    @Test fun aDailyHabitIsLearnedFromTheWeekdayPool() {
        // Run at 7:00 on Mon, Tue, Thu, Fri for three weeks; the Wednesdays have other things. Asked on a Wednesday.
        val dates = TimeDates.dateRange("2026-12-01", "2026-12-22").filter { TimeDates.parseYmd(it)!!.dayOfWeek.value <= 5 }
        val list = dates.flatMap { d ->
            val wd = TimeDates.parseYmd(d)!!.dayOfWeek.value
            listOfNotNull(e(d, "w$d", hm(9), hm(12), "Work"), if (wd != 3) e(d, "r$d", hm(7), hm(7, 30), "Run") else null)
        }
        val slots = UsualTimes.learn(days(dates, list), "2026-12-23")
        val run = slots.first { it.path == "Run" }
        assertTrue(run.pooled)
        assertEquals(hm(7), run.minute)
        assertEquals("Most weekdays, around 07:00", UsualTimes.why(run, "2026-12-23"))
        // Work is usual on Wednesdays themselves: found once, from the weekday, not again from the pool.
        assertEquals(1, slots.count { it.path == "Work" })
        assertFalse(slots.first { it.path == "Work" }.pooled)
    }

    @Test fun aResumeIsOneStartAndTapsDoNotCount() {
        val d = day("2026-12-15", listOf(
            e("2026-12-15", "a", hm(19, 30), hm(19, 50), "Reading"),
            e("2026-12-15", "b", hm(19, 55), hm(20, 30), "Reading"),
            e("2026-12-15", "c", hm(21), hm(21) + 1, "Reading"),
        ))
        assertEquals(listOf(hm(19, 30)), UsualTimes.starts(d)["reading"])
    }

    @Test fun usualTwiceADay() {
        val list = tuesdays.flatMap { d -> listOf(e(d, "m$d", hm(7), hm(7, 30), "Reading"), e(d, "n$d", hm(21, 30), hm(22), "Reading")) }
        val slots = UsualTimes.learn(days(tuesdays, list), "2026-12-22").filter { it.path == "Reading" }
        assertEquals(listOf(hm(7), hm(21, 30)), slots.map { it.minute })
    }

    @Test fun dueOnlyWhenNotDoneNotRunningAndNotAskedAlready() {
        val slot = UsualSlot("Reading", hm(19, 30), 4, 5)
        val empty = day("2026-12-22", emptyList())
        assertNotNull(UsualTimes.due(listOf(slot), hm(19, 31), empty, null, emptySet()))
        // A late alarm still counts, a very late one does not.
        assertNotNull(UsualTimes.due(listOf(slot), hm(19, 55), empty, null, emptySet()))
        assertNull(UsualTimes.due(listOf(slot), hm(20, 30), empty, null, emptySet()))
        assertNull(UsualTimes.due(listOf(slot), hm(19, 31), empty, "Reading", emptySet()))
        assertNull(UsualTimes.due(listOf(slot), hm(19, 31), empty, null, setOf(UsualTimes.askKey(slot))))
        val started = day("2026-12-22", listOf(e("2026-12-22", "x", hm(19, 5), hm(19, 25), "Reading")))
        assertNull(UsualTimes.due(listOf(slot), hm(19, 31), started, null, emptySet()))
        // Something else running does not stop the offer (the caller decides how long it must have run).
        assertNotNull(UsualTimes.due(listOf(slot), hm(19, 31), empty, "Work", emptySet()))
    }

    @Test fun nextAtIsTheNextUnaskedTimeToday() {
        val a = UsualSlot("Run", hm(7), 3, 3)
        val b = UsualSlot("Reading", hm(19, 30), 4, 5)
        assertEquals(hm(7), UsualTimes.nextAt(listOf(a, b), hm(6), emptySet()))
        assertEquals(hm(19, 30), UsualTimes.nextAt(listOf(a, b), hm(7), emptySet()))
        assertNull(UsualTimes.nextAt(listOf(a, b), hm(20), emptySet()))
        assertNull(UsualTimes.nextAt(listOf(b), hm(8), setOf(UsualTimes.askKey(b))))
    }

    @Test fun timesOfDayWrapAtMidnight() {
        assertEquals(20, TimeOfDay.distance(hm(23, 50), hm(0, 10)))
        assertEquals(hm(23, 55), TimeOfDay.median(listOf(hm(23, 50), hm(23, 55), hm(0, 5))))
    }

    @Test fun aHeldBackSlotIsLookedAtAgainWithinItsWindow() {
        val slot = UsualSlot("Read", hm(19), 5, 6)
        // A run that settles at 19:10 is asked then.
        assertEquals(hm(19, 10), UsualTimes.retryAt(slot, hm(19), hm(19, 10)))
        // One that settles after the window closes is asked at its end, the last chance.
        assertEquals(hm(19) + UsualTimes.WINDOW, UsualTimes.retryAt(slot, hm(19), hm(20)))
        // Held back by Do Not Disturb: ten minutes on.
        assertEquals(hm(19, 10), UsualTimes.retryAt(slot, hm(19), null))
        // The window has closed: nothing.
        assertEquals(null, UsualTimes.retryAt(slot, hm(19) + UsualTimes.WINDOW, null))
    }
}
