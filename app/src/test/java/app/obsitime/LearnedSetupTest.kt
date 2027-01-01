package app.obsitime

import app.obsi.core.time.TimeOffClock
import app.obsi.core.time.Day
import app.obsi.core.time.Entry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeSettings
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.DayTemplates
import app.obsitime.data.Details
import app.obsitime.data.FreshStart
import app.obsitime.data.Goals
import app.obsitime.data.LearnedMemory
import app.obsitime.data.LearnedSetup
import app.obsitime.data.LearnedSetup.Today
import app.obsitime.data.OffClock
import app.obsitime.data.OfferLog
import app.obsitime.data.PhoneBackup
import app.obsitime.data.PhoneSettings
import app.obsitime.data.SetupOffer
import app.obsitime.data.evidence
import app.obsitime.data.everyStopEvidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

/** The offer engine's rules one at a time, and the new evidence functions. The year-long replay is [LearnedSetupSimTest]. */
class LearnedSetupTest {
    private val d0 = "2027-03-01"
    private fun day(n: Int) = TimeDates.addDays(d0, n)
    private fun offer(id: String, kind: String = id.substringBefore(':'), days: Int = 6, path: String = "") =
        SetupOffer(id, kind, "Reading ran overnight $days times. Leave it out of totals?", path = path, days = days)
    private fun t(n: Int, tracked: Int = 20, low: Boolean = false, shift: Double? = null, learnFrom: String = "") =
        Today(day(n), tracked, firstUse = day(-30), learnFrom = learnFrom, lowDay = low, shift = shift)
    private val none: (String) -> Boolean = { false }

    @Test fun quietUntilSevenDaysAndTenTrackedDays() {
        val c = listOf(offer("goal:a"))
        assertNull(LearnedSetup.pick(LearnedMemory(), c, Today(day(0), 20, firstUse = day(-3)), none).offer)
        assertNull(LearnedSetup.pick(LearnedMemory(), c, Today(day(0), 9, firstUse = day(-30)), none).offer)
        assertNotNull(LearnedSetup.pick(LearnedMemory(), c, Today(day(0), 10, firstUse = day(-7)), none).offer)
        // Setup tips Off: nothing, and nothing remembered.
        val off = LearnedSetup.pick(LearnedMemory(), c, t(0).copy(tipsOn = false), none)
        assertNull(off.offer)
        assertTrue(off.memory.log.isEmpty())
    }

    @Test fun oneADayAndTheSameOneStaysUntilAnswered() {
        val c = listOf(offer("goal:a"), offer("ask:b", days = 9))
        val p = LearnedSetup.pick(LearnedMemory(), c, t(0), none)
        assertEquals("ask:b", p.offer?.id) // stronger evidence first
        assertEquals("ask:b", LearnedSetup.pick(p.memory, c, t(0), none).offer?.id)
        // Next day: still the same one (it waits for an answer), shown on a second day.
        val p2 = LearnedSetup.pick(p.memory, c, t(1), none)
        assertEquals("ask:b", p2.offer?.id)
        assertEquals(2, p2.memory.log.single().shows)
        // A low day hides it.
        assertNull(LearnedSetup.pick(p.memory, c, t(1, low = true), none).offer)
    }

    @Test fun unansweredForThreeDaysIsANoAndComesBackOnlyWithMoreEvidence() {
        val c = listOf(offer("goal:a", days = 6))
        var m = LearnedSetup.pick(LearnedMemory(), c, t(0), none).memory
        m = LearnedSetup.settle(m, day(3))
        assertEquals(LearnedSetup.UNANSWERED, m.log.single().answer)
        // Back-off after that No: 1 day; then the same evidence is not enough.
        assertNull(LearnedSetup.pick(m, c, t(10), none).offer)
        // 50% more evidence: it may come back, once.
        val back = LearnedSetup.pick(m, listOf(offer("goal:a", days = 9)), t(10), none)
        assertEquals("goal:a", back.offer?.id)
        val m2 = LearnedSetup.settle(back.memory, day(13))
        assertNull(LearnedSetup.pick(m2, listOf(offer("goal:a", days = 30)), t(40), none).offer)
    }

