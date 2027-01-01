package app.obsitime.wallpaper

import app.obsitime.data.Hm
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.PowerManager
import android.util.DisplayMetrics
import android.view.WindowManager
import app.obsi.core.time.TimeDates
import app.obsitime.ObsiTimeApp
import app.obsitime.data.PhoneSettings
import app.obsitime.data.WallLayout
import app.obsitime.data.WallPick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The wallpaper as a still picture, for phones and launchers that skip live wallpapers (Samsung's lock screen,
 * some launchers). The same drawing as the live wallpaper, set with [WallpaperManager.setBitmap]; set again when a
 * task starts, stops or switches, when the wallpaper settings change, when you unlock, and every quarter hour
 * (WorkManager, batched by the phone; it waits while the screen is off). The same picture is never set twice, and
 * nothing is read back from the phone's wallpaper. Once something else replaces it, it stops and the Screens page
 * says so; it never sets itself again.
 */
object WallPicture {
    private const val WORK = "wall-picture"

    private fun app(context: Context) = context.applicationContext as ObsiTimeApp

    private fun wm(context: Context): WallpaperManager? = runCatching { WallpaperManager.getInstance(context) }.getOrNull()

    fun samsung(): Boolean = WallPick.isSamsung(Build.MANUFACTURER)

    fun targets(p: PhoneSettings) = WallPick.targets(p.wallKind, p.wallWhere, samsung())

    /** The phone's current wallpaper id for home or lock, or 0 when it does not say. */
    private fun currentId(context: Context, lock: Boolean): Int = runCatching {
        if (Build.VERSION.SDK_INT < 24) 0 else wm(context)?.getWallpaperId(if (lock) WallpaperManager.FLAG_LOCK else WallpaperManager.FLAG_SYSTEM) ?: 0
    }.getOrDefault(0)

    /** A picture of ours is on the home or lock screen now. */
    fun inUse(context: Context, p: PhoneSettings = app(context).phone.value): Boolean =
        WallPick.stillOurs(p.wallPicHome, currentId(context, false)) || WallPick.stillOurs(p.wallPicLock, currentId(context, true))

    /** The phone lets apps set the wallpaper at all (work profiles and some managed phones do not). */
    fun allowed(context: Context): Boolean = runCatching {
        val w = wm(context) ?: return false
        w.isWallpaperSupported && (Build.VERSION.SDK_INT < 24 || w.isSetWallpaperAllowed)
    }.getOrDefault(false)

    /** Draws and sets the pictures the settings ask for, now. False when the phone refused (or has no wallpaper). */
    suspend fun apply(context: Context): Boolean {
        val a = app(context)
        val t = targets(a.phone.value)
        if (!t.anyPicture) { stop(context); return true }
        val ok = set(context, t, force = true, changed = true)
        if (ok) a.phone.update { it.copy(wallWanted = true) }
        arm(context)
        return ok
    }

    /** Takes our pictures off (the phone's default comes back there) and stops the refresh. */
    fun remove(context: Context) {
        val a = app(context)
        val p = a.phone.value
        val w = wm(context)
        if (w != null && Build.VERSION.SDK_INT >= 24) {
            if (WallPick.stillOurs(p.wallPicHome, currentId(context, false))) runCatching { w.clear(WallpaperManager.FLAG_SYSTEM) }
            if (WallPick.stillOurs(p.wallPicLock, currentId(context, true))) runCatching { w.clear(WallpaperManager.FLAG_LOCK) }
        }
        forget(context)
    }

    private fun forget(context: Context) {
        // wallWanted stays: the Screens page says something else changed the wallpaper, with Set it again.
        app(context).phone.update { it.copy(wallPicHome = 0, wallPicLock = 0, wallPicKeyHome = 0L, wallPicKeyLock = 0L) }
        stop(context)
    }

    /**
     * Sets the pictures again when they would change. [changed]: something happened (a task, a setting); otherwise
     * it is the quarter-hour tick, which waits while the screen is off.
     */
    suspend fun refresh(context: Context, changed: Boolean) {
        val a = app(context)
        val p = a.phone.value
        if (p.wallPicHome <= 0 && p.wallPicLock <= 0) { stop(context); return }
        // Another wallpaper was picked since on both screens: stop for good.
        // A screen whose picture something else replaced is left alone from now on (never set again by itself).
        val home = WallPick.stillOurs(p.wallPicHome, currentId(context, false))
        val lock = WallPick.stillOurs(p.wallPicLock, currentId(context, true))
        if (!home && !lock) { forget(context); return }
        a.phone.update { it.copy(wallPicHome = if (home) it.wallPicHome else 0, wallPicLock = if (lock) it.wallPicLock else 0) }
        // Only the screens the settings still give a picture are drawn again; Set applies a change of kind.
        val t = targets(p)
        set(context, WallPick.Targets(false, home && t.pictureHome, lock && t.pictureLock), force = false, changed = changed)
        arm(context)
    }

    private fun screenOn(context: Context): Boolean =
        runCatching { context.getSystemService(PowerManager::class.java)?.isInteractive != false }.getOrDefault(true)

