package app.obsitime

import app.obsi.core.time.Now
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.NotTracking
import app.obsitime.data.NoticeWords
import app.obsitime.data.Plan
import app.obsitime.data.PlanNotice
import app.obsitime.data.Suggest
import app.obsitime.notify.shared.MemoryPicks
import app.obsitime.notify.shared.NoticeStack
import app.obsitime.notify.shared.Phrase
import app.obsitime.notify.shared.VariedWords
import app.obsitime.notify.shared.Wording
import app.obsitime.notify.shared.Wordsmith
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class NoticeWordsTest {
    private val full = mapOf(
        "task" to "Reading", "from" to "Email", "at" to "14:00", "until" to "15:00", "next" to "Math", "nextAt" to "15:30",
        "so_far" to "1h 10m", "usual" to "50m", "left" to "30m", "target" to "1h", "words" to "at least 1h a day", "streak" to "4",
        "minutes" to "25", "gap" to "40m", "last" to "Email", "untracked" to "2h", "kept" to "1h of 2h", "part" to "evening",
        "why" to "Planned at 14:00", "count" to "2", "list" to "Reading 30m to go, Pushups 5 more", "plannedAt" to "19:00",
        "goalLeft" to "20m", "long" to "2h",
    )

    // ------------------------------------------------------------ The shared picker

    @Test fun neverRepeatsOneOfTheLastFew() {
        val pool = (0 until 10).map { Phrase("Title $it {task}") }
        val smith = Wordsmith(MemoryPicks(), { Wording.VARIED }, Random(7), memory = 4)
        val said = (0 until 200).map { smith.say("k", pool, full)!!.title }
        said.windowed(5).forEach { w -> assertEquals("a repeat within 5: $w", 5, w.toSet().size) }
        assertTrue("uses the whole pool", said.toSet().size == 10)
    }

    @Test fun recentPicksSurviveARestart() {
        val pool = (0 until 3).map { Phrase("P$it") }
        val memory = MemoryPicks()
        val first = Wordsmith(memory, { Wording.VARIED }, Random(1)).say("k", pool, emptyMap())!!.title
        // A new smith over the same memory (the app restarted) holds the last pick back.
        repeat(20) { seed ->
            val m2 = MemoryPicks().apply { save("k", memory.recent("k")) }
            assertFalse(Wordsmith(m2, { Wording.VARIED }, Random(seed)).say("k", pool, emptyMap())!!.title == first)
        }
    }

    @Test fun plainIsTheSameEveryTimeAndRemembersNothing() {
        val memory = MemoryPicks()
        val smith = Wordsmith(memory, { Wording.PLAIN }, Random(3))
        val said = (0 until 20).map { smith.say(NoticeWords.LEFT, NoticeWords.left, full) }
        assertEquals(1, said.toSet().size)
        assertEquals("Still Reading?", said.first()!!.title)
        assertTrue(memory.recent(NoticeWords.LEFT).isEmpty())
    }

    @Test fun onlyPhrasesWhoseValuesAreThereAreUsed() {
        val pool = listOf(Phrase("A {task}"), Phrase("B {task}", "next {next}"))
        repeat(30) { seed ->
            val p = Wordsmith(MemoryPicks(), { Wording.VARIED }, Random(seed)).say("k", pool, mapOf("task" to "Read", "next" to " "))!!
            assertEquals("A Read", p.title)
        }
        assertNull(VariedWords.choose(pool, emptyMap(), emptyList(), plain = false))
    }

    @Test fun withOneFittingPhraseItIsAlwaysThatOne() {
        assertEquals(0, VariedWords.choose(listOf(Phrase("x")), emptyMap(), listOf(0), plain = false))
    }

    @Test fun wordingReadsBackAndDefaultsToVaried() {
        assertEquals(Wording.PLAIN, Wording.of("plain"))
        assertEquals(Wording.VARIED, Wording.of(null))
        assertEquals(Wording.VARIED, Wording.of("loud"))
    }

    @Test fun theSummaryCountsChildrenOfItsGroupOnly() {
        val shown = listOf("g" to false, "g" to true, "g" to false, "other" to false, null to false)
        assertEquals(2, NoticeStack.count(shown, "g"))
    }

    // ------------------------------------------------------------ ObsiTime's pools

    @Test fun everyPoolHasEightOrMoreAndFillsCompletely() {
        for ((kind, pool) in NoticeWords.ALL) {
            assertTrue("$kind has ${pool.size}", pool.size >= 8)
            for (p in pool) {
                val f = VariedWords.fill(p, full)
                assertFalse("$kind: $f", f.title.contains('{') || f.text.contains('{'))
                assertFalse("$kind uses an em dash: $f", (f.title + f.text).contains('—'))
                assertFalse("$kind shouts: $f", (f.title + f.text).contains('!'))
                assertTrue("$kind title too long: ${f.title}", f.title.length <= 48)
            }
        }
    }

    @Test fun thePlainPhraseNeedsOnlyWhatTheKindAlwaysHas() {
        val always = mapOf(
            NoticeWords.PLAN_START to setOf("task", "until"), NoticeWords.PLAN_SWITCH to setOf("task", "from"),
            NoticeWords.PLAN_END to setOf("task", "next", "nextAt"), NoticeWords.PLAN_END_LAST to setOf("task"),
            NoticeWords.USUAL to setOf("task", "why"), NoticeWords.LEFT to setOf("task", "so_far", "usual"),
            NoticeWords.GOAL to setOf("task", "target"), NoticeWords.LIMIT to setOf("task", "target"),
            NoticeWords.FOCUS to setOf("task", "minutes"), NoticeWords.NUDGE to setOf("gap"),
            NoticeWords.NUDGE_PLAN to setOf("task", "gap"), NoticeWords.EVENING to setOf("untracked"),
            NoticeWords.BEHIND to setOf("task", "left", "words"), NoticeWords.BEHIND_MANY to setOf("count", "list"),
            NoticeWords.BREAK to setOf("long", "task"),
        )
        assertEquals(NoticeWords.ALL.keys, always.keys)
        for ((kind, keys) in always) assertTrue(kind, keys.containsAll(VariedWords.needs(NoticeWords.ALL.getValue(kind).first())))
    }

    @Test fun longNamesAreCutSoEveryTitleStaysReadable() {
        val long = "Projects/A really very long client project name for the spring"
        val n = NoticeWords.name(long)
        assertTrue(n.length <= 26)
        assertTrue(n.endsWith("…"))
        assertEquals("Reading", NoticeWords.name("Home/Reading"))
    }

    @Test fun partOfTheDay() {
        assertEquals("morning", NoticeWords.partOf(hm(7)))
        assertEquals("afternoon", NoticeWords.partOf(hm(13)))
        assertEquals("evening", NoticeWords.partOf(hm(20)))
        assertEquals("night", NoticeWords.partOf(hm(23, 30)))
    }

    // ------------------------------------------------------------ Plan-aware words

    private val d = "2026-12-31"
    private fun item(s: Int, e: Int, path: String, done: Boolean = false) = Plan.Item(s, e, path, false, done)

    @Test fun runningLineSaysTheBlockAndWhatIsNext() {
        val plan = listOf(item(hm(13), hm(14), "School/Math"), item(hm(14), hm(15), "Reading"))
        assertEquals("Block until 14:00 · then Reading at 14:00", PlanNotice.runningLine(plan, hm(13, 20), "School/Math"))
        assertEquals("Next: Reading at 14:00", PlanNotice.runningLine(plan, hm(13, 20), "Email"))
        assertEquals("Block until 15:00", PlanNotice.runningLine(plan, hm(14, 10), "Reading"))
        // A block far off says nothing; a ticked one is left out.
        assertNull(PlanNotice.runningLine(listOf(item(hm(18), hm(19), "Gym")), hm(9), "Email"))
        assertNull(PlanNotice.runningLine(listOf(item(hm(13), hm(14), "Gym", done = true)), hm(13), "Gym"))
    }

    @Test fun aBlockEndingWhileItRunsTellsWhatIsNextOrThatItWasTheLast() {
        val plan = listOf(item(hm(13), hm(14), "School"), item(hm(16), hm(17), "Reading"))
        val x = PlanNotice.ended(plan, hm(14), "School/Math")!!
        assertEquals("Reading", x.next!!.path)
        assertNull(PlanNotice.ended(listOf(item(hm(13), hm(14), "School")), hm(14), "School")!!.next)
        // Nothing runs, or something else runs: no end card.
        assertNull(PlanNotice.ended(plan, hm(14), null))
        assertNull(PlanNotice.ended(plan, hm(14), "Email"))
    }

    @Test fun noEndCardWhenTheNextBlockStartsRightAway() {
        // Back to back: the start card of Reading says it all, one notice not two.
        val plan = listOf(item(hm(13), hm(14), "School"), item(hm(14), hm(15), "Reading"))
        assertNull(PlanNotice.ended(plan, hm(14), "School"))
    }

    @Test fun plannedAtForAGoal() {
        val plan = listOf(item(hm(19), hm(20), "Books/Reading"))
        assertEquals("19:00", PlanNotice.plannedAt(plan, "Books", hm(17)))
        assertEquals("now", PlanNotice.plannedAt(plan, "Books", hm(19, 10)))
        assertNull(PlanNotice.plannedAt(plan, "Books", hm(20, 30)))
        assertNull(PlanNotice.plannedAt(plan, "Gym", hm(17)))
    }

    @Test fun keptSoFarCountsOnlyThePlanBeforeNow() {
        val today = day(d, listOf(e(d, "a", hm(9), hm(9, 30), "Math")), Now(d, hm(12)))
        val plan = listOf(item(hm(9), hm(10), "Math"), item(hm(15), hm(16), "Reading"))
        assertEquals("30m of 1h", PlanNotice.keptSoFar(plan, today, hm(12)))
        assertNull(PlanNotice.keptSoFar(plan, today, hm(9, 10)))
    }

    // ------------------------------------------------------------ Suggestions

    @Test fun aBlockPlannedNowWinsEverywhere() {
        val plan = listOf(item(hm(14), hm(15), "Reading"), item(hm(15), hm(16), "Math"))
        val r = Suggest.rank(plan, hm(14, 5), null, null, goalsOpen = listOf("Gym"), usualNow = listOf("Email"), learned = listOf("Chores", "Email"), recents = listOf("Walk"))
        assertEquals(listOf("Reading", "Math", "Gym", "Email", "Chores", "Walk"), r)
    }

    @Test fun withNoBlockNowTheLearnedPickLeads() {
        val plan = listOf(item(hm(15), hm(16), "Math"))
        val r = Suggest.rank(plan, hm(14, 5), null, null, goalsOpen = listOf("Gym"), usualNow = emptyList(), learned = listOf("Chores", "Email"))
        assertEquals(listOf("Chores", "Math", "Gym", "Email"), r)
        val u = Suggest.rank(plan, hm(14, 5), null, null, usualNow = listOf("Walk"), learned = listOf("Chores"))
        assertEquals("Walk", u.first())
    }

    @Test fun suggestionsNeverOfferWhatRunsOrTwiceTheSame() {
        val plan = listOf(item(hm(14), hm(15), "Reading"))
        val r = Suggest.rank(plan, hm(14), null, "reading", learned = listOf("Email", "email", "Reading"), recents = listOf("Email"))
        assertEquals(listOf("Email"), r)
    }

    @Test fun aGapThePlanCoveredIsOfferedAsThatBlock() {
        val plan = listOf(item(hm(9), hm(10), "Math"), item(hm(10), hm(12), "Reading"))
        assertEquals("Reading", Suggest.gap(plan, hm(9, 30), hm(11), "Email"))
        assertEquals("Email", Suggest.gap(plan, hm(13), hm(14), "Email"))
        assertNull(Suggest.gap(emptyList(), hm(13), hm(14), null))
    }

    // ------------------------------------------------------------ When nothing is tracked

    private fun block(mode: String = NotTracking.NOTICE, running: Boolean = false, ever: Boolean = true, dayOff: Boolean = false,
                      awake: Boolean = true, dnd: Boolean = false, snooze: Long = 0, now: Long = 1_000, step: Int = 0) =
        NotTracking.block(mode, running, ever, dayOff, awake, dnd, false, snooze, now, step)

    @Test fun neverWhileATimerRunsAnywhereNorForANewUser() {
        assertEquals("tracking", block(running = true))
        assertEquals("new", block(ever = false))
        assertNull(block())
    }

    @Test fun respectsDaysOffHoursDndAndNotNow() {
        assertEquals("off", block(mode = NotTracking.OFF))
        assertEquals("day off", block(dayOff = true))
        assertEquals("asleep", block(awake = false))
        assertEquals("do not disturb", block(dnd = true))
        assertEquals("not now", block(snooze = 5_000, now = 1_000))
        assertNull(block(snooze = 5_000, now = 6_000))
        assertEquals("enough", block(step = 3))
    }

    @Test fun stepsDoubleFromTheSetTime() {
        assertEquals(listOf(20, 40, 80), (0..2).map { NotTracking.at(it, 20) })
        assertEquals(listOf(15, 30, 60), (0..2).map { NotTracking.at(it, 15) })
        assertNull(NotTracking.at(3, 20))
        assertEquals(20, NotTracking.at(0, 0))
    }

    @Test fun escalatesOnlyAsFarAsTheModeSays() {
        fun levels(mode: String) = (0..2).map { NotTracking.level(mode, it) }
        val n = NotTracking.Level.NOTICE; val b = NotTracking.Level.BUZZ; val r = NotTracking.Level.RAMP
        assertEquals(listOf(n, n, n), levels(NotTracking.NOTICE))
        assertEquals(listOf(n, b, b), levels(NotTracking.BUZZ))
        assertEquals(listOf(n, b, r), levels(NotTracking.RAMP))
        assertEquals(listOf(null, null, null), levels(NotTracking.OFF))
        assertNotNull(NotTracking.level("garbage", 0))
    }
}