    @Test fun backOffGrowsWithEachNoAndShrinksAfterTwoYes() {
        fun log(vararg a: String) = a.mapIndexed { i, x -> OfferLog("k:$i", "k$i", first = day(i), answer = x, answered = day(i)) }
        assertEquals(1, LearnedSetup.level(log(LearnedSetup.NO)))
        assertEquals(3, LearnedSetup.level(log(LearnedSetup.NO, LearnedSetup.NO, LearnedSetup.UNANSWERED)))
        assertEquals(2, LearnedSetup.level(log(LearnedSetup.NO, LearnedSetup.NO, LearnedSetup.UNANSWERED, LearnedSetup.YES, LearnedSetup.YES)))
        assertEquals(5, LearnedSetup.level(log(*Array(9) { LearnedSetup.NO })))
        // After a No on day 0 the next offer waits a day (level 1).
        val m = LearnedMemory(log = log(LearnedSetup.NO))
        assertFalse(LearnedSetup.roomToday(m.log, m.log, day(0)))
        assertTrue(LearnedSetup.roomToday(m.log, m.log, day(1)))
    }

    @Test fun capsHoldOverSevenThirtyAndAYear() {
        fun shown(vararg at: Int) = at.map { OfferLog("x:$it", "x$it", first = day(it), answer = LearnedSetup.YES, answered = day(it)) }
        assertFalse(LearnedSetup.roomToday(shown(0, 3), shown(0, 3), day(5))) // 2 in 7 days
        assertTrue(LearnedSetup.roomToday(shown(0, 3), shown(0, 3), day(10)))
        assertFalse(LearnedSetup.roomToday(shown(0, 10, 20), shown(0, 10, 20), day(25))) // 3 in 30
        val year = shown(*IntArray(12) { it * 30 })
        assertFalse(LearnedSetup.roomToday(year, year, day(350)))
        // A Fresh start never buys more: the caps read the whole log even when back-off reads from learn-from.
        assertFalse(LearnedSetup.roomToday(shown(0, 3), emptyList(), day(5)))
    }

    @Test fun twoNoOnAKindMuteItAndANoQuietsTheSamePath() {
        val no = { id: String, kind: String, g: String, at: Int -> OfferLog(id, kind, g, day(at), answer = LearnedSetup.NO, answered = day(at)) }
        val m = LearnedMemory(log = listOf(no("goal:a", "goal", "path:a", 0), no("goal:b", "goal", "path:b", 20)))
        assertTrue(LearnedSetup.kindMuted(m.log, "goal", day(60)))
        assertFalse(LearnedSetup.kindMuted(m.log, "goal", day(20 + LearnedSetup.KIND_MUTE_DAYS)))
        assertFalse(LearnedSetup.allowed(offer("goal:c"), m, m.log, day(60), none))
        // A No on Reading's goal quiets other Reading offers for a while.
        val r = LearnedMemory(log = listOf(no("goal:reading", "goal", "path:reading", 0)))
        assertFalse(LearnedSetup.allowed(offer("ask:reading", path = "Reading"), r, r.log, day(30), none))
        assertTrue(LearnedSetup.allowed(offer("ask:reading", path = "Reading"), r, r.log, day(LearnedSetup.GROUP_MUTE_DAYS), none))
        // Declined in declined-offers (here or in Hours), the id or its whole kind: never.
        assertFalse(LearnedSetup.allowed(offer("ask:x"), LearnedMemory(), emptyList(), day(0)) { it == "ask" })
    }

    @Test fun setThenRemovedIsAStrongNoAndAnOldAnswerNeverRepeats() {
        val c = listOf(offer("goal:a"))
        var m = LearnedSetup.pick(LearnedMemory(), c, t(0), none).memory
        m = LearnedSetup.answer(m, "goal:a", LearnedSetup.YES, day(0))
        // Weeks later the goal was taken away by hand, so the evidence offers it again: a strong No, declined.
        val p = LearnedSetup.pick(m, c, t(40), none)
        assertNull(p.offer)
        assertEquals(listOf("goal:a"), p.decline)
        assertEquals(LearnedSetup.REMOVED, p.memory.log.single().answer)
        assertTrue(LearnedSetup.kindMuted(p.memory.log, "goal", day(41)))
        // Reworded or recased, it is the same offer (core offerId).
        val n = LearnedSetup.answer(LearnedSetup.pick(LearnedMemory(), listOf(offer("ask:Read ing")), t(0), none).memory, "ask:read-ing", LearnedSetup.NO, day(0))
        assertFalse(LearnedSetup.allowed(offer("ASK:read ing"), n, n.log, day(99), none))
    }

    @Test fun fourNoInARowRestsEverything() {
        val log = (0 until 4).map { OfferLog("k:$it", "k$it", "g$it", day(it * 40), answer = LearnedSetup.NO, answered = day(it * 40)) }
        assertFalse(LearnedSetup.roomToday(log, log, day(200)))
        assertTrue(LearnedSetup.roomToday(log, log, day(120 + LearnedSetup.NO_STREAK_REST_DAYS)))
    }

