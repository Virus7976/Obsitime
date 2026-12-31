package app.obsitime

import app.obsi.core.time.Now
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.days
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Plan
import app.obsitime.data.WallLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WallLayoutTest {
    private val today = "2026-12-31"
    private val eps = 0.01f

    @Test fun midnightIsAtTheBottomAndNoonAtTheTop() {
        assertEquals(90f, WallLayout.angle(0), eps)
        assertEquals(180f, WallLayout.angle(hm(6)), eps)
        assertEquals(270f, WallLayout.angle(hm(12)), eps)
        assertEquals(360f, WallLayout.angle(hm(18)), eps)
        assertEquals(450f, WallLayout.angle(1440), eps)
        // Out of range is held to the day.
        assertEquals(90f, WallLayout.angle(-30), eps)
        assertEquals(450f, WallLayout.angle(2000), eps)
    }

    @Test fun pointsSitOnTheCircle() {
        val (nx, ny) = WallLayout.point(hm(12), 100f, 100f, 50f)
        assertEquals(100f, nx, eps); assertEquals(50f, ny, eps)
        val (mx, my) = WallLayout.point(0, 100f, 100f, 50f)
        assertEquals(100f, mx, eps); assertEquals(150f, my, eps)
        val (sx, sy) = WallLayout.point(hm(6), 100f, 100f, 50f)
        assertEquals(50f, sx, eps); assertEquals(100f, sy, eps)
    }

    @Test fun anHourIsFifteenDegreesAndAShortEntryStillShows() {
        assertEquals(15f, WallLayout.sweep(hm(9), hm(10)), eps)
        assertEquals(360f, WallLayout.sweep(0, 1440), eps)
        assertEquals(1.5f, WallLayout.sweep(hm(9), hm(9, 2)), eps)
        assertEquals(1.5f, WallLayout.sweep(hm(9), hm(9)), eps)
    }

    @Test fun theBarRunsMidnightToMidnight() {
        val b = WallLayout.bar(1000f, 2000f)
        assertEquals(b.left, WallLayout.x(0, b), eps)
        assertEquals(b.left + b.width, WallLayout.x(1440, b), eps)
        assertEquals(b.left + b.width / 2, WallLayout.x(hm(12), b), eps)
        assertEquals(b.left, WallLayout.x(-5, b), eps)
    }

    private val sizes = listOf(WallLayout.SMALL, WallLayout.MEDIUM, WallLayout.LARGE)
    private val places = listOf(WallLayout.TOP, WallLayout.MIDDLE, WallLayout.BOTTOM)
    private val phones = listOf(1080f to 2400f, 1080f to 1920f, 720f to 1600f, 1440f to 3200f)

    @Test fun theDefaultRingIsMediumInTheUpperThird() {
        val r = WallLayout.ring(1080f, 2400f)
        assertEquals(540f, r.cx, eps)
        // Smaller than the old ring (30% of the width) and its centre in the upper third, clear of a typical icon grid.
        assertTrue(r.r < 1080f * 0.30f)
        assertTrue(r.cy < 2400f / 3f)
    }

    @Test fun everyRingStaysInsideTheFreeBandAndTheScreen() {
        for ((w, h) in phones) for (z in sizes) for (p in places) for (locked in listOf(false, true)) {
            val r = WallLayout.ring(w, h, z, p, locked)
            val reach = r.r * WallLayout.RING_REACH
            val top = h * (if (locked) WallLayout.LOCK_TOP else WallLayout.HOME_TOP)
            val bottom = h * (if (locked) WallLayout.LOCK_BOTTOM else WallLayout.HOME_BOTTOM)
            val what = "$w×$h $z $p locked=$locked"
            assertTrue("under the date: $what", r.cy - reach >= top - eps)
            assertTrue("above the dock: $what", r.cy + reach <= bottom + eps)
            assertTrue("inside the width: $what", r.cx - reach > 0f && r.cx + reach < w)
        }
    }

    @Test fun sizesGrowAndPositionsGoDown() {
        val (w, h) = 1080f to 2400f
        val rs = sizes.map { WallLayout.ring(w, h, it, WallLayout.MIDDLE).r }
        assertTrue(rs[0] < rs[1] && rs[1] < rs[2])
        val ys = places.map { WallLayout.ring(w, h, WallLayout.SMALL, it).cy }
        assertTrue(ys[0] < ys[1] && ys[1] < ys[2])
        val bs = places.map { WallLayout.bar(w, h, WallLayout.MEDIUM, it).y }
        assertTrue(bs[0] < bs[1] && bs[1] < bs[2])
        val widths = sizes.map { WallLayout.bar(w, h, it).width }
        assertTrue(widths[0] < widths[1] && widths[1] < widths[2])
    }

    @Test fun onTheLockScreenTopMovesBelowTheClock() {
        val home = WallLayout.ring(1080f, 2400f, WallLayout.MEDIUM, WallLayout.TOP, locked = false)
        val lock = WallLayout.ring(1080f, 2400f, WallLayout.MEDIUM, WallLayout.TOP, locked = true)
        assertEquals(home.r, lock.r, eps)
        assertTrue(lock.cy > home.cy)
        assertTrue(lock.cy - lock.r * WallLayout.RING_REACH >= 2400f * WallLayout.LOCK_TOP - eps)
        // Middle and Bottom already sit below the clock, so they do not move.
        assertEquals(
            WallLayout.ring(1080f, 2400f, WallLayout.SMALL, WallLayout.BOTTOM).cy,
            WallLayout.ring(1080f, 2400f, WallLayout.SMALL, WallLayout.BOTTOM, locked = true).cy, eps,
        )
    }

    @Test fun anUnknownSettingFallsBackToTheDefault() {
        assertEquals(WallLayout.ring(1080f, 2400f), WallLayout.ring(1080f, 2400f, "huge", "left"))
        assertEquals(WallLayout.bar(1080f, 2400f), WallLayout.bar(1080f, 2400f, "", ""))
    }

    @Test fun aShapeTooBigForTheBandSitsInItsMiddle() {
        // A landscape-ish screen: the band is shorter than the shape.
        val y = WallLayout.centreY(500f, WallLayout.TOP, 400f, locked = false)
        assertEquals(500f * (WallLayout.HOME_TOP + WallLayout.HOME_BOTTOM) / 2f, y, eps)
    }

    @Test fun anEmptyDayHasNoShapesButStillHasNow() {
        val m = WallLayout.model(null, emptyList(), today, hm(13), null, 0L, 0L)
        assertTrue(m.empty)
        assertEquals(hm(13), m.nowMin)
        assertNull(m.running)
    }

    @Test fun yesterdayNeverSitsOnTodaysRing() {
        val y = day("2026-12-30", listOf(e("2026-12-30", "a", hm(9), hm(10), "Read")))
        val plan = listOf(Plan.Item(hm(14), hm(15), "Write", critical = false, done = false))
        val m = WallLayout.model(y, plan, today, hm(1), null, 0L, 0L)
        assertTrue(m.empty)
    }

    @Test fun trackedAndPlannedSitAtTheirTimes() {
        val d = day(today, listOf(e(today, "a", hm(9), hm(10), "Read"), e(today, "b", hm(7), hm(8), "Body/Run")))
        val plan = listOf(
            Plan.Item(hm(15), hm(16), "Write", critical = false, done = false),
            Plan.Item(hm(13), hm(14), "Admin", critical = true, done = true),
            Plan.Item(hm(17), hm(17), "Nothing", critical = false, done = false),
        )
        val m = WallLayout.model(d, plan, today, hm(12), null, 0L, 0L)
        assertEquals(listOf(hm(7) to hm(8), hm(9) to hm(10)), m.tracked.map { it.start to it.end })
        assertEquals(listOf("Body/Run", "Read"), m.tracked.map { it.path })
        // In time order, an empty block left out, done kept as done.
        assertEquals(listOf("Admin", "Write"), m.plan.map { it.path })
        assertTrue(m.plan.first().done && m.plan.all { it.plan })
    }

    @Test fun aRunningEntryReachesNowAndCountsWholeMinutes() {
        val now = Now(today, hm(10, 30))
        val d = days(listOf(today), listOf(e(today, "r", hm(9), null, "Deep/Work")), now).first()
        val run = d.entries.single()
        val startMs = 1_000_000_000L
        val m = WallLayout.model(d, emptyList(), today, hm(10, 30), run, startMs, startMs + 90 * 60_000L + 59_000L)
        assertEquals(hm(10, 30), m.tracked.single().end)
        assertEquals("Deep/Work", m.running)
        assertEquals(90, m.runningMin)
        assertEquals("1:30", WallLayout.elapsed(m.runningMin))
        assertEquals("Work", WallLayout.name(m.running!!))
    }

    @Test fun elapsedReadsPlainly() {
        assertEquals("0 min", WallLayout.elapsed(0))
        assertEquals("59 min", WallLayout.elapsed(59))
        assertEquals("1:00", WallLayout.elapsed(60))
        assertEquals("10:05", WallLayout.elapsed(605))
    }

    @Test fun theLockScreenShowsLessOnlyWhenAsked() {
        val home = WallLayout.show(wantPlan = true, wantRunning = true, dimLock = true, privateLock = false, locked = false)
        assertTrue(home.plan && home.running && home.name); assertEquals(1f, home.alpha, eps)
        val dim = WallLayout.show(wantPlan = true, wantRunning = true, dimLock = true, privateLock = false, locked = true)
        assertFalse(dim.plan); assertFalse(dim.running); assertEquals(0.5f, dim.alpha, eps)
        val lockNoDim = WallLayout.show(wantPlan = true, wantRunning = true, dimLock = false, privateLock = true, locked = true)
        assertTrue(lockNoDim.plan && lockNoDim.running); assertFalse(lockNoDim.name)
        val off = WallLayout.show(wantPlan = false, wantRunning = false, dimLock = false, privateLock = false, locked = false)
        assertFalse(off.plan || off.running)
    }

    @Test fun backgroundsFollowThePhoneOrThePick() {
        assertEquals(WallLayout.SYSTEM_DARK, WallLayout.background("", night = true))
        assertEquals(WallLayout.SYSTEM_LIGHT, WallLayout.background("", night = false))
        assertEquals(0xFF000000.toInt(), WallLayout.background("#FF000000", night = false))
        assertEquals(0xFF112233.toInt(), WallLayout.parse("#112233"))
        assertNull(WallLayout.parse("nope"))
        assertTrue(WallLayout.isDark(WallLayout.SYSTEM_DARK))
        assertFalse(WallLayout.isDark(WallLayout.SYSTEM_LIGHT))
        // Every choice parses, and the light ones read as light.
        for ((hex, _) in WallLayout.BACKGROUNDS.drop(1)) assertTrue(hex, WallLayout.parse(hex) != null)
        assertFalse(WallLayout.isDark(WallLayout.parse("#FFEFE9DF")!!))
    }
}
