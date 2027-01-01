package app.obsitime

import app.obsi.core.time.Day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.LastStop
import app.obsitime.data.TasksConfig
import app.obsitime.data.WidgetPicks
import app.obsitime.data.WidgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * Widget suggestions: the Now widget's four buttons and the top of the Tasks list follow your days, not a fixed
 * list. Gym at 07:00 and Reading at 21:00 on most of two weeks, four favourites set once.
 */
class WidgetPicksTest {
    private val favs = listOf("Work", "Cook", "Walk", "Email")
    private val dates = (1..14).map { "2026-12-%02d".format(it) }
    private val today = "2026-12-15"

    /** Gym 07:00-07:45 then Shower at 08:10, Work 09:00-12:00, Reading 21:00-22:00; Gym skipped on two days, Reading on one. */
    private val history: List<Day> = TimeFixtures.days(
        dates,
        dates.flatMapIndexed { i, d ->
            listOfNotNull(
                if (i % 7 != 3) e(d, "g$i", hm(7), hm(7, 45), "Gym") else null,
                if (i % 7 != 3) e(d, "s$i", hm(8, 10), hm(8, 30), "Home/Shower") else null,
                e(d, "w$i", hm(9), hm(12), "Work"),
                if (i != 5) e(d, "r$i", hm(21), hm(22), "Reading") else null,
            )
        },
    )

    private fun learned(minute: Int, after: String? = null) = WidgetPicks.learned(history, today, minute, emptyMap(), null, after)

    @Test fun beforeTheListWasTheSameAtSevenAndAtNine() {
        // What 2.1.2 drew: favourites first on both widgets, whatever the time (the old order, now My pinned paths).
        val recents = listOf("Work", "Reading", "Gym", "Home/Shower")
        val morning = WidgetState.quick(favs, learned(hm(7)), recents, null)
        val evening = WidgetState.quick(favs, learned(hm(21)), recents, null)
        assertEquals(favs, morning)
        assertEquals(morning, evening)
        val tasks = WidgetState.tasks(TasksConfig(), favs, recents, emptyList(), null).map { it.path }
        assertEquals(listOf("Work", "Cook", "Walk", "Email", "Reading", "Gym", "Home/Shower"), tasks)
    }

    @Test fun learnFromMeLeadsWithGymAtSevenAndReadingAtNine() {
        assertEquals("Gym", learned(hm(7)).first())
        assertEquals("Reading", learned(hm(21)).first())
        val quick7 = WidgetState.quick(favs, emptyList(), emptyList(), null, mode = WidgetPicks.LEARN, top = learned(hm(7)))
        val quick21 = WidgetState.quick(favs, emptyList(), emptyList(), null, mode = WidgetPicks.LEARN, top = learned(hm(21)))
        assertEquals("Gym", quick7.first())
        assertEquals("Reading", quick21.first())
        val tasks7 = WidgetState.tasks(TasksConfig(), favs, emptyList(), emptyList(), null, top = learned(hm(7))).map { it.path }
        val tasks21 = WidgetState.tasks(TasksConfig(), favs, emptyList(), emptyList(), null, top = learned(hm(21))).map { it.path }
        assertEquals("Gym", tasks7.first())
        assertEquals("Reading", tasks21.first())
    }

    @Test fun whatUsuallyFollowsWhatYouJustStoppedComesFirst() {
        // 07:47, Gym just stopped: Shower follows it every time, so it leads even over Gym's own hour.
        assertEquals("Home/Shower", learned(hm(7, 47), after = "Gym").first())
    }

    @Test fun theLastStopSteersOnlyForHalfAnHour() {
        val now = 10_000_000L
        assertEquals("Gym", WidgetPicks.after(null, LastStop("d", "1", "Gym", 45, now - 10 * 60_000L), now))
        assertNull(WidgetPicks.after(null, LastStop("d", "1", "Gym", 45, now - 40 * 60_000L), now))
        assertEquals("Work", WidgetPicks.after("Work", LastStop("d", "1", "Gym", 45, now), now))
    }

    @Test fun myPinnedPathsKeepsYourFavouritesFirst() {
        val q = WidgetState.quick(favs, learned(hm(7)), emptyList(), null, mode = WidgetPicks.PINNED, top = learned(hm(7)))
        assertEquals(favs, q)
    }

    @Test fun recentPutsTheLastUsedFirst() {
        val last = WidgetPicks.lastUsed(history, running = "Reading")
        assertEquals(listOf("Work", "Home/Shower", "Gym"), last)
        assertEquals("Work", WidgetState.quick(favs, emptyList(), emptyList(), "Reading", mode = WidgetPicks.RECENT, top = last).first())
    }

    @Test fun favouritesOnlyAreReorderedNotAddedTo() {
        val c = TasksConfig(withRecents = false)
        val rows = WidgetState.tasks(c, favs, emptyList(), emptyList(), null, top = listOf("Gym", "Walk")).map { it.path }
        assertEquals(listOf("Walk", "Work", "Cook", "Email"), rows)
    }

    @Test fun aToZAndYourOwnListKeepTheirOrder() {
        val top = listOf("Gym")
        assertEquals(listOf("Cook", "Email", "Walk", "Work"), WidgetState.tasks(TasksConfig(order = "name"), favs, emptyList(), emptyList(), null, top = top).map { it.path })
        val mine = TasksConfig(pinned = listOf("Email", "Cook"))
        assertEquals(listOf("Email", "Cook", "Gym", "Work", "Walk"), WidgetState.tasks(mine, favs, emptyList(), emptyList(), null, top = top).map { it.path })
    }

    @Test fun redrawsAtTheNextHalfHour() {
        val at = { h: Int, m: Int, s: Int -> LocalDateTime.of(2026, 12, 15, h, m, s).toInstant(ZoneOffset.UTC).toEpochMilli() }
        assertEquals(at(7, 30, 5), WidgetPicks.nextTickMs(at(7, 10, 42), ZoneOffset.UTC))
        assertEquals(at(8, 0, 5), WidgetPicks.nextTickMs(at(7, 30, 0), ZoneOffset.UTC))
        assertEquals(LocalDateTime.of(2026, 12, 16, 0, 0, 5).toInstant(ZoneOffset.UTC).toEpochMilli(), WidgetPicks.nextTickMs(at(23, 59, 59), ZoneOffset.UTC))
    }

    @Test fun anUnknownChoiceIsLearnFromMe() {
        assertEquals(WidgetPicks.LEARN, WidgetPicks.of(""))
        assertEquals(WidgetPicks.LEARN, WidgetPicks.of("favourites"))
        assertEquals(WidgetPicks.PINNED, WidgetPicks.of("pinned"))
    }
}
