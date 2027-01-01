package app.obsitime.wallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import app.obsitime.data.WallLayout
import app.obsitime.data.WallLayout.Model
import app.obsitime.data.WallLayout.Show

/**
 * Draws the wallpaper on any canvas: the live wallpaper's surface and the preview in Settings › Wallpaper, so the
 * preview is exactly what the phone shows. Calm on purpose: soft shapes in path colours, the plan as a faint
 * ghost under what you tracked, one small dot for now, and the running task in small type.
 */
class WallRenderer {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-light", Typeface.NORMAL); textAlign = Paint.Align.CENTER }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER; letterSpacing = 0.02f }
    private val oval = RectF()
    /** In place of the running time: a still picture says "Since 14:05", which never goes stale. */
    private var runningText: String? = null
    /** The one thing, drawn small under the ring; null hides it. */
    private var oneThing: String? = null

    /**
     * Draws [m] on a [w]×[h] canvas. [bg] is the background, [colour] a path's colour (with a fallback already
     * applied), [style] one of [WallLayout.RING], [WallLayout.BAR], [WallLayout.PLAIN].
     */
    fun draw(
        c: Canvas, w: Float, h: Float, m: Model, show: Show, style: String, bg: Int, colour: (String) -> Int,
        size: String = WallLayout.SIZE_DEFAULT, pos: String = WallLayout.POS_DEFAULT, locked: Boolean = false,
        runningText: String? = null,
        oneThing: String? = null,
    ) {
        this.runningText = runningText
        this.oneThing = oneThing
        c.drawColor(bg)
        val fg = if (WallLayout.isDark(bg)) Color.WHITE else 0xFF16161C.toInt()
        when (style) {
            WallLayout.BAR -> bar(c, w, m, show, fg, colour, WallLayout.bar(w, h, size, pos, locked))
            WallLayout.PLAIN -> plain(c, w, h, m, show, fg, WallLayout.plainY(h, pos, locked))
            else -> ring(c, m, show, fg, bg, colour, WallLayout.ring(w, h, size, pos, locked))
        }
    }

    private fun a(colour: Int, alpha: Float): Int =
        Color.argb((Color.alpha(colour) * alpha.coerceIn(0f, 1f)).toInt(), Color.red(colour), Color.green(colour), Color.blue(colour))

    // ------------------------------------------------------------ Ring

    /** The ring alone at [g]; the screen saver places it itself. */
    fun ring(c: Canvas, m: Model, show: Show, fg: Int, bg: Int, colour: (String) -> Int, g: WallLayout.Ring) {
        oval.set(g.cx - g.r, g.cy - g.r, g.cx + g.r, g.cy + g.r)
        // The whole day, faint: an empty day is this ring and the now dot, and still looks finished.
        line.strokeWidth = g.stroke
        line.color = a(fg, 0.07f * show.alpha)
        c.drawCircle(g.cx, g.cy, g.r, line)
        // Four quiet dots outside the ring: midnight, 6, noon, 18.
        fill.color = a(fg, 0.22f * show.alpha)
        for (min in intArrayOf(0, 360, 720, 1080)) {
            val (x, y) = WallLayout.point(min, g.cx, g.cy, g.r + g.stroke * 1.7f)
            c.drawCircle(x, y, g.stroke * 0.13f, fill)
        }
        if (show.plan) {
            line.strokeWidth = g.stroke
            for (p in m.plan) {
                line.color = a(colour(p.path), (if (p.done) 0.16f else 0.30f) * show.alpha)
                c.drawArc(oval, WallLayout.angle(p.start), WallLayout.sweep(p.start, p.end), false, line)
            }
        }
        line.strokeWidth = g.stroke
        for (p in m.tracked) {
            line.color = a(colour(p.path), 0.92f * show.alpha)
            c.drawArc(oval, WallLayout.angle(p.start), WallLayout.sweep(p.start, p.end), false, line)
        }
        // Now: a small dot on the ring, cut out of the shapes by a ring of background so it reads on any colour.
        val (nx, ny) = WallLayout.point(m.nowMin, g.cx, g.cy, g.r)
        fill.color = bg
        c.drawCircle(nx, ny, g.stroke * 0.66f, fill)
        fill.color = a(fg, show.alpha)
        c.drawCircle(nx, ny, g.stroke * 0.40f, fill)
        if (show.running && m.running != null) {
            big.textSize = g.r * 0.26f
            big.color = a(fg, 0.92f * show.alpha)
            small.textSize = g.r * 0.095f
            small.color = a(fg, 0.62f * show.alpha)
            val time = runningText ?: WallLayout.elapsed(m.runningMin)
            if (show.name) {
                c.drawText(time, g.cx, g.cy + big.textSize * 0.18f, big)
                c.drawText(fit(WallLayout.name(m.running), small, g.r * 1.4f), g.cx, g.cy + big.textSize * 0.18f + small.textSize * 2.0f, small)
            } else c.drawText(time, g.cx, g.cy + big.textSize * 0.34f, big)
        }
        oneThing?.let { t ->
            small.textSize = g.r * 0.095f
            small.color = a(fg, 0.55f * show.alpha)
            c.drawText(fit(t, small, g.r * 2.4f), g.cx, g.cy + g.r + g.stroke * 2.2f + small.textSize * 1.6f, small)
        }
    }