    @Test fun aLifeChangePausesThenFreshStartComesFirst() {
        val c = listOf(offer("goal:a"))
        val seen = LearnedSetup.pick(LearnedMemory(), c, t(0, shift = 0.6), none)
        assertNull(seen.offer)
        assertEquals(day(LearnedSetup.LIFE_PAUSE_DAYS), seen.memory.pauseUntil)
        assertNull(LearnedSetup.pick(seen.memory, c, t(5), none).offer)
        val after = LearnedSetup.pick(seen.memory, c, t(LearnedSetup.LIFE_PAUSE_DAYS), none, Locale.US)
        assertEquals(SetupOffer.FRESH_START, after.offer?.kind)
        assertEquals("Your days changed a lot since Feb 22. Learn from then on?", after.offer?.text)
        assertEquals("2027-02-22", after.offer?.accept(TimeSettings())?.second?.learnFrom?.toString())
        // The same change is not seen twice.
        assertNull(LearnedSetup.pick(after.memory, c, t(LearnedSetup.LIFE_PAUSE_DAYS + 1, shift = 0.7), none).memory.pauseUntil.takeIf { it > day(20) })
    }

    @Test fun theWordingRule() {
        assertTrue(LearnedSetup.wordsOk("Sleep ran overnight 6 times. Leave it out of totals?"))
        assertFalse(LearnedSetup.wordsOk("We noticed you sleep a lot. Leave it out?"))
        assertFalse(LearnedSetup.wordsOk("Smart tip: sleep is off the clock!"))
        assertFalse(LearnedSetup.wordsOk("x".repeat(58) + "??"  + "x"))
        assertNotNull(LearnedSetup.fit("Body/Extraordinarily long path name") { "$it ran overnight 6 times. Leave it out of totals?" })
    }

    // ------------------------------------------------------------ Evidence

    private val today = LocalDate.of(2027, 3, 29)
    private fun build(n: Int, each: (String, Int) -> List<Entry>): List<Day> {
        val dates = (n downTo 1).map { today.minusDays(it.toLong()).toString() }
        return TimeFixtures.days(dates, dates.flatMap { d -> each(d, dates.indexOf(d)) })
    }

    @Test fun offTheClockNeedsFiveNightsAndSkipsSleepAndImports() {
        val bed = build(14) { d, i -> listOf(e(d, "b$i", hm(23), hm(31), "Bed")) }
        val o = OffClock.evidence(bed, TimeOffClock.Clock(), TimeSettings(), today)!!
        assertEquals("off-the-clock:bed", o.id)
        assertEquals("Bed ran overnight 14 times. Leave it out of totals?", o.text)
        assertNull(OffClock.evidence(bed, TimeOffClock.Clock(mapOf("bed" to false)), TimeSettings(), today))
        assertNull(OffClock.evidence(build(4) { d, i -> listOf(e(d, "b$i", hm(23), hm(31), "Bed")) }, TimeOffClock.Clock(), TimeSettings(), today))
        val imported = build(14) { d, i -> listOf(e(d, "b$i", hm(23), hm(31), "Bed", device = "import")) }
        assertNull(OffClock.evidence(imported, TimeOffClock.Clock(), TimeSettings(), today))
        // A night shift beside tracked Sleep is not sleep.
        val shift = build(14) { d, i -> listOf(e(d, "s$i", hm(8), hm(15), "Sleep"), e(d, "w$i", hm(19), hm(31), "Work")) }
        assertNull(OffClock.evidence(shift, TimeOffClock.Clock(), TimeSettings(), today))
        // Fresh start: only nights from learn-from on.
        assertNull(OffClock.evidence(bed, TimeOffClock.Clock(), TimeSettings(learnFrom = today.minusDays(3)), today))
    }

    @Test fun alwaysAskWhenMostEntriesHaveNotes() {
        val days = build(10) { d, i -> listOf(e(d, "r$i", hm(21), hm(21, 30), "Reading", note = if (i % 5 == 0) "" else "ch $i")) }
        val o = Details.evidence(days, TimeSettings(), emptyMap(), { false }, today)!!
        assertEquals("8 of 10 Reading entries had notes. Always ask?", o.text)
        assertNull(Details.evidence(days, TimeSettings(), mapOf("reading" to PathRow("Reading", ask = true)), { false }, today))
        assertNull(Details.evidence(days, TimeSettings(askDetails = "stop"), emptyMap(), { false }, today))
    }

