package app.obsitime.data

import app.obsi.core.time.TimeDates
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The screen saver's maths, with no Android in it so it can be tested: what it shows, where it sits this minute
 * (it drifts a few pixels so nothing burns in), and the next block on the plan.
 */
object Saver {
    /** Settings › Screens › Screen saver › Show. */
    const val RING = "ring"
    const val CLOCK = "clock"

    val CHOICES = listOf(RING to "Day ring and task", CLOCK to "Clock only")

    fun clean(v: String): String = if (v == CLOCK) CLOCK else RING

    /**
     * How far the content moves from its place at [minute] (minutes since the epoch), at most [max] px each way.
     * It changes every minute and never repeats within an hour, so no pixel holds the same colour for long.
     */
    fun drift(minute: Long, max: Float): Pair<Float, Float> {
        if (max <= 0f) return 0f to 0f
        val t = (minute % 600L).toDouble()
        val dx = (max * sin(t * 0.61)).toFloat()
        val dy = (max * cos(t * 0.37)).toFloat()
        return dx.coerceIn(-max, max) to dy.coerceIn(-max, max)
    }

    /** Drift in whole pixels, so text stays sharp. */
    fun driftPx(minute: Long, max: Float): Pair<Int, Int> = drift(minute, max).let { (x, y) -> x.roundToInt() to y.roundToInt() }

    /** The next block on today's plan that starts after [nowMin] and is not ticked done, or null. */
    fun nextBlock(plan: List<WallLayout.Part>, nowMin: Int): WallLayout.Part? =
        plan.filter { !it.done && it.end > it.start && it.start > nowMin }.minByOrNull { it.start }

    /** "Next: Reading at 14:00", or null when nothing is left on the plan. [clock] writes a minute of the day. */
    fun nextLine(plan: List<WallLayout.Part>, nowMin: Int, clock: (Int) -> String = TimeDates::hhmm): String? =
        nextBlock(plan, nowMin)?.let { "Next: ${WallLayout.name(it.path)} at ${clock(it.start)}" }

    /** A minute of the day as the phone writes it: "14:05" or "2:05". */
    fun clock(minute: Int, h24: Boolean): String {
        val m = ((minute % 1440) + 1440) % 1440
        val h = m / 60
        val mm = (m % 60).toString().padStart(2, '0')
        return if (h24) "$h:$mm".padStart(5, '0') else "${if (h % 12 == 0) 12 else h % 12}:$mm"
    }
}
