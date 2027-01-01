package app.obsitime

import app.obsitime.data.GridZoom
import app.obsitime.data.TimelineLayout
import app.obsitime.data.TimelineLayout.Label
import app.obsitime.data.TimelineLayout.Piece
import app.obsitime.data.TimelineLayout.Span
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineLayoutTest {
    // 1.5 px a minute, like a 30-minute slot of 44dp at 1x, with 1 px = 1 dp.
    private val m = TimelineLayout.Metrics(first = 9 * 60, pxPerMin = 1.5f, minPx = 3f, namePx = 14f, notePx = 40f)

    /** A 60-minute block with 12 switches of 1 to 8 minutes, the case from the feedback. */
    private val busy: List<Span> = run {
        val lens = listOf(2, 8, 1, 5, 3, 1, 7, 4, 1, 6, 2, 20)
        var t = 9 * 60
        lens.map { l -> Span(t, t + l).also { t += l } }
    }

    private fun slivers(p: List<Piece>) = p.flatMap { x -> if (x is Piece.Dense) x.slivers.map { it.top to it.bottom } else listOf(x.top to x.bottom) }

    @Test fun nothingOverlapsAndEveryEntryHasTheLeastHeight() {
        val out = TimelineLayout.place(busy, m)
        val all = slivers(out).sortedBy { it.first }
        assertEquals(busy.size, all.size)
        all.forEach { (t, b) -> assertTrue("too thin: $t..$b", b - t >= m.minPx - 0.001f) }
        all.zipWithNext().forEach { (a, b) -> assertTrue("overlap: $a and $b", b.first >= a.second - 0.001f) }
    }

    @Test fun shortEntriesCloseTogetherBecomeOneDensePiece() {
        val out = TimelineLayout.place(busy, m)
        val dense = out.filterIsInstance<Piece.Dense>()
        assertEquals(1, dense.size)
        // Every entry under 14 px (under about 9 minutes) is in it; the 20-minute one stands alone with its name.
        assertEquals((0..10).toList(), dense[0].indices)
        val last = out.filterIsInstance<Piece.Single>().single()
        assertEquals(11, last.index)
        assertEquals(Label.NAME, last.label)
        assertTrue(dense[0].label)
    }

    @Test fun zoomedInTheSameEntriesGetTheirOwnNames() {
        val out = TimelineLayout.place(busy, m.copy(pxPerMin = 12f))
        assertEquals(0, out.count { it is Piece.Dense })
        val byIndex = out.filterIsInstance<Piece.Single>().associateBy { it.index }
        assertEquals(Label.NONE, byIndex.getValue(2).label) // 1 min = 12 px: still no room
        assertEquals(Label.NAME, byIndex.getValue(0).label) // 2 min = 24 px
        assertEquals(Label.NAME_AND_NOTE, byIndex.getValue(1).label) // 8 min = 96 px
    }

    @Test fun aLoneShortEntryIsASliverNotAGroup() {
        val out = TimelineLayout.place(listOf(Span(540, 600), Span(600, 601), Span(601, 660)), m)
        assertEquals(3, out.size)
        assertTrue(out.all { it is Piece.Single })
        val mid = out.first { (it as Piece.Single).index == 1 } as Piece.Single
        assertEquals(Label.NONE, mid.label)
        assertEquals(m.minPx, mid.bottom - mid.top, 0.001f)
        // The next one starts under the sliver, a touch later than its own time.
        val next = out.first { (it as Piece.Single).index == 2 }
        assertEquals(mid.bottom, next.top, 0.001f)
    }

    @Test fun shortEntriesFarApartStaySeparate() {
        val out = TimelineLayout.place(listOf(Span(540, 542), Span(600, 602)), m)
        assertEquals(2, out.count { it is Piece.Single })
    }

    @Test fun entriesThatShareMinutesGoSideBySide() {
        val spans = listOf(Span(540, 600), Span(550, 570), Span(600, 620), Span(560, 580))
        val cols = TimelineLayout.columns(spans)
        assertEquals(0 to 3, cols[0])
        assertEquals(1 to 3, cols[1])
        assertEquals(2 to 3, cols[3])
        assertEquals(0 to 1, cols[2]) // after the group: alone again
        val out = TimelineLayout.place(spans, m)
        // Side by side, the second column keeps its own time: it is not pushed under the first.
        val second = out.first { it is Piece.Single && it.index == 1 }
        assertEquals(15f, second.top, 0.001f)
    }

    @Test fun labelNeedsTheHeight() {
        assertEquals(Label.NONE, TimelineLayout.labelFor(13.9f, m))
        assertEquals(Label.NAME, TimelineLayout.labelFor(14f, m))
        assertEquals(Label.NAME_AND_NOTE, TimelineLayout.labelFor(40f, m))
    }

    @Test fun zoomKeepsTheMinuteUnderTheFingers() {
        // Grid starts 100 px down the content; scrolled 300; fingers 200 px down the screen: 400 px into the grid.
        val next = GridZoom.anchoredScroll(300f, 200f, 100f, 1f, 2f)
        // 400 px into the grid becomes 800; 100 + 800 - 200 = 700.
        assertEquals(700f, next, 0.001f)
        // And back out lands where it started.
        assertEquals(300f, GridZoom.anchoredScroll(next, 200f, 100f, 2f, 1f), 0.001f)
    }

    @Test fun zoomAboveTheGridKeepsTheScrollAndNeverGoesNegative() {
        assertEquals(0f, GridZoom.anchoredScroll(0f, 50f, 100f, 1f, 4f), 0.001f)
        assertTrue(GridZoom.anchoredScroll(0f, 300f, 0f, 2f, 0.5f) >= 0f)
    }

    @Test fun zoomSteps() {
        assertEquals(0.5f, GridZoom.clamp(0.1f), 0f)
        assertEquals(8f, GridZoom.clamp(20f), 0f)
        assertEquals(1f, GridZoom.clamp(Float.NaN), 0f)
        assertEquals(2f, GridZoom.doubleTap(1f), 0f)
        assertEquals(4f, GridZoom.doubleTap(2f), 0f)
        assertEquals(1f, GridZoom.doubleTap(4f), 0f)
        assertEquals(1f, GridZoom.doubleTap(0.5f), 0f)
        assertEquals(8f, GridZoom.step(8f, true), 0f)
        assertEquals(0.5f, GridZoom.step(1f, false), 0f)
        assertEquals("2x", GridZoom.words(2f))
        assertEquals("0.5x", GridZoom.words(0.5f))
    }
}