    private suspend fun set(context: Context, t: WallPick.Targets, force: Boolean, changed: Boolean): Boolean = withContext(Dispatchers.Default) {
        val a = app(context)
        val w = wm(context) ?: return@withContext false
        if (!allowed(context)) return@withContext false
        val (sw, sh) = screenSize(context)
        val (width, height) = WallPick.pictureSize(sw, sh, runCatching { w.desiredMinimumWidth }.getOrDefault(0), runCatching { w.desiredMinimumHeight }.getOrDefault(0))
        val crop = WallPick.cropHint(width, height, sw, sh).let { Rect(it[0], it[1], it[2], it[3]) }
        val on = screenOn(context)
        var ok = true
        for (lock in listOf(false, true)) {
            if (if (lock) !t.pictureLock else !t.pictureHome) continue
            val p = a.phone.value
            val pic = draw(context, p, width, height, sw, sh, lock)
            val last = if (lock) p.wallPicKeyLock else p.wallPicKeyHome
            if (!force && !WallPick.shouldSet(changed, on, last, pic.key)) { pic.bitmap.recycle(); continue }
            val id = runCatching {
                if (Build.VERSION.SDK_INT >= 24) w.setBitmap(pic.bitmap, crop, false, if (lock) WallpaperManager.FLAG_LOCK else WallpaperManager.FLAG_SYSTEM)
                else { w.setBitmap(pic.bitmap); 1 }
            }.getOrDefault(0)
            pic.bitmap.recycle()
            if (id <= 0) { ok = false; continue }
            a.phone.update { if (lock) it.copy(wallPicLock = id, wallPicKeyLock = pic.key) else it.copy(wallPicHome = id, wallPicKeyHome = pic.key) }
        }
        ok
    }

    private class Pic(val bitmap: Bitmap, val key: Long)

    /**
     * The picture is [w]×[h] (the launcher may ask for a wider one to scroll); the drawing is laid out for the
     * [sw]×[sh] screen in its middle, so the ring is the same size as on the live wallpaper and the preview.
     */
    private fun draw(context: Context, p: PhoneSettings, w: Int, h: Int, sw: Int, sh: Int, lock: Boolean): Pic {
        val s = app(context).tracker.state.value
        val bg = WallSource.background(context, p)
        val model = WallSource.model(s)
        val show = WallLayout.show(p.wallPlan, p.wallRunning, p.wallDimLock, p.privateLock, lock)
        // A still picture says when the task started, so it is never out of date between refreshes.
        val since = s.running?.let { "Since ${Hm.of(it.start)}" }
        val key = WallPick.key(model.copy(nowMin = 0, runningMin = 0), show, p.wallStyle, bg, p.wallSize, p.wallPos, w, h, sw, sh, lock, since, nowMin = model.nowMin)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(bg)
        val crop = WallPick.cropHint(w, h, sw, sh)
        canvas.translate(crop[0].toFloat(), crop[1].toFloat())
        WallRenderer().draw(canvas, (crop[2] - crop[0]).toFloat(), (crop[3] - crop[1]).toFloat(), model, show, p.wallStyle, bg, WallSource.colourer(context, s, bg), p.wallSize, p.wallPos, lock, runningText = since)
        return Pic(bmp, key)
    }

    /** The whole screen in portrait, bars and cutouts included. */
    private fun screenSize(context: Context): Pair<Int, Int> {
        val (a, b) = runCatching {
            val wmgr = context.getSystemService(WindowManager::class.java)
            if (Build.VERSION.SDK_INT >= 30) wmgr.maximumWindowMetrics.bounds.let { it.width() to it.height() }
            else DisplayMetrics().also { @Suppress("DEPRECATION") wmgr.defaultDisplay.getRealMetrics(it) }.let { it.widthPixels to it.heightPixels }
        }.getOrElse { context.resources.displayMetrics.let { it.widthPixels to it.heightPixels } }
        return minOf(a, b).coerceAtLeast(320) to maxOf(a, b).coerceAtLeast(480)
    }

    /** The quarter-hour refresh, while a picture of ours is on: periodic WorkManager work, never an exact alarm. */
    fun arm(context: Context) {
        val p = app(context).phone.value
        if (p.wallPicHome <= 0 && p.wallPicLock <= 0) return
        runCatching {
            val req = PeriodicWorkRequestBuilder<WallPictureWorker>(WallPick.REFRESH_MS, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }

    fun stop(context: Context) {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK) }
    }

    /**
     * At app start: picks the refresh up again (after a restart or an update) and sets the picture again when a task
     * starts, stops or switches, or the wallpaper settings change. Cheap when no picture is in use.
     */
    @OptIn(FlowPreview::class)
    fun start(app: ObsiTimeApp) {
        app.tracker.scope.launch {
            runCatching { if (app.phone.value.let { it.wallPicHome > 0 || it.wallPicLock > 0 }) arm(app) }
            // Unlocking while the app is alive: catch up at once instead of waiting for the next quarter hour.
            runCatching {
                val unlocked = object : BroadcastReceiver() {
                    override fun onReceive(c: Context, i: Intent) {
                        val p = app.phone.value
                        if (p.wallPicHome > 0 || p.wallPicLock > 0) app.tracker.scope.launch { runCatching { refresh(app, changed = false) } }
                    }
                }
                val f = IntentFilter(Intent.ACTION_USER_PRESENT)
                if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(unlocked, f, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(unlocked, f)
            }
            combine(
                app.tracker.state.map { s -> Triple(s.running?.shown, s.running?.start, s.today?.entries?.size to s.plan.size) },
                app.phone.state.map { p -> listOf(p.wallStyle, p.wallBg, p.wallSize, p.wallPos, p.wallPlan, p.wallRunning, p.wallDimLock, p.privateLock, p.wallWhere, p.wallKind) },
            ) { t, p -> t to p }
                .distinctUntilChanged().drop(1).debounce(1_500L)
                .collect {
                    val p = app.phone.value
                    if (p.wallPicHome > 0 || p.wallPicLock > 0) runCatching { refresh(app, changed = true) }
                }
        }
    }
}

/** The quarter-hour refresh of the picture wallpaper. */
class WallPictureWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { WallPicture.refresh(applicationContext, changed = false) }
        return Result.success()
    }
}
