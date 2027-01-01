package app.obsitime.wallpaper

import app.obsitime.data.Pyramid

import app.obsitime.data.DayStart
import android.app.KeyguardManager
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Build
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import app.obsitime.data.WallLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * ObsiTime as the phone's wallpaper: today as a calm ring (or bar), what you tracked in path colours over a faint
 * plan, a dot for now, and what runs. Battery first: no animation loop. It draws when it comes into view, on the
 * minute tick while in view, and when the tracker's state or the wallpaper settings change. Reads the tracker's
 * state only; it never reads the vault itself and never writes.
 */
class TimeWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = TimeEngine()

    inner class TimeEngine : Engine() {
        private val app = WallSource.app(this@TimeWallpaper)
        private val renderer = WallRenderer()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var visible = false
        private var dirty = true
        private var ticking = false
        /** The background the system's colours were last given, so they change only when it does. */
        private var toldBg = 0

        private val tick = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = draw()
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            // Touches go to the launcher; the wallpaper has nothing to tap.
            setTouchEventsEnabled(false)
            toldBg = WallSource.background(this@TimeWallpaper, app.phone.value)
            scope.launch {
                combine(app.tracker.state, app.phone.state) { s, p -> s to p }
                    .distinctUntilChanged()
                    .collect { (_, p) ->
                        val bg = WallSource.background(this@TimeWallpaper, p)
                        if (bg != toldBg) { toldBg = bg; notifyColorsChanged() }
                        if (visible) draw() else dirty = true
                    }
            }
        }

        override fun onDestroy() {
            stopTicking()
            scope.cancel()
            super.onDestroy()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) {
                startTicking()
                // The phone may have switched light and dark while out of view.
                val bg = WallSource.background(this@TimeWallpaper, app.phone.value)
                if (bg != toldBg) { toldBg = bg; notifyColorsChanged() }
                // Past midnight with the app closed: ask for the new day (at most once a minute; cheap when nothing changed).
                if (app.tracker.state.value.today?.date != DayStart.today(java.time.LocalDateTime.now())) app.tracker.refreshIfOld(60_000L)
                draw()
            } else stopTicking()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            draw()
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            draw()
        }

        /** The system's colours (Material You, the clock's colour) from the background, never from what runs. */
        override fun onComputeColors(): WallpaperColors {
            val bg = WallSource.background(this@TimeWallpaper, app.phone.value)
            val dark = WallLayout.isDark(bg)
            // Obsi purple as the second colour, so a black or grey background still gives a gentle accent.
            val second = Color.valueOf(if (dark) 0xFF8B7BD8.toInt() else 0xFF6E56CF.toInt())
            return if (Build.VERSION.SDK_INT >= 31) {
                val hints = if (dark) WallpaperColors.HINT_SUPPORTS_DARK_THEME else WallpaperColors.HINT_SUPPORTS_DARK_TEXT
                WallpaperColors(Color.valueOf(bg), second, null, hints)
            } else WallpaperColors(Color.valueOf(bg), second, null)
        }

        /** Only the lock screen shows it, or the phone is locked now. */
        private fun locked(): Boolean {
            if (Build.VERSION.SDK_INT >= 34 && wallpaperFlags == WallpaperManager.FLAG_LOCK) return true
            return getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        }

        private fun startTicking() {
            if (ticking) return
            ticking = true
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                // Unlocked: the lock screen's quieter look gives way to the home screen's.
                addAction(Intent.ACTION_USER_PRESENT)
            }
            // System broadcasts only; nothing else can send to it.
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(tick, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(tick, f)
        }

        private fun stopTicking() {
            if (!ticking) return
            ticking = false
            runCatching { unregisterReceiver(tick) }
        }

        private fun draw() {
            if (!visible) { dirty = true; return }
            dirty = false
            val holder = surfaceHolder ?: return
            val frame = holder.surfaceFrame
            if (frame.width() <= 0 || frame.height() <= 0) return
            val s = app.tracker.state.value
            val p = app.phone.value
            val bg = WallSource.background(this@TimeWallpaper, p)
            val lockedNow = locked()
            val show = WallLayout.show(p.wallPlan, p.wallRunning, p.wallDimLock, p.privateLock, lockedNow)
            val canvas = runCatching { holder.lockHardwareCanvas() }.getOrNull() ?: runCatching { holder.lockCanvas() }.getOrNull() ?: return
            try {
                renderer.draw(canvas, frame.width().toFloat(), frame.height().toFloat(), WallSource.model(s), show, p.wallStyle, bg, WallSource.colourer(this@TimeWallpaper, s, bg), p.wallSize, p.wallPos, lockedNow,
                    oneThing = Pyramid.screenLine(s.oneThing, s.oneThingAuto, p.screensOneThing && !(lockedNow && p.privateLock)))
            } finally {
                runCatching { holder.unlockCanvasAndPost(canvas) }
            }
        }
    }
}