    // ------------------------------------------------------------ Day bar

    private fun bar(c: Canvas, w: Float, m: Model, show: Show, fg: Int, colour: (String) -> Int, b: WallLayout.Bar) {
        line.strokeWidth = b.stroke
        line.color = a(fg, 0.08f * show.alpha)
        c.drawLine(b.left, b.y, b.left + b.width, b.y, line)
        fill.color = a(fg, 0.24f * show.alpha)
        for (min in intArrayOf(0, 360, 720, 1080, 1440)) c.drawCircle(WallLayout.x(min, b), b.y + b.stroke * 2.2f, b.stroke * 0.16f, fill)
        // Round caps reach half a stroke past each end, so each stretch is drawn that much shorter and a short one
        // is a dot, never longer than it lasted.
        fun stretch(s: Int, e: Int, col: Int) {
            val half = b.stroke / 2f
            val x0 = WallLayout.x(s, b) + half
            val x1 = maxOf(x0, WallLayout.x(e, b) - half)
            line.color = col
            c.drawLine(x0, b.y, x1, b.y, line)
        }
        if (show.plan) for (p in m.plan) stretch(p.start, p.end, a(colour(p.path), (if (p.done) 0.16f else 0.30f) * show.alpha))
        for (p in m.tracked) stretch(p.start, p.end, a(colour(p.path), 0.92f * show.alpha))
        fill.color = a(fg, show.alpha)
        c.drawCircle(WallLayout.x(m.nowMin, b), b.y, b.stroke * 0.7f, fill)
        if (show.running && m.running != null) {
            small.textAlign = Paint.Align.LEFT
            small.textSize = w * 0.032f
            small.color = a(fg, 0.75f * show.alpha)
            val time = runningText ?: WallLayout.elapsed(m.runningMin)
            val text = if (show.name) "${fit(WallLayout.name(m.running), small, b.width * 0.7f)}  ·  $time" else time
            c.drawText(text, b.left, b.y - b.stroke * 2.6f, small)
            small.textAlign = Paint.Align.CENTER
        }
    }

    // ------------------------------------------------------------ Plain

    private fun plain(c: Canvas, w: Float, h: Float, m: Model, show: Show, fg: Int, y: Float) {
        if (!show.running || m.running == null) return
        small.textSize = minOf(w, h) * 0.038f
        small.color = a(fg, 0.6f * show.alpha)
        val time = runningText ?: WallLayout.elapsed(m.runningMin)
        val text = if (show.name) "${fit(WallLayout.name(m.running), small, w * 0.6f)}  ·  $time" else time
        c.drawText(text, w / 2f, y, small)
    }

    /** [s] cut with "…" to fit [max] px. */
    private fun fit(s: String, p: Paint, max: Float): String {
        if (p.measureText(s) <= max) return s
        var t = s
        while (t.length > 1 && p.measureText("$t…") > max) t = t.dropLast(1)
        return t.trimEnd() + "…"
    }
}