    @Test fun askWhenYouStopWhenMostEntriesAcrossPathsHaveNotes() {
        val paths = listOf("Reading", "School/Math", "Work")
        val days = build(10) { d, i -> paths.mapIndexed { k, p -> e(d, "$k-$i", hm(9 + k * 2), hm(10 + k * 2), p, note = if ((i + k) % 5 == 0) "" else "did $i") } }
        val o = Details.everyStopEvidence(days, TimeSettings(), { false }, today)!!
        assertEquals("ask-details:stop", o.id)
        assertEquals("24 of 30 entries had notes. Ask when you stop?", o.text)
        assertTrue(LearnedSetup.wordsOk(o.text))
        // Yes sets Ask for details to When it stops, and nothing else.
        assertEquals("askDetails" to TimeSettings(askDetails = "stop"), o.accept(TimeSettings()))
        // Already asked at the stop, or never asked by choice: no offer.
        assertNull(Details.everyStopEvidence(days, TimeSettings(askDetails = "stop"), { false }, today))
        assertNull(Details.everyStopEvidence(days, TimeSettings(askDetails = "off"), { false }, today))
        // Declined (here or in Hours): never again.
        assertNull(Details.everyStopEvidence(days, TimeSettings(declinedOffers = listOf("ask-details:stop")), { false }, today))
        // Notes on one path only: that path's own "Always ask?" is the offer, not this one.
        val one = build(30) { d, i -> listOf(e(d, "r$i", hm(21), hm(22), "Reading", note = "ch $i")) }
        assertNull(Details.everyStopEvidence(one, TimeSettings(), { false }, today))
        // Mostly bare entries: no offer.
        val bare = build(10) { d, i -> paths.mapIndexed { k, p -> e(d, "$k-$i", hm(9 + k * 2), hm(10 + k * 2), p, note = if (k == 0) "x" else "") } }
        assertNull(Details.everyStopEvidence(bare, TimeSettings(), { false }, today))
        // Off the clock entries do not count.
        assertNull(Details.everyStopEvidence(days, TimeSettings(), { p -> p != "Reading" }, today))
    }

    @Test fun aWeeklyGoalFromFourDaysAWeekForTwoWeeks() {
        val days = build(14) { d, i -> if (i % 7 < 5) listOf(e(d, "g$i", hm(7), hm(8), "Gym")) else emptyList() }
        val o = Goals.evidence(days, TimeSettings(), emptyMap(), { false }, today)!!
        assertEquals("goal:gym", o.id)
        assertEquals("Gym: 10 of the last 14 days. Aim for 5h a week?", o.text)
        assertEquals("≥ 5h week", o.value)
        assertNull(Goals.evidence(days, TimeSettings(), mapOf("gym" to PathRow("Gym", goal = "≥ 1h day")), { false }, today))
        val thin = build(14) { d, i -> if (i % 7 < 3) listOf(e(d, "g$i", hm(7), hm(8), "Gym")) else emptyList() }
        assertNull(Goals.evidence(thin, TimeSettings(), emptyMap(), { false }, today))
    }

    @Test fun aTemplateFromAlikeWeekdays() {
        val days = build(42) { d, i ->
            if (LocalDate.parse(d).dayOfWeek.value == 1) listOf(e(d, "a$i", hm(9), hm(12), "Work"), e(d, "b$i", hm(13), hm(17), "Work"), e(d, "c$i", hm(18), hm(19), "Gym"))
            else listOf(e(d, "x$i", hm(10), hm(11), "Walk"))
        }
        val o = DayTemplates.evidence(days, emptyList(), TimeSettings(), { false }, today, Locale.US)!!
        assertEquals("template:mon", o.id)
        assertEquals("6 of the last 6 Mondays looked alike. Save a template?", o.text)
        assertEquals(listOf("Work" to (hm(9) to hm(12)), "Work" to (hm(13) to hm(17)), "Gym" to (hm(18) to hm(19))), o.plan.map { it.path to (it.start to it.end) })
        assertNull(DayTemplates.evidence(days, listOf(DayTemplates.Template("Work day", o.plan, setOf(java.time.DayOfWeek.MONDAY))), TimeSettings(), { false }, today))
    }

