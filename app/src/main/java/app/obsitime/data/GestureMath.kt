package app.obsitime.data

import app.obsi.core.time.TimePaths

/**
 * The numbers behind the app's second moves (drag "Since" to nudge the start, drag a picker row for minutes
 * back, swipe the running task to switch back), kept apart from the screens so they can be tested.
 */
object GestureMath {
    /** How far a drag on "Since" moves the start: one minute per this many dp. */
    const val NUDGE_DP_PER_MINUTE = 8f

    /** How far a drag on a picker row goes back: [AGO_STEP] minutes per this many dp. */
    const val AGO_DP_PER_STEP = 24f
    const val AGO_STEP = 5
    const val AGO_MAX = 120

    /** Whole steps a sideways drag of [dx] has crossed, [stepPx] each, rounded toward zero. */
    fun steps(dx: Float, stepPx: Float): Int = if (stepPx <= 0f || dx.isNaN()) 0 else (dx / stepPx).toInt()

    /** Minutes back for a picker row dragged right by [dx]: 5, 10, 15… up to [max]. 0 until the first step, and for a drag left. */
    fun minutesAgo(dx: Float, stepPx: Float, step: Int = AGO_STEP, max: Int = AGO_MAX): Int {
        val n = steps(dx, stepPx)
        return if (n <= 0 || step <= 0) 0 else (n * step).coerceAtMost(max)
    }

    /** The running entry's start moved by [delta] minutes, kept inside [earliest]..[latest]. */
    fun nudgedStart(start: Int, delta: Int, latest: Int, earliest: Int = 0): Int =
        (start + delta).coerceIn(earliest, maxOf(earliest, latest))

    /**
     * The earliest a drag on "Since" may move a start of [start] back to, from the other entries of the day as
     * (start, until): just after the start of one that ends exactly there (the line between the two moves), else
     * the end of the latest one before it, else midnight. So a drag never eats into an earlier entry.
     */
    fun nudgeFloor(start: Int, others: List<Pair<Int, Int>>): Int {
        val touching = others.filter { it.second == start && it.first < start }.maxByOrNull { it.first }
        if (touching != null) return touching.first + 1
        return others.filter { it.second <= start }.maxOfOrNull { it.second } ?: 0
    }

    /** "8 min earlier", "3 min later", or "" for no change. */
    fun nudgeWords(delta: Int): String = when {
        delta == 0 -> ""
        delta > 0 -> "$delta min later"
        else -> "${-delta} min earlier"
    }

    /**
     * What a sideways swipe on the running task switches back to: the latest ended entry of another path
     * ([ended] as path and end minute), else the first recent path that is not the one running. Null when there
     * is nothing else.
     */
    fun previousPath(ended: List<Pair<String, Int>>, recents: List<String>, running: String): String? {
        val now = TimePaths.keyOf(running)
        return ended.filter { TimePaths.keyOf(it.first) != now && it.first.isNotBlank() }.maxByOrNull { it.second }?.first
            ?: recents.firstOrNull { TimePaths.keyOf(it) != now && it.isNotBlank() }
    }
}
