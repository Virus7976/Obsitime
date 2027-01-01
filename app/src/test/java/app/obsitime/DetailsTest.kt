package app.obsitime

import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Details
import app.obsitime.data.Details.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailsTest {
    private val shared = """
        ---
        rating: faces
        ask: over-10-min
        tags: [hours-settings]
        ---
        | Path | Colour | Goal | Keywords | Old names |
        | ---- | ------ | ---- | -------- | --------- |
        | School/Math | #ff0000 | 1h/day | algebra | |
        | Reading | | | book | Books |
    """.trimIndent() + "\n"

    // ------------------------------------------------------------ The setting

    @Test fun modeDefaultsToTheEveningReview() {
        assertEquals(Mode.EVENING, Details.mode(null))
        assertEquals(Mode.EVENING, Details.mode(shared))
        assertEquals(Mode.EVENING, Details.mode("---\nask-details: banana\n---\n"))
    }

    @Test fun modeReadsAndWritesTheSharedKeyOnly() {
        val off = Details.withMode(shared, Mode.OFF)
        assertEquals(Mode.OFF, Details.mode(off))
        assertEquals(Mode.STOP, Details.mode(Details.withMode(off, Mode.STOP)))
        // Every other line is as it was.
        assertEquals(shared.lines().filterNot { it.startsWith("ask-details") }, off.lines().filterNot { it.startsWith("ask-details") })
    }

    @Test fun modeKeepsCrlfNotes() {
        val crlf = shared.replace("\n", "\r\n")
        val out = Details.withMode(crlf, Mode.STOP)
        assertTrue(out.contains("ask-details: stop\r\n"))
        assertFalse(out.replace("\r\n", "").contains("\n"))
    }

    @Test fun askColumnIsAddedForOnePathAndKeepsTheOtherCells() {
        val on = Details.withAsk(shared, "reading", true)
        assertEquals(setOf("reading"), Details.askPaths(on))
        assertTrue(on.contains("| Path | Colour | Goal | Keywords | Old names | Ask |"))
        assertTrue(on.lines().any { it.startsWith("| School/Math | #ff0000 | 1h/day | algebra |") && Details.cells(it).size == 6 })
        assertTrue(on.contains("| Reading |  |  | book | Books | yes |"))
        // Off again: the cell empties, the column stays (other paths may use it).
        val off = Details.withAsk(on, "Reading", false)
        assertEquals(emptySet<String>(), Details.askPaths(off))
    }

    @Test fun askForAPathWithNoRowAddsOne() {
        val on = Details.withAsk(shared, "Gym", true)
        assertEquals(setOf("gym"), Details.askPaths(on))
        assertTrue(on.contains("| Gym |  |  |  |  | yes |"))
    }

    @Test fun askOffWithNoColumnChangesNothing() {
        assertEquals(shared, Details.withAsk(shared, "Reading", false))
        assertEquals("no table", Details.withAsk("no table", "Reading", false))
    }

    @Test fun askOnANoteWithNoTableMakesOne() {
        val out = Details.withAsk("---\nrating: faces\n---\n", "Reading", true)
        assertEquals(setOf("reading"), Details.askPaths(out))
    }

    @Test fun askReadsYesLoosely() {
        val t = "| Path | Ask |\n| --- | --- |\n| A | Yes |\n| B | x |\n| C | no |\n| D | |\n"
        assertEquals(setOf("a", "b"), Details.askPaths(t))
    }

    // ------------------------------------------------------------ When to ask

    @Test fun askAtStopFollowsTheModeAndThePath() {
        assertTrue(Details.askAtStop(Mode.STOP, pathAsks = false, offClock = false, note = "", minutes = 30))
        assertFalse(Details.askAtStop(Mode.EVENING, false, false, "", 30))
        assertFalse(Details.askAtStop(Mode.OFF, false, false, "", 30))
        // A path marked Ask asks whatever the mode.
        assertTrue(Details.askAtStop(Mode.OFF, true, false, "", 30))
        assertTrue(Details.askAtStop(Mode.EVENING, true, false, "", 30))
    }

    @Test fun neverAsksTwiceOffTheClockOrForAMisTap() {
        assertFalse(Details.askAtStop(Mode.STOP, true, false, "ch 3 #algebra", 30))
        assertFalse(Details.askAtStop(Mode.STOP, true, offClock = true, note = "", minutes = 480))
        assertFalse(Details.askAtStop(Mode.STOP, true, false, "", 1))
    }

    @Test fun reviewListsUntaggedEntriesLongestFirstAtMostFive() {
        val d = "2026-12-31"
        val list = listOf(
            e(d, "a", hm(8), hm(9), "School/Math"),                 // 60, no note
            e(d, "b", hm(9), hm(9, 3), "School/Math"),              // 3 min: too short
            e(d, "c", hm(10), hm(12), "Reading"),                   // 120
            e(d, "d", hm(12), hm(13), "Gym", note = "legs"),        // has a note
            e(d, "e", hm(13), hm(13, 30), "Chores"),                // 30
            e(d, "f", hm(14), hm(14, 20), "Email"),                 // 20
            e(d, "g", hm(15), hm(15, 10), "Walk"),                  // 10
            e(d, "h", hm(16), hm(16, 15), "Tidy"),                  // 15
            e(d, "i", hm(17), hm(17, 45), "Sleep"),                 // off the clock
            e(d, "j", hm(18), null, "Cook"),                        // running
        )
        val day = day(d, list)
        val got = Details.missing(day, offClock = { it == "Sleep" })
        assertEquals(listOf("c", "a", "e", "f", "h"), got.map { it.id })
        // Skipped once in the review: not offered again.
        assertEquals(listOf("c", "e", "f", "h", "g"), Details.missing(day, { it == "Sleep" }, setOf(Details.keyOf(d, "a"))).map { it.id })
        assertTrue(Details.missing(null).isEmpty())
    }

    @Test fun keepRecentDropsOldSkips() {
        assertEquals(listOf("2026-12-31|a", "2026-12-30|b"), Details.keepRecent(listOf("2026-12-31|a", "2026-12-30|b", "2026-12-01|c", "2026-12-31|a"), "2026-12-31", "2026-12-30"))
    }

    // ------------------------------------------------------------ Learning tags

    @Test fun usualTagNeedsAHabit() {
        val d1 = "2026-12-29"; val d2 = "2026-12-30"; val d3 = "2026-12-31"
        val tagged = days(listOf(d1, d2, d3), listOf(
            e(d1, "a", hm(8), hm(9), "School/Math", note = "#algebra"),
            e(d2, "b", hm(8), hm(9), "School/Math", note = "worksheet #algebra"),
            e(d3, "c", hm(8), hm(9), "School/Math", note = "#geometry"),
            e(d3, "d", hm(10), hm(11), "School/Math"),
            e(d3, "e", hm(12), hm(13), "Gym"),
            e(d2, "f", hm(12), hm(13), "Gym"),
            e(d1, "g", hm(12), hm(13), "Gym", note = "#legs"),
        ))
        assertEquals("algebra", Details.usualTag(tagged, "school/math"))
        // Gym is tagged once in three: not a habit, so nothing is pushed.
        assertNull(Details.usualTag(tagged, "Gym"))
        assertNull(Details.usualTag(tagged, "Nothing"))
    }

    @Test fun tagTotalsCountThePathAndItsChildren() {
        val d = "2026-12-31"
        val got = Details.tagTotals(listOf(day(d, listOf(
            e(d, "a", hm(8), hm(9, 40), "School/Math", note = "#algebra"),
            e(d, "b", hm(10), hm(11), "School/Math/Exam", note = "#algebra #test"),
            e(d, "c", hm(12), hm(13), "Schoolwork", note = "#algebra"),
        ))), "School")
        assertEquals(listOf("algebra" to 160, "test" to 60), got)
    }

    @Test fun recentNotesAreTheWordsNewestFirst() {
        val d = "2026-12-31"
        val got = Details.recentNotes(listOf(day(d, listOf(
            e(d, "a", hm(8), hm(9), "Reading", note = "Dune #book"),
            e(d, "b", hm(10), hm(11), "Reading", note = "Hyperion"),
            e(d, "c", hm(12), hm(13), "Reading", note = "#book"),
            e(d, "d", hm(14), hm(15), "Reading", note = "dune"),
        ))), "reading")
        assertEquals(listOf("dune", "Hyperion"), got)
    }

    // ------------------------------------------------------------ Typing

    @Test fun replyMergesWordsAndTagsOnce() {
        assertEquals("ch 3 #algebra", Details.mergeReply("", "ch 3 #algebra"))
        assertEquals("#algebra ch 3", Details.mergeReply("#algebra", "ch 3 #Algebra"))
        assertEquals("worksheet #algebra", Details.mergeReply("worksheet", "#algebra"))
        assertEquals("worksheet", Details.mergeReply("worksheet", "  \n "))
        assertEquals("a b #x #y", Details.mergeReply("a", "b\n#x #y"))
    }

    @Test fun tagAtFindsTheTagBeingTyped() {
        assertEquals(0 to "alg", Details.tagAt("#alg", 4))
        assertNull(Details.tagAt("worksheet#", 10))
        assertEquals(10 to "ge", Details.tagAt("worksheet #ge", 13))
        assertNull(Details.tagAt("worksheet", 9))
        assertNull(Details.tagAt("C#", 2))
        assertNull(Details.tagAt("#alg more", 9))
        // In the middle of a word: left alone.
        assertNull(Details.tagAt("#algebra", 3))
        assertEquals(0 to "", Details.tagAt("#", 1))
    }

    @Test fun completeReplacesThePartialTag() {
        assertEquals("worksheet #algebra " to 19, Details.complete("worksheet #alg", 10, 14, "algebra"))
        assertEquals("#algebra done" to 9, Details.complete("#al done", 0, 3, "#algebra"))
    }

    @Test fun matchTagsIsFuzzy() {
        val offered = listOf("algebra", "geometry", "with-josiah", "deep-work")
        assertEquals(listOf("algebra"), Details.matchTags("alg", offered))
        assertEquals("geometry", Details.matchTags("gmt", offered).first())
        assertEquals("with-josiah", Details.matchTags("wj", offered).first())
        assertEquals(offered.take(2), Details.matchTags("", offered, 2))
    }

    @Test fun noticeChoicesAreHashTagsAtMostFive() {
        assertEquals(listOf("#algebra", "#test"), app.obsitime.system.DetailsNotice.choices(listOf("algebra", "#Algebra", " ", "#test")))
        assertEquals(5, app.obsitime.system.DetailsNotice.choices((1..9).map { "t$it" }).size)
    }
}
