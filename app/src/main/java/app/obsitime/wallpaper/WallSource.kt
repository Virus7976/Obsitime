package app.obsitime.wallpaper

import app.obsi.core.time.Now
import app.obsitime.data.DayStart
import app.obsitime.data.OffClock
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
        // The day as you see it (Day starts at): at 01:30 with a 04:00 start it is still the day before, minute 1530.
        val p = DayStart.point(Now(TimeDates.ymd(now), TimeDates.minuteOf(now)))
        return WallLayout.model(s.today, s.plan, p.date, p.minute, s.running, s.runningStartMs, nowMs)
    }

    fun night(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun background(context: Context, p: PhoneSettings): Int = WallLayout.background(p.wallBg, night(context))

    /** A path's own colour, else a soft accent that reads on [bg]. */
    fun colourer(context: Context, s: TrackState, bg: Int): (String) -> Int {
        val fallback = if (WallLayout.isDark(bg)) 0xFFB3A6F2.toInt() else 0xFF6E56CF.toInt()
        val memo = HashMap<String, Int>()
        // Off the clock (sleep): blended toward the background, so the night is there but quiet.
        return { path -> memo.getOrPut(path) { (WallLayout.parse(TimePaths.colourOf(path, s.rows)) ?: fallback).let { c -> if (s.clock.isOff(path)) OffClock.quiet(c, bg) else c } } }
    }

    /** ObsiTime's live wallpaper, as the system names it. */
    fun component(context: Context) = ComponentName(context, TimeWallpaper::class.java)

    /** The package of the live wallpaper on the phone now, or null for a picture (or when the phone does not say). */
    fun livePackage(context: Context): String? =
        runCatching { android.app.WallpaperManager.getInstance(context).wallpaperInfo?.packageName }.getOrNull()

    /** ObsiTime's wallpaper is the one on the phone now. */
    fun inUse(context: Context): Boolean = runCatching {
        val wm = android.app.WallpaperManager.getInstance(context)
        // A preview in the system's picker is not "in use": these ask what is set, not what is shown.
        wm.wallpaperInfo?.component == component(context) ||
            (android.os.Build.VERSION.SDK_INT >= 34 && wm.getWallpaperInfo(android.app.WallpaperManager.FLAG_LOCK)?.component == component(context))
    }.getOrDefault(false)

    /** The system's live wallpaper preview with ObsiTime's open, with Set wallpaper at the bottom; the chooser if that is missing. */
    fun open(context: Context): Boolean {
        val direct = Intent(android.app.WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(android.app.WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component(context))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val chooser = Intent(android.app.WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(direct) }.recoverCatching { context.startActivity(chooser) }.isSuccess
    }

    /** Android's battery page, where ObsiTime can be let run in the background (Samsung puts live wallpapers to sleep). */
    fun openBattery(context: Context) {
        val list = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val app = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(list) }.recoverCatching { context.startActivity(app) }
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

    internal fun app(context: Context) = context.applicationContext as ObsiTimeApp
}
