package app.obsitime.data

import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsitime.widget.WidgetStrip
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * The wallpaper's maths, with no Android in it so it can be tested: where each stretch of today sits on the ring or
 * the bar, where now is, and what shows on the lock screen. The wallpaper draws exactly this.
 */
object WallLayout {
    const val DAY = TimeDates.DAY

    /** Settings › Wallpaper › Style. */
    const val RING = "ring"
    const val BAR = "bar"
    const val PLAIN = "plain"

    /** The background choices: "" follows the phone's light or dark look. Name to colour (ARGB hex). */
    val BACKGROUNDS = listOf(
        "" to "Follow the phone",
        "#FF000000" to "Black",
        "#FF15151B" to "Ink",
        "#FF1C2430" to "Slate",
        "#FF1D2A22" to "Moss",
        "#FF251C30" to "Plum",
        "#FFEFE9DF" to "Sand",
        "#FFE8ECF1" to "Mist",
    )

    /** The background when it follows the phone. */
    const val SYSTEM_DARK = 0xFF0E0E11.toInt()
    const val SYSTEM_LIGHT = 0xFFF3F2F6.toInt()

    /** One stretch on the day: tracked ([plan] false) or planned, minutes 0..1440, with its path. */
    data class Part(val start: Int, val end: Int, val path: String, val plan: Boolean = false, val done: Boolean = false)

    /** What the wallpaper shows now. Empty lists = an empty day. */
    data class Model(
        val tracked: List<Part> = emptyList(),
        val plan: List<Part> = emptyList(),
        val nowMin: Int = 0,
        /** The running path, or null. */
        val running: String? = null,
        /** How long it has run, in whole minutes. */
        val runningMin: Int = 0,
    ) {
        val empty: Boolean get() = tracked.isEmpty() && plan.isEmpty()
    }

    /** What to draw after the settings and the lock screen have had their say. */
    data class Show(val plan: Boolean, val running: Boolean, val name: Boolean, val alpha: Float)

    /**
     * Today's model. [day] and [plan] count only when [day] is [today]: after midnight, yesterday's blocks never sit on
     * today's ring before the app reads the new day.
     */
    fun model(day: Day?, plan: List<Plan.Item>, today: String, nowMin: Int, running: DayEntry?, runningStartMs: Long, nowMs: Long): Model {
        val fresh = day != null && day.date == today
        // The ring is a clock face: a day that starts at 04:00 wraps round midnight, so its parts go back onto the clock.
        val tracked = if (fresh) WidgetStrip.parts(day!!, nowMin).flatMap { clockParts(it.start, it.end, it.path) } else emptyList()
        val planned = if (fresh) plan.filter { it.end > it.start }.map { Part(it.start.coerceIn(0, DAY), it.end.coerceIn(0, DAY), it.path, plan = true, done = it.done) }
            .filter { it.end > it.start }.sortedBy { it.start } else emptyList()
        val run = running?.shown?.takeIf { runningStartMs > 0 }
        val mins = if (run == null) 0 else ((nowMs - runningStartMs).coerceAtLeast(0) / 60_000L).toInt()
        return Model(tracked, planned, Math.floorMod(nowMin, DAY), run, mins)
    }

    /** A stretch of a day (minutes from its midnight, maybe past 1440) on the 24-hour ring, cut where it passes midnight. */
    fun clockParts(start: Int, end: Int, path: String): List<Part> {
        if (start >= 0 && end <= DAY) return listOf(Part(start, end, path))
        val s = Math.floorMod(start, DAY)
        val len = (end - start).coerceIn(0, DAY)
        return if (s + len <= DAY) listOf(Part(s, s + len, path)) else listOf(Part(s, DAY, path), Part(0, s + len - DAY, path))
    }

    /**
     * What shows. On the lock screen with "Dim on the lock screen": shapes at half strength, no plan, no running task.
     * With "Hide paths on the lock screen" (Settings › Notifications), the running time shows without its name there.
     */
    fun show(wantPlan: Boolean, wantRunning: Boolean, dimLock: Boolean, privateLock: Boolean, locked: Boolean): Show {
        val dim = locked && dimLock
        return Show(
            plan = wantPlan && !dim,
            running = wantRunning && !dim,
            name = !(locked && privateLock),
            alpha = if (dim) 0.5f else 1f,
        )
    }

    // ------------------------------------------------------------ Ring

    /** Canvas degrees (0 = three o'clock, clockwise) for [minute]: midnight at the bottom, noon at the top, like the sun. */
    fun angle(minute: Int): Float = 90f + 360f * minute.coerceIn(0, DAY) / DAY

    /** The arc a stretch covers, in degrees, never less than [min] so a two-minute entry still shows. */
    fun sweep(start: Int, end: Int, min: Float = 1.5f): Float = max(min, 360f * (end.coerceIn(0, DAY) - start.coerceIn(0, DAY)) / DAY)

    /** Where [minute] sits on a circle of radius [r] round ([cx], [cy]). */
    fun point(minute: Int, cx: Float, cy: Float, r: Float): Pair<Float, Float> {
        val a = Math.toRadians(angle(minute).toDouble())
        return (cx + r * cos(a)).toFloat() to (cy + r * sin(a)).toFloat()
    }

