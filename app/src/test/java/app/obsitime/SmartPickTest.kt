package app.obsitime

import app.obsi.core.time.Entry
import app.obsi.core.time.PathRow
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.SmartPick
import app.obsitime.data.UsualSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartPickTest {
    private val dates = listOf("2026-12-14", "2026-12-15", "2026-12-16", "2026-12-17", "2026-12-18", "2026-12-21", "2026-12-22")

    /** School 9 to 12 each day, then the path given for that day five minutes later. */
    private fun schoolThen(after: List<String?>): List<app.obsi.core.time.Day> {
        val list = ArrayList<Entry>()
        dates.zip(after).forEach { (d, a) ->
            list += e(d, "s$d", hm(9), hm(12), "School")
            if (a != null) list += e(d, "a$d", hm(12, 5), hm(12, 45), a)
        }
        return days(dates.take(after.size), list)
    }

    @Test fun offersWhatUsuallyComesAfter() {
        assertEquals("Lunch", SmartPick.follower(schoolThen(listOf("Lunch", "Lunch", "Gym", "Lunch")), "School"))
    }

    @Test fun needsThreeTimesBeforeItGuesses() {
        assertNull(SmartPick.follower(schoolThen(listOf("Lunch", "Lunch")), "School"))
    }

    @Test fun needsHalfOfTheTimesSomethingFollowed() {
        // Lunch 3, Gym 3, Reading 1: neither is half of 7.
        assertNull(SmartPick.follower(schoolThen(listOf("Lunch", "Gym", "Lunch", "Gym", "Lunch", "Gym", "Reading")), "School"))
        // Gym 4 of 7 is.
        assertEquals("Gym", SmartPick.follower(schoolThen(listOf("Lunch", "Gym", "Lunch", "Gym", "Lunch", "Gym", "Gym")), "School"))
    }

    @Test fun aLateStartOrTheSamePathDoesNotCount() {
        val d = "2026-12-14"
        val list = listOf(
            e(d, "1", hm(9), hm(10), "School"), e(d, "2", hm(10, 5), hm(11), "School"),
            e(d, "3", hm(11), hm(12), "Reading"), e(d, "4", hm(13), hm(14), "School"),
        )
        // School then School (a break), Reading from the second School only; a start an hour later is not "after".
        assertNull(SmartPick.follower(listOf(day(d, list)), "School"))
    }

    @Test fun neverOffersAnArchivedPath() {
        val rows = mapOf("lunch" to PathRow("Lunch", archived = true))
        assertNull(SmartPick.follower(schoolThen(listOf("Lunch", "Lunch", "Lunch")), "School", rows))
    }

    @Test fun usualNowNeedsToBeNearItsTime() {
        val slots = listOf(UsualSlot("Reading", hm(19, 30), 4, 5), UsualSlot("School", hm(9), 5, 5))
        assertEquals("School", SmartPick.usualNow(slots, hm(9, 10), null))
        assertEquals("Reading", SmartPick.usualNow(slots, hm(19, 10), null))
        assertNull(SmartPick.usualNow(slots, hm(14), null))
    }

    @Test fun usualNowSkipsWhatRunsOrWasStartedAlready() {
        val slots = listOf(UsualSlot("School", hm(9), 5, 5))
        assertNull(SmartPick.usualNow(slots, hm(9), null, running = "school"))
        val today = day("2026-12-23", listOf(e("2026-12-23", "x", hm(8, 50), hm(8, 55), "School")))
        assertNull(SmartPick.usualNow(slots, hm(9, 5), today))
    }

    @Test fun usualNowPicksTheSurerSlot() {
        val slots = listOf(UsualSlot("Walk", hm(9), 3, 5), UsualSlot("School", hm(9, 10), 5, 5))
        assertEquals("School", SmartPick.usualNow(slots, hm(9, 5), null))
    }
}
