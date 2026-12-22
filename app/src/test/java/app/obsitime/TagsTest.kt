package app.obsitime

import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.data.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagsTest {
    @Test fun readsTagsInOrderOnceEach() {
        assertEquals(listOf("focus", "with-josiah"), Tags.inNote("Worksheet #focus done #with-josiah #Focus"))
        assertEquals(listOf("a/b"), Tags.inNote("#a/b"))
    }

    @Test fun aHashInsideAWordIsNotATag() {
        assertEquals(emptyList<String>(), Tags.inNote("issue#12 and C# code"))
        assertEquals(emptyList<String>(), Tags.inNote("# heading-like"))
    }

    @Test fun addPutsTheTagAtTheEndOnce() {
        assertEquals("Worksheet #focus", Tags.add("Worksheet", "focus"))
        assertEquals("#focus", Tags.add("", "#focus"))
        assertEquals("Worksheet #focus", Tags.add("Worksheet #focus", "Focus"))
        assertEquals("Worksheet", Tags.add("Worksheet", "  "))
    }

    @Test fun cleanMakesAnyTextATag() {
        assertEquals("Deep-work", Tags.clean("#Deep work"))
        assertEquals("focus", Tags.clean("##focus!"))
        assertEquals("", Tags.clean("#"))
    }

    @Test fun removeTakesEveryCopyOutAndTidiesSpaces() {
        assertEquals("Worksheet done", Tags.remove("Worksheet #focus done #FOCUS", "focus"))
        assertEquals("Worksheet #focused", Tags.remove("Worksheet #focus #focused", "focus"))
        assertEquals("", Tags.remove("#focus", "focus"))
    }

    @Test fun removeLeavesOtherTextAlone() {
        assertEquals("Ate lunch #food", Tags.remove("Ate lunch #food", "focus"))
    }

    @Test fun toggleAddsThenRemoves() {
        val on = Tags.toggle("Read", "focus")
        assertTrue(Tags.has(on, "focus"))
        assertFalse(Tags.has(Tags.toggle(on, "focus"), "focus"))
    }

    @Test fun wordsDropTheTags() {
        assertEquals("Worksheet done", Tags.words("Worksheet #focus done"))
    }

    @Test fun recentIsMostUsedFirstThenLatestWithTheLatestSpelling() {
        val d1 = day("2026-12-18", listOf(e("2026-12-18", "a", 60, 90, "School", note = "#focus"), e("2026-12-18", "b", 100, 120, "Eat", note = "#food")))
        val d2 = day("2026-12-19", listOf(e("2026-12-19", "c", 60, 90, "School", note = "#Focus #home"), e("2026-12-19", "d", 100, 120, "Eat", note = "#home")))
        // focus and home are used twice each; home was used last that day, so it comes first. food once.
        assertEquals(listOf("home", "Focus", "food"), Tags.recent(listOf(d1, d2)))
    }

    @Test fun suggestsKnownTagsTheWordsName() {
        val known = listOf("focus", "deep-work", "School/math", "ab")
        assertEquals(listOf("focus", "deep-work"), Tags.suggestIn("Some deep work, good focus.", known))
        // Already tagged, a part of another word, or too short to trust: not suggested.
        assertEquals(emptyList<String>(), Tags.suggestIn("#focus refocused ab", known))
        assertEquals(listOf("School/math"), Tags.suggestIn("Math homework", known))
        assertEquals(emptyList<String>(), Tags.suggestIn("", known))
    }

    @Test fun pathTagsComeFirstThenRecent() {
        val d1 = day("2026-12-18", listOf(
            e("2026-12-18", "a", 60, 90, "Daily Tasks", note = "#guitar"),
            e("2026-12-18", "b", 100, 120, "School", note = "#Math #physics"),
            e("2026-12-18", "c", 130, 150, "School", note = "#Math"),
        ))
        val d2 = day("2026-12-19", listOf(e("2026-12-19", "d", 60, 90, "daily tasks", note = "#guitar #eating")))
        // Matched by path key: case does not matter. guitar twice, eating once.
        assertEquals(listOf("guitar", "eating"), Tags.forPath(listOf(d1, d2), "Daily Tasks"))
        assertEquals(listOf("Math", "physics"), Tags.forPath(listOf(d1, d2), "School"))
        assertEquals(emptyList<String>(), Tags.forPath(listOf(d1, d2), "Sleep"))
        // Offered: the path's own first, then the rest of the recent ones, each once.
        assertEquals(listOf("guitar", "eating", "Math", "physics"), Tags.offered(listOf("guitar", "eating"), listOf("Math", "GUITAR", "physics")))
    }
}