    @Test fun freshStartLearnsFromItsDayAndUndoesForADay() {
        val days = build(10) { d, i -> listOf(e(d, "a$i", hm(9), hm(10), "A")) }
        assertEquals(10, FreshStart.since(days, null).size)
        assertEquals(3, FreshStart.since(days, today.minusDays(3)).size)
        assertTrue(FreshStart.canUndo(1000L, 1000L + FreshStart.UNDO_MS - 1))
        assertFalse(FreshStart.canUndo(1000L, 1000L + FreshStart.UNDO_MS))
        assertFalse(FreshStart.canUndo(0L, 5L))
        assertEquals("Learning from Jan 5", FreshStart.words(LocalDate.of(2027, 1, 5), Locale.US))
        assertEquals("All days", FreshStart.words(null))
    }

    @Test fun offerMemoryTravelsButFreshUndoStaysAndAnOldFileReads() {
        assertTrue("learned" !in PhoneBackup.SKIP)
        assertTrue("setupTips" !in PhoneBackup.SKIP)
        assertTrue("freshAt" in PhoneBackup.SKIP && "freshBefore" in PhoneBackup.SKIP)
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val p = json.decodeFromString(PhoneSettings.serializer(), "{\"offerId\":\"x\"}")
        assertTrue(p.setupTips)
        assertEquals(LearnedMemory(), p.learned)
        // A fresh phone's memory stays default until an offer shows, so the new-phone offer still works.
        assertTrue(PhoneBackup.isDefault(PhoneSettings()))
        assertEquals(LearnedMemory(), LearnedSetup.pick(LearnedMemory(), emptyList(), t(0), none).memory)
    }

    @Test fun everyCandidateKeepsTheWordingRule() {
        val days = build(42) { d, i ->
            listOf(
                e(d, "b$i", hm(23), hm(31), "Bed"), e(d, "r$i", hm(21), hm(21, 30), "Reading", note = "ch $i"),
                e(d, "w$i", hm(9), hm(12), "Work"), e(d, "w2$i", hm(13), hm(17), "Work"),
            )
        }
        val c = LearnedSetup.candidates(LearnedSetup.Sources(today, days, TimeSettings(), locale = Locale.US))
        assertTrue(c.map { it.kind }.toString(), c.map { it.kind }.containsAll(listOf("off-the-clock", "ask", "goal", "template", "break-after")))
        c.forEach { assertTrue(it.text, LearnedSetup.wordsOk(it.text)) }
    }

    // ------------------------------------------------------------ One offer a day between ObsiTime and Hours

    @Test fun anOfferShownElsewhereTodayMeansNoneHere() {
        val today = LocalDate.parse(day(0))
        val hours = TimeSettings(offerShown = today)
        assertTrue(LearnedSetup.shownElsewhere(hours, LearnedMemory(), today))
        assertFalse(LearnedSetup.shownElsewhere(TimeSettings(offerShown = today.minusDays(1)), LearnedMemory(), today))
        val c = listOf(offer("goal:a"))
        assertNull(LearnedSetup.pick(LearnedMemory(), c, t(0).copy(elsewhere = true), none).offer)
        // Shown here first today: the same one stays (offer-shown says today because of this phone).
        val p = LearnedSetup.pick(LearnedMemory(), c, t(0), none)
        assertFalse(LearnedSetup.shownElsewhere(hours, p.memory, today))
    }

    @Test fun aDailyTaskNeedsAHabitOfTheWeeks() {
        // Four on, four off: half the days, never a daily task.
        val shift = build(21) { d, i -> if (i % 8 < 4) listOf(e(d, "w$i", hm(19), hm(23), "Work")) else listOf(e(d, "f$i", hm(12), hm(13), "Family")) }
        assertFalse(LearnedSetup.habitHolds(shift, "Work", today))
        val reading = build(21) { d, i -> listOfNotNull(e(d, "r$i", hm(21), hm(21, 40), "Reading").takeIf { i % 7 != 3 }, e(d, "x$i", hm(9), hm(10), "Work").takeIf { i % 3 == 0 }) }
        assertTrue(LearnedSetup.habitHolds(reading, "Reading", today))
        val src = LearnedSetup.Sources(today, reading, TimeSettings(), locale = Locale.US)
        val o = LearnedSetup.candidates(src).first { it.kind == "daily-task" }
        assertEquals("daily-task:Reading", o.id)
        assertTrue(o.text, o.text.startsWith("Reading on 6 of 7 evenings"))
        // A daily task on it already: no offer; with it, the floor may come on its path.
        val task = app.obsi.core.time.DailyTask("Reading", "Reading", app.obsi.core.time.Repeat.EVERY_DAY)
        val withTask = LearnedSetup.candidates(LearnedSetup.Sources(today, reading, TimeSettings(), locale = Locale.US, tasks = listOf(task)))
        assertTrue(withTask.none { it.kind == "daily-task" })
    }
}
