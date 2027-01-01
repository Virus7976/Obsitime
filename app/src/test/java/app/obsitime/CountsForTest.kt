package app.obsitime

import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.CountsFor
import app.obsitime.data.DayReview
import app.obsitime.data.OfferDay
import app.obsitime.data.OfferDay.Decision
import app.obsitime.data.Plan
import app.obsitime.data.SetupOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CountsForTest {
    private val d = "2026-12-31"
    private fun item(a: Int, b: Int, path: String) = Plan.Item(a, b, path, critical = false, done = false)
    private fun rows(vararg r: PathRow) = r.associateBy { TimePaths.keyOf(it.path) }
    private val cleaningCounts = rows(PathRow("Home/Cleaning", countsFor = listOf("Daily tasks")))

    // A 10:00-11:00 Daily tasks block, filled by 50 min of cleaning.
    private val block = item(hm(10), hm(11), "Daily tasks")
    private val cleaningDay = day(d, listOf(e(d, "a", hm(10), hm(10, 50), "Home/Cleaning")))

    // ------------------------------------------------------------ Plan kept and Review the day

    @Test fun cleaningFillsDailyTasksOnlyWhenItCounts() {
        assertEquals(0, Plan.doneMinutes(block, cleaningDay, emptyMap()))
        assertEquals(50, Plan.doneMinutes(block, cleaningDay, cleaningCounts))
        assertEquals(83, Plan.score(listOf(block), cleaningDay, rows = cleaningCounts).percent)
        // A block under the listed path counts too ("Daily tasks/Morning").
        assertEquals(50, Plan.doneMinutes(item(hm(10), hm(11), "Daily tasks/Morning"), cleaningDay, cleaningCounts))
    }

    @Test fun reviewKeepsTheBlockOnceCleaningCounts() {
        assertEquals(DayReview.Status.MISSED, DayReview.blocks(listOf(block), cleaningDay, null, emptyMap()).single().status)
        assertEquals(DayReview.Status.KEPT, DayReview.blocks(listOf(block), cleaningDay, null, cleaningCounts).single().status)
    }

    @Test fun cleaningInItsOwnBlockIsNotDailyTasksMoved() {
        // Cleaning 9-10 in its own block, Daily tasks 14-15 missed: the cleaning stays in its own block.
        val plan = listOf(item(hm(9), hm(10), "Home/Cleaning"), item(hm(14), hm(15), "Daily tasks"))
        val day = day(d, listOf(e(d, "a", hm(9), hm(10), "Home/Cleaning")))
        val b = DayReview.blocks(plan, day, null, cleaningCounts)
        assertEquals(DayReview.Status.KEPT, b[0].status)
        assertEquals(DayReview.Status.MISSED, b[1].status)
        // Cleaning at another time, outside every block it fills, moves Daily tasks there.
        val later = day(d, listOf(e(d, "a", hm(16), hm(17), "Home/Cleaning")))
        assertEquals(DayReview.Status.MOVED, DayReview.blocks(listOf(item(hm(14), hm(15), "Daily tasks")), later, null, cleaningCounts).single().status)
    }

    @Test fun toggledAddsOnceAndRemoves() {
        val r = PathRow("Cleaning")
        val on = CountsFor.toggled(r, "Daily tasks", true)
        assertEquals(listOf("Daily tasks"), on.countsFor)
        assertEquals(on, CountsFor.toggled(on, "daily TASKS", true))
        assertEquals(emptyList<String>(), CountsFor.toggled(on, "daily tasks", false).countsFor)
        assertEquals(r, CountsFor.toggled(r, " ", true))
    }

    // ------------------------------------------------------------ The offer

    private fun missed(day: app.obsi.core.time.Day, rows: Map<String, PathRow> = emptyMap()) = DayReview.blocks(listOf(block), day, null, rows).single()

    @Test fun aMissedBlockAnotherPathFilledOffersToCountIt() {
        val o = CountsFor.evidence(missed(cleaningDay), cleaningDay, emptyMap())
        assertNotNull(o)
        assertEquals("Cleaning filled Daily tasks. Count it?", o!!.text)
        assertEquals("counts-for:home/cleaning:daily tasks", o.id)
        assertEquals("Home/Cleaning", o.path)
        assertEquals("Daily tasks", o.target)
        assertEquals(SetupOffer.COUNTS_FOR, o.kind)
        assertTrue(o.text.length < 60)
    }

    @Test fun noOfferWithoutEnoughEvidence() {
        // Under half the block.
        val short = day(d, listOf(e(d, "a", hm(10), hm(10, 25), "Home/Cleaning")))
        assertNull(CountsFor.evidence(missed(short), short, emptyMap()))
        // A short block with a few minutes: under the floor.
        val tiny = item(hm(10), hm(10, 20), "Daily tasks")
        val few = day(d, listOf(e(d, "a", hm(10), hm(10, 12), "Home/Cleaning")))
        assertNull(CountsFor.evidence(DayReview.blocks(listOf(tiny), few, null, emptyMap()).single(), few, emptyMap()))
        // Kept once it counts: the evidence is gone.
        assertNull(CountsFor.evidence(missed(cleaningDay, cleaningCounts), cleaningDay, cleaningCounts))
        // Off the clock (a nap in the block) never counts for anything.
        val nap = day(d, listOf(e(d, "a", hm(10), hm(11), "Nap")))
        assertNull(CountsFor.evidence(missed(nap), nap, emptyMap(), offClock = { it == "Nap" }))
        // A parent of the block is too broad.
        val parent = item(hm(10), hm(11), "School/Math")
        val school = day(d, listOf(e(d, "a", hm(10), hm(11), "School")))
        assertNull(CountsFor.evidence(DayReview.blocks(listOf(parent), school, null, emptyMap()).single(), school, emptyMap()))
        // A block still to come is not missed.
        val ahead = DayReview.blocks(listOf(block), cleaningDay, hm(10, 30), emptyMap()).single()
        assertNull(CountsFor.evidence(ahead, cleaningDay, emptyMap()))
    }

    @Test fun notNowIsNeverAskedAgain() {
        val id = CountsFor.offerId("Home/Cleaning", "Daily tasks")
        assertNull(CountsFor.evidence(missed(cleaningDay), cleaningDay, emptyMap(), declined = { it == id }))
        // Muting the kind mutes every offer of it.
        assertNull(CountsFor.evidence(missed(cleaningDay), cleaningDay, emptyMap(), declined = { it == SetupOffer.COUNTS_FOR }))
    }

    @Test fun theBiggestOtherPathIsOffered() {
        val mixed = day(d, listOf(e(d, "a", hm(10), hm(10, 15), "Email"), e(d, "b", hm(10, 15), hm(11), "Home/Laundry")))
        assertEquals("Home/Laundry", CountsFor.evidence(missed(mixed), mixed, emptyMap())?.path)
    }

    // ------------------------------------------------------------ Never annoying

    private val seenNone = OfferDay.Seen()

    @Test fun quietUntilEnoughTrackedDays() {
        assertEquals(Decision.HIDE, OfferDay.decide(seenNone, d, "x", trackedDays = 9, lowDay = false).first)
        assertEquals(Decision.SHOW, OfferDay.decide(seenNone, d, "x", trackedDays = 10, lowDay = false).first)
        assertEquals(Decision.HIDE, OfferDay.decide(seenNone, d, "x", trackedDays = 20, lowDay = true).first)
    }

    @Test fun atMostOneOfferADay() {
        val (show, seen) = OfferDay.decide(seenNone, d, "x", 20, false)
        assertEquals(Decision.SHOW, show)
        assertEquals(OfferDay.Seen(d, "x", 1), seen)
        // The same one may stay all day; another waits for tomorrow.
        assertEquals(Decision.SHOW to seen, OfferDay.decide(seen, d, "x", 20, false))
        assertEquals(Decision.HIDE, OfferDay.decide(seen, d, "y", 20, false).first)
        assertEquals(Decision.SHOW, OfferDay.decide(seen, "2027-01-01", "y", 20, false).first)
    }

    @Test fun unansweredOnThreeDaysCountsAsNo() {
        var seen = seenNone
        for (day in listOf("2027-01-01", "2027-01-02", "2027-01-03")) {
            val (dec, next) = OfferDay.decide(seen, day, "x", 20, false)
            assertEquals(Decision.SHOW, dec)
            seen = next
        }
        assertEquals(3, seen.shows)
        assertEquals(Decision.DECLINE, OfferDay.decide(seen, "2027-01-04", "x", 20, false).first)
    }
}
