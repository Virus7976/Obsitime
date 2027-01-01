package app.obsitime.data

/**
 * Where tracked entries go in a narrow time column (the Plan page's tracked lane), in pixels, so many short entries
 * in one block still read. No Android in it.
 *
 * - Entries that share minutes (two phones at once) go side by side, as a calendar does: each gets a column.
 * - Every entry is at least [Metrics.minPx] tall, and never covers the next one: a sliver that grows pushes the
 *   next one down a little instead of sitting on it.
 * - A name shows only when it fits ([Label]); the colour always shows.
 * - Two or more short entries close together become one [Piece.Dense]: stacked slivers, tapped as one.
 */
object TimelineLayout {
    /** What a single entry has room to show. */
    enum class Label { NONE, NAME, NAME_AND_NOTE }

    /** Sizes in pixels. [first] is the minute at y = 0. */
    data class Metrics(
        val first: Int,
        val pxPerMin: Float,
        /** The least an entry is drawn, so a 1-minute switch still shows. */
        val minPx: Float,
        /** The height one line of name needs. An entry shorter than this is short. */
        val namePx: Float,
        /** The height a name and a line of note need. */
        val notePx: Float,
    )

    /** One entry's minutes: [end] is exclusive. */
    data class Span(val start: Int, val end: Int)

    data class Sliver(val index: Int, val top: Float, val bottom: Float)

    sealed interface Piece {
        val top: Float
        val bottom: Float
        /** Its column among entries that share minutes, and how many columns there are. */
        val col: Int
        val cols: Int

        /** One entry, drawn on its own. [index] is its place in the list given. */
        data class Single(val index: Int, override val top: Float, override val bottom: Float, override val col: Int, override val cols: Int, val label: Label) : Piece

        /** Short entries close together, as stacked slivers. [label] says if "N entries" fits. */
        data class Dense(val slivers: List<Sliver>, override val top: Float, override val bottom: Float, override val col: Int, override val cols: Int, val label: Boolean) : Piece {
            val indices: List<Int> get() = slivers.map { it.index }
        }
    }

    /** The label an entry [h] pixels tall can carry. */
    fun labelFor(h: Float, m: Metrics): Label = when {
        h >= m.notePx -> Label.NAME_AND_NOTE
        h >= m.namePx -> Label.NAME
        else -> Label.NONE
    }

    /**
     * Columns for entries that share minutes: each gets the first column free at its start, and [cols] is the
     * number of columns its overlapping group needs. Returns (col, cols) per index.
     */
    fun columns(spans: List<Span>): List<Pair<Int, Int>> {
        val out = MutableList(spans.size) { 0 to 1 }
        val order = spans.indices.sortedWith(compareBy({ spans[it].start }, { spans[it].end }))
        var group = mutableListOf<Int>()
        val ends = mutableListOf<Int>()
        var groupEnd = Int.MIN_VALUE
        fun close() {
            for (i in group) out[i] = out[i].first to maxOf(1, ends.size)
            group = mutableListOf(); ends.clear()
        }
        for (i in order) {
            val s = spans[i]
            if (group.isNotEmpty() && s.start >= groupEnd) close()
            var c = ends.indexOfFirst { it <= s.start }
            if (c < 0) { ends.add(s.end); c = ends.size - 1 } else ends[c] = s.end
            out[i] = c to 1
            group.add(i)
            groupEnd = if (group.size == 1) s.end else maxOf(groupEnd, s.end)
        }
        if (group.isNotEmpty()) close()
        return out
    }

    /** Lays out [spans] (any order) into pieces, top to bottom within each column. */
    fun place(spans: List<Span>, m: Metrics): List<Piece> {
        if (spans.isEmpty()) return emptyList()
        val cols = columns(spans)
        fun top(i: Int) = (spans[i].start - m.first) * m.pxPerMin
        fun bottom(i: Int) = (maxOf(spans[i].end, spans[i].start) - m.first) * m.pxPerMin
        fun short(i: Int) = bottom(i) - top(i) < m.namePx
        val out = mutableListOf<Piece>()
        for (c in cols.map { it.first }.distinct().sorted()) {
            val mine = spans.indices.filter { cols[it].first == c }.sortedWith(compareBy({ spans[it].start }, { spans[it].end }))
            var cursor = Float.NEGATIVE_INFINITY
            var k = 0
            while (k < mine.size) {
                val i = mine[k]
                // A run of short entries, each close to the one before it, with the same number of columns.
                var j = k
                if (short(i)) {
                    while (j + 1 < mine.size) {
                        val a = mine[j]; val b = mine[j + 1]
                        if (!short(b) || cols[b].second != cols[i].second || top(b) - bottom(a) >= m.namePx) break
                        j++
                    }
                }
                if (j > k) {
                    val slivers = (k..j).map { idx ->
                        val e = mine[idx]
                        val t = maxOf(top(e), cursor)
                        val b = maxOf(bottom(e), t + m.minPx)
                        cursor = b
                        Sliver(e, t, b)
                    }
                    val t = slivers.first().top
                    val b = slivers.last().bottom
                    out.add(Piece.Dense(slivers, t, b, c, cols[i].second, label = b - t >= m.namePx))
                } else {
                    val t = maxOf(top(i), cursor)
                    val b = maxOf(bottom(i), t + m.minPx)
                    cursor = b
                    out.add(Piece.Single(i, t, b, c, cols[i].second, labelFor(b - t, m)))
                }
                k = j + 1
            }
        }
        return out.sortedWith(compareBy({ it.top }, { it.col }))
    }
}

/**
 * The Plan grid's zoom: a factor on its minutes-per-pixel, kept between [MIN] and [MAX]. A pinch or a double tap
 * keeps the minute under your fingers where it is.
 */
object GridZoom {
    const val MIN = 0.5f
    const val MAX = 8f

    fun clamp(z: Float): Float = if (z.isNaN() || z.isInfinite()) 1f else z.coerceIn(MIN, MAX)

    /**
     * The scroll (content pixels) that keeps the point [focalY] pixels down the viewport in place when the grid's
     * scale goes from [old] to [new]. [gridTop] is where the grid starts in the scrolled content: what is above it
     * does not scale, so a focal point above the grid keeps the scroll as it is.
     */
    fun anchoredScroll(scroll: Float, focalY: Float, gridTop: Float, old: Float, new: Float): Float {
        if (old <= 0f || new <= 0f) return scroll
        val inGrid = scroll + focalY - gridTop
        if (inGrid <= 0f) return scroll
        return maxOf(0f, gridTop + inGrid * (new / old) - focalY)
    }

    /** A double tap: 1x, 2x, 4x, then back to 1x. Below 1x it goes to 1x. */
    fun doubleTap(z: Float): Float = when {
        z < 0.99f -> 1f
        z >= 3.99f -> 1f
        else -> clamp(z * 2f)
    }

    /** Zoom in or out one step (a menu item): doubles or halves. */
    fun step(z: Float, zoomIn: Boolean): Float = clamp(if (zoomIn) z * 2f else z / 2f)

    /** "2x", "0.5x", for the menu. */
    fun words(z: Float): String {
        val r = Math.round(z * 10f) / 10f
        return (if (r == r.toInt().toFloat()) r.toInt().toString() else r.toString()) + "x"
    }
}
