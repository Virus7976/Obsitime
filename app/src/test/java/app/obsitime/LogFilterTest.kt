package app.obsitime

import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Faces
import app.obsitime.data.LogFilter
import app.obsitime.data.Ranges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogFilterTest {
    private val d1 = "2026-12-18"
    private val d2 = "2026-12-19"
    private val days = listOf(
        day(d1, listOf(
            e(d1, "a", hm(9), hm(10), "School/Math", rating = 5, note = "Worksheet #focus"),
            e(d1, "b", hm(12), hm(13), "Eat", note = "Lunch with Liam"),
        )),
        day(d2, listOf(
            e(d2, "c", hm(9), hm(11), "School/Science", rating = 1, note = "#focused lab"),
            e(d2, "d", hm(23), 1440 + hm(1), "Body/Sleep", rating = 3),
        )),
    )
    private fun ids(f: LogFilter) = f.apply(days).flatMap { (_, l) -> l.map { it.id } }

    @Test fun emptyFilterShowsEverything() {
        assertTrue(LogFilter().isEmpty)
        assertEquals(listOf("a", "b", "c", "d"), ids(LogFilter()))
    }

    @Test fun aPathFilterTakesWhatIsUnderIt() {
        assertEquals(listOf("a", "c"), ids(LogFilter(path = "school")))
        assertEquals(listOf("a"), ids(LogFilter(path = "School/Math")))
    }

    @Test fun aTagFilterIsTheWholeTag() {
        assertEquals(listOf("a"), ids(LogFilter(tag = "focus")))
    }

    @Test fun aHashWordMatchesTagStarts() {
        assertEquals(listOf("a", "c"), ids(LogFilter(query = "#foc")))
        assertEquals(listOf("c"), ids(LogFilter(query = "#focused")))
    }

    @Test fun wordsMatchPathNoteAndRatingAllAtOnce() {
        assertEquals(listOf("b"), ids(LogFilter(query = "liam")))
        assertEquals(listOf("a"), ids(LogFilter(query = "math worksheet")))
        assertEquals(listOf("a"), ids(LogFilter(query = "good")))
        assertEquals(emptyList<String>(), ids(LogFilter(query = "math lunch")))
    }

    @Test fun facesGroupRatings() {
        assertEquals(Faces.UNRATED, Faces.of(null))
        assertEquals(Faces.BAD, Faces.of(2))
        assertEquals(Faces.OK, Faces.of(3))
        assertEquals(Faces.GOOD, Faces.of(4))
        assertEquals(listOf("b"), ids(LogFilter(face = Faces.UNRATED)))
        assertEquals(listOf("c"), ids(LogFilter(face = Faces.BAD)))
    }

    @Test fun aRangeKeepsItsDaysOnly() {
        assertEquals(listOf("c", "d"), ids(LogFilter(range = Ranges.custom(d2, d2))))
    }

    @Test fun anHourFilterFindsEntriesOverMidnightToo() {
        // Sleep 23:00 to 01:00 covers hour 0 on the next day's clock.
        assertEquals(listOf("d"), ids(LogFilter(hour = 0)))
        assertEquals(listOf("a", "c"), ids(LogFilter(hour = 9)))
        assertEquals(listOf("c"), ids(LogFilter(hour = 10)))
    }

    @Test fun daysWithNothingLeftAreDropped() {
        assertEquals(listOf(d2), LogFilter(path = "body").apply(days).map { it.first.date })
    }

    @Test fun chipsAreTellableFromWords() {
        assertFalse(LogFilter(query = "x").hasChips)
        assertTrue(LogFilter(tag = "x").hasChips)
    }
}
