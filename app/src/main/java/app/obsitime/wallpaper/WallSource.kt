package app.obsitime.wallpaper

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsitime.ObsiTimeApp
import app.obsitime.data.PhoneSettings
import app.obsitime.data.TrackState
import app.obsitime.data.WallLayout
import java.time.LocalDate
import java.time.LocalDateTime

/** What the wallpaper and its preview read from the app: today's model, colours, the background. Read only. */
object WallSource {
    fun model(s: TrackState, nowMs: Long = System.currentTimeMillis()): WallLayout.Model {
        val now = LocalDateTime.now()
        return WallLayout.model(s.today, s.plan, LocalDate.now().toString(), TimeDates.minuteOf(now), s.running, s.runningStartMs, nowMs)
    }

    fun night(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun background(context: Context, p: PhoneSettings): Int = WallLayout.background(p.wallBg, night(context))

    /** A path's own colour, else a soft accent that reads on [bg]. */
    fun colourer(context: Context, s: TrackState, bg: Int): (String) -> Int {
        val fallback = if (WallLayout.isDark(bg)) 0xFFB3A6F2.toInt() else 0xFF6E56CF.toInt()
        val memo = HashMap<String, Int>()
        return { path -> memo.getOrPut(path) { WallLayout.parse(TimePaths.colourOf(path, s.rows)) ?: fallback } }
    }

    /** ObsiTime's live wallpaper, as the system names it. */
    fun component(context: Context) = ComponentName(context, TimeWallpaper::class.java)

    /** ObsiTime's wallpaper is the one on the phone now. */
    fun inUse(context: Context): Boolean =
        runCatching { android.app.WallpaperManager.getInstance(context).wallpaperInfo?.component == component(context) }.getOrDefault(false)

    /** The system's live wallpaper preview with ObsiTime's open, with Set wallpaper at the bottom; the chooser if that is missing. */
    fun open(context: Context) {
        val direct = Intent(android.app.WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(android.app.WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component(context))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val chooser = Intent(android.app.WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(direct) }.recoverCatching { context.startActivity(chooser) }
    }

    /**
     * Takes ObsiTime's wallpaper off: the phone's own default comes back, home and lock. Android keeps no copy of
     * the wallpaper before, so that one cannot come back. False when the phone would not do it.
     */
    fun remove(context: Context): Boolean = runCatching {
        val wm = android.app.WallpaperManager.getInstance(context)
        if (!wm.isWallpaperSupported || (android.os.Build.VERSION.SDK_INT >= 24 && !wm.isSetWallpaperAllowed)) return false
        wm.clear()
        true
    }.getOrDefault(false)

    /** The phone's wallpaper picker, to pick a photo or another wallpaper. */
    fun choose(context: Context) {
        val pick = Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Choose a wallpaper").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(pick) }
    }

    internal fun app(context: Context) = context.applicationContext as ObsiTimeApp
}
