package app.obsitime

import app.obsitime.data.LastStop
import app.obsitime.data.TasksConfig
import app.obsitime.data.WidgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStateTest {
    private val favs = listOf("School/Math", "Exercise")
    private val recents = listOf("Eat", "School/Math", "Read", "School/English")
    private val known = listOf("School/Math", "School/English", "School/History", "Eat", "Read", "Exercise")

    private fun paths(c: TasksConfig, running: String? = null, archived: Set<String> = emptySet()) =
        WidgetState.tasks(c, favs, recents, known, running, archived).map { it.path }

    @Test fun favouritesThenRecentsNoDoubles() {
        assertEquals(listOf("School/Math", "Exercise", "Eat", "Read", "School/English"), paths(TasksConfig()))
    }

    @Test fun favouritesOnly() {
        assertEquals(favs, paths(TasksConfig(withRecents = false)))
    }

    @Test fun mostLikelyFirst() {
        assertEquals(listOf("Eat", "School/Math", "Read", "School/English", "Exercise"), paths(TasksConfig(order = "recent")))
        // Favourites only, in the order they were last used; never used ones last.
        assertEquals(listOf("School/Math", "Exercise"), paths(TasksConfig(order = "recent", withRecents = false)))
    }

    @Test fun aToZ() {
        assertEquals(listOf("Eat", "Exercise", "Read", "School/English", "School/Math"), paths(TasksConfig(order = "name")))
    }

    @Test fun folderShowsEveryKnownPathUnderIt() {
        assertEquals(listOf("School/Math", "School/English", "School/History"), paths(TasksConfig(folder = "School")))
        assertEquals(listOf("School/Math"), paths(TasksConfig(folder = "school", withRecents = false)))
    }

    @Test fun archivedPathsAreHidden() {
        assertEquals(listOf("Exercise", "Eat", "Read", "School/English"), paths(TasksConfig(), archived = setOf("school/math")))
    }

    @Test fun rowsKnowWhatRunsAndWhatIsAFavourite() {
        val rows = WidgetState.tasks(TasksConfig(), favs, recents, known, "school/math", emptySet())
        val math = rows.first { it.path == "School/Math" }
        assertTrue(math.running)
        assertTrue(math.favourite)
        assertEquals("Math", math.label)
        assertEquals("School", math.parent)
        assertFalse(rows.first { it.path == "Eat" }.running)
    }

    @Test fun neverMoreThanMaxRows() {
        val many = (1..100).map { "P$it" }
        assertEquals(WidgetState.MAX_ROWS, WidgetState.tasks(TasksConfig(), many, emptyList(), emptyList(), null).size)
    }

    @Test fun oneTaskRunsWhenAChildRuns() {
        assertTrue(WidgetState.oneTask("School", "School/Math").running)
        assertFalse(WidgetState.oneTask("School", "Schoolwork").running)
        assertEquals("Homeworks…", WidgetState.oneTask("School/Homeworkstuff", null).label)
    }

    @Test fun nowWidget() {
        assertNull(WidgetState.now(null, 0).path)
        assertEquals("Start…", WidgetState.now(null, 0).label)
        assertEquals("Eat", WidgetState.now("Eat", 5L).path)
    }

    @Test fun rateRowForTwoMinutesWhenUnrated() {
        val last = LastStop("2026-12-19", "a", "Eat", 30, at = 1_000_000L)
        assertTrue(WidgetState.showRate(last, 1_000_000L))
        assertTrue(WidgetState.showRate(last, 1_000_000L + WidgetState.RATE_MS - 1))
        assertFalse(WidgetState.showRate(last, 1_000_000L + WidgetState.RATE_MS))
        assertFalse(WidgetState.showRate(last, 999_999L))
        assertFalse(WidgetState.showRate(last.copy(rated = 5), 1_000_000L))
        assertFalse(WidgetState.showRate(null, 1_000_000L))
        assertEquals(1_000_000L + WidgetState.RATE_MS, WidgetState.rateEndsAt(last, 1_000_010L))
    }

    /** Rated in the app, the notice or Obsidian: the widget must not ask again. */
    @Test fun rateRowGoneOnceTheEntryHasARating() {
        val last = LastStop("2026-12-19", "a", "Eat", 30, at = 1_000_000L)
        fun day(rating: Int?) = app.obsi.core.time.DayBuild.buildDays(
            listOf("2026-12-19"),
            app.obsi.core.time.BuildInput(listOf(app.obsi.core.time.Entry("a", 600, 630, "Eat", rating, "", date = "2026-12-19"))),
        ).first()
        assertTrue(WidgetState.showRate(last, 1_000_000L, day(null)))
        assertFalse(WidgetState.showRate(last, 1_000_000L, day(5)))
        assertNull(WidgetState.rateEndsAt(last, 1_000_000L, day(3)))
        // Another day's file says nothing about this entry.
        assertTrue(WidgetState.showRate(last.copy(date = "2026-12-18"), 1_000_000L, day(5)))
    }

    @Test fun shortNames() {
        assertEquals("Math", WidgetState.short("Math"))
        assertEquals("0123456789", WidgetState.short("0123456789"))
        assertEquals("012345678…", WidgetState.short("0123456789A"))
    }

    @Test fun requestCodesDoNotCollide() {
        val codes = (0 until 50).flatMap { w -> (0 until 16).map { WidgetState.code(w, it) } }
        assertEquals(codes.size, codes.toSet().size)
    }

    @Test fun yourListComesFirstInYourOrder() {
        val c = TasksConfig(pinned = listOf("Sleep", "School/Math", "Gone"))
        val rows = WidgetState.tasks(c, listOf("Friends"), listOf("Eat", "school/math"), emptyList(), null, setOf("gone")).map { it.path }
        // Your list as you ordered it (archived "Gone" left out), then the others, each path once.
        assertEquals(listOf("Sleep", "School/Math", "Friends", "Eat"), rows)
        val only = WidgetState.tasks(c.copy(withRecents = false), listOf("Friends"), listOf("Eat"), emptyList(), null, setOf("gone")).map { it.path }
        assertEquals(listOf("Sleep", "School/Math"), only)
    }

    @Test fun lastUsedPutsTheNewestFirst() {
        val c = TasksConfig(order = "last")
        val rows = WidgetState.tasks(c, listOf("Friends"), listOf("Eat", "School"), emptyList(), null, lastUsed = listOf("School", "Friends")).map { it.path }
        assertEquals(listOf("School", "Friends", "Eat"), rows)
    }

    @Test fun moveSwapsNeighboursAndStopsAtTheEnds() {
        val l = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), app.obsitime.widget.move(l, 1, -1))
        assertEquals(listOf("a", "c", "b"), app.obsitime.widget.move(l, 1, 1))
        assertEquals(l, app.obsitime.widget.move(l, 0, -1))
        assertEquals(l, app.obsitime.widget.move(l, 2, 1))
    }

    @Test fun oldWidgetSettingsStillRead() {
        val old = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(TasksConfig.serializer(), """{"folder":"","withRecents":true,"order":"name"}""")
        assertEquals(TasksConfig(order = "name"), old)
        assertTrue(old.showStart && old.showStrip && old.showFooter && old.pinned.isEmpty())
    }
}