    /** The ring on a [w]×[h] screen: centre and radius. */
    data class Ring(val cx: Float, val cy: Float, val r: Float, val stroke: Float)

    /**
     * The ring for Settings › Wallpaper › Size and Position. It never runs into the status bar and the date at the
     * top or the dock at the bottom; on the lock screen it also stays below the clock, so Top moves down there.
     */
    fun ring(w: Float, h: Float, size: String = SIZE_DEFAULT, pos: String = POS_DEFAULT, locked: Boolean = false): Ring {
        val r = minOf(w, h) * when (size) { SMALL -> 0.17f; LARGE -> 0.30f; else -> 0.23f }
        // What it really covers: the stroke and the four hour dots just outside it.
        val reach = r * RING_REACH
        return Ring(w / 2f, centreY(h, pos, reach, locked), r, r * 0.075f)
    }

    /** How far past the radius the ring draws: half its stroke and the hour dots at 1.7 strokes, with a little air. */
    const val RING_REACH = 1.14f

    /** Settings › Wallpaper › Size. */
    const val SMALL = "small"
    const val MEDIUM = "medium"
    const val LARGE = "large"
    const val SIZE_DEFAULT = MEDIUM

    /** Settings › Wallpaper › Position. Top by default: most home screens keep the upper third clear of icons. */
    const val TOP = "top"
    const val MIDDLE = "middle"
    const val BOTTOM = "bottom"
    const val POS_DEFAULT = TOP

    /** The free band on each screen, as parts of its height: under the status bar and date, above the dock. */
    const val HOME_TOP = 0.13f
    const val HOME_BOTTOM = 0.76f
    /** The lock screen's clock sits higher up; its shortcuts sit lower. */
    const val LOCK_TOP = 0.36f
    const val LOCK_BOTTOM = 0.84f

    /** Where a shape [reach] px from its centre sits for [pos], kept inside the free band of the screen. */
    fun centreY(h: Float, pos: String, reach: Float, locked: Boolean): Float {
        val want = h * when (pos) { MIDDLE -> 0.48f; BOTTOM -> 0.64f; else -> 0.30f }
        val lo = h * (if (locked) LOCK_TOP else HOME_TOP) + reach
        val hi = h * (if (locked) LOCK_BOTTOM else HOME_BOTTOM) - reach
        // A shape too big for the band sits in its middle.
        return if (lo > hi) (lo + hi) / 2f else want.coerceIn(lo, hi)
    }

    // ------------------------------------------------------------ Bar

    /** The day bar on a [w]×[h] screen: left edge, width, the line's centre and thickness. */
    data class Bar(val left: Float, val width: Float, val y: Float, val stroke: Float)

    fun bar(w: Float, h: Float, size: String = SIZE_DEFAULT, pos: String = POS_DEFAULT, locked: Boolean = false): Bar {
        val left = w * when (size) { SMALL -> 0.24f; LARGE -> 0.12f; else -> 0.18f }
        val stroke = minOf(w, h) * when (size) { SMALL -> 0.016f; LARGE -> 0.022f; else -> 0.019f }
        // The running task's words sit above the line and the hour dots below it.
        return Bar(left, w - 2 * left, centreY(h, pos, stroke * 4f, locked), stroke)
    }

    /** Where Plain colour writes the running task. */
    fun plainY(h: Float, pos: String = POS_DEFAULT, locked: Boolean = false): Float = centreY(h, pos, h * 0.03f, locked)

    /** Where [minute] sits on the bar, left..left+width. */
    fun x(minute: Int, bar: Bar): Float = bar.left + bar.width * minute.coerceIn(0, DAY) / DAY

    // ------------------------------------------------------------ Words

    /** The running time: "12 min", "1:24". Whole minutes only, so it changes on the minute tick and never between. */
    fun elapsed(min: Int): String = if (min < 60) "$min min" else "${min / 60}:${(min % 60).toString().padStart(2, '0')}"

    /** A path's last part, the name people know it by. */
    fun name(path: String): String = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }

    /** Light text on a dark background and back: the background's relative luminance, 0..1. */
    fun luminance(argb: Int): Double {
        fun ch(c: Int): Double { val s = c / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch((argb shr 16) and 0xff) + 0.7152 * ch((argb shr 8) and 0xff) + 0.0722 * ch(argb and 0xff)
    }

    fun isDark(argb: Int): Boolean = luminance(argb) < 0.35

    /** The background for a setting: a picked colour, or the phone's light or dark look. */
    fun background(setting: String, night: Boolean): Int =
        parse(setting) ?: if (night) SYSTEM_DARK else SYSTEM_LIGHT

    /** "#AARRGGBB" or "#RRGGBB" to ARGB, null when it is not one. */
    fun parse(hex: String): Int? {
        val h = hex.trim().removePrefix("#")
        val v = h.toLongOrNull(16) ?: return null
        return when (h.length) { 6 -> (0xFF000000 or v).toInt(); 8 -> v.toInt(); else -> null }
    }
}
