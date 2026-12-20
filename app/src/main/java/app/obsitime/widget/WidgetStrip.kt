package app.obsitime.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates

/**
 * The Tasks widget's thin day strip: today on a 24-hour track, each entry a segment at its time of day in its
 * path's colour, gaps empty (the time log's strip, in a widget). Drawn once per change as a small bitmap; a
 * RemoteViews widget cannot draw by itself, and nothing polls, so the running part reaches "now" as of the last
 * change (the chronometer above it is what ticks).
 */
object WidgetStrip {
    /** A stretch of the day in minutes, 0..1440, with its path. */
    data class Part(val start: Int, val end: Int, val path: String)

    /** Today's parts: entries cut at midnight, the night before's spill-over, a running entry up to [nowMin]. */
    fun parts(day: Day, nowMin: Int): List<Part> {
        val out = ArrayList<Part>()
        for (e in day.spill) {
            val off = TimeDates.daysBetween(e.date, day.date) * TimeDates.DAY
            val until = if (e.running) maxOf(e.until, nowMin + off) else e.until
            val end = minOf(TimeDates.DAY, until - off)
            if (end > 0) out += Part(0, end, e.shown)
        }
        for (e in day.entries) {
            val s = e.start.coerceIn(0, TimeDates.DAY)
            val until = if (e.running) maxOf(e.until, nowMin) else e.until
            val end = minOf(TimeDates.DAY, until)
            if (end > s) out += Part(s, end, e.shown)
        }
        return out.sortedBy { it.start }
    }

    /** The strip as a bitmap [w]×[h] px. [colour] gives each path's colour; [track] is the empty day. */
    fun draw(parts: List<Part>, w: Int, h: Int, track: Int, colour: (String) -> Int): Bitmap {
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = h / 2f
        p.color = track
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, p)
        for (part in parts) {
            val x0 = w * part.start / TimeDates.DAY.toFloat()
            // Even a two-minute entry gets a visible sliver.
            val x1 = maxOf(x0 + h * 0.6f, w * part.end / TimeDates.DAY.toFloat())
            p.color = colour(part.path)
            c.drawRoundRect(RectF(x0, 0f, x1.coerceAtMost(w.toFloat()), h.toFloat()), r, r, p)
        }
        return bmp
    }
}
