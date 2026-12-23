package app.obsitime

import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.LogFilter
import org.junit.Assert.assertEquals
import org.junit.Test

/** Filters typed into the log's search, and the forgiving word match. */
class LogSearchTest {
    private val d1 = "2026-12-18"
    private val d2 = "2026-12-19"
    private val days = listOf(
        day(d1, listOf(
            e(d1, "a", hm(9), hm(10), "School/Math", rating = 5, note = "Worksheet #focus"),
            e(d1, "b", hm(12), hm(13), "Eat", note = "Lunch at the Café with Liam"),
        )),
        day(d2, listOf(
            e(d2, "c", hm(9), hm(11), "School/Science", rating = 1, note = "#focused lab"),
            e(d2, "d", hm(23), 1440 + hm(1), "Body/Sleep", rating = 3),
        )),
    )
    private fun ids(q: String) = LogFilter(query = q).apply(days).flatMap { (_, l) -> l.map { it.id } }

    @Test fun pathAndTagFilters() {
        assertEquals(listOf("a", "c"), ids("path:school"))
        assertEquals(listOf("b", "d"), ids("-path:school"))
        assertEquals(listOf("a", "c"), ids("tag:foc"))
    }

    @Test fun ratingStates() {
        assertEquals(listOf("a"), ids("is:good"))
        assertEquals(listOf("c"), ids("is:bad"))
        assertEquals(listOf("b"), ids("is:unrated"))
        assertEquals(listOf("a", "c", "d"), ids("is:rated"))
    }

    @Test fun lengthAndDates() {
        assertEquals(listOf("c", "d"), ids(">1h"))
        assertEquals(listOf("a", "b"), ids("<=1h"))
        assertEquals(listOf("c", "d"), ids("after:2026-12-19"))
        assertEquals(listOf("a", "b"), ids("before:2026-12-19"))
    }

    @Test fun filtersAndWordsTogether() {
        assertEquals(listOf("a"), ids("school is:good"))
        assertEquals(listOf("c"), ids("school -worksheet"))
        assertEquals(listOf("b"), ids("has:notes -#focus -lab"))
    }

    @Test fun accentsAndSmallSlipsAreForgiven() {
        assertEquals(listOf("b"), ids("cafe"))
        assertEquals(listOf("a"), ids("worksheat"))
        // Short words must be as typed.
        assertEquals(emptyList<String>(), ids("mash"))
    }
}
