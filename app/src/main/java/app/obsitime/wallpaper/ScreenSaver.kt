package app.obsitime.wallpaper

import app.obsitime.data.Pyramid

import app.obsitime.data.Hm
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.dreams.DreamService
import android.text.format.DateFormat
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Saver
import app.obsitime.data.WallLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * ObsiTime as the phone's screen saver (Settings › Display › Screen saver): the clock, today's ring drawn by the
 * wallpaper's own code, what runs and the next block. Dark and dim; everything drifts a few pixels each minute so
 * nothing burns in. Android starts it while charging or docked; a touch ends it. Reads the tracker only.
 */
class TimeDream : DreamService() {
    private var view: SaverView? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false
        val app = application as? ObsiTimeApp
        // Turned off in Settings › Screens: end at once, so the phone does what it does with no screen saver.
        if (app == null || !app.phone.value.saverOn) { finish(); return }
        view = SaverView(this).also { setContentView(it) }
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        view?.start()
    }

    override fun onDreamingStopped() {
        view?.stop()
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        view?.stop()
        view = null
        super.onDetachedFromWindow()
    }
}

/** The screen saver in the app, full screen: Settings › Screens › Preview. Any touch closes it, as on the phone. */
class SaverPreviewActivity : Activity() {
    private var view: SaverView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = SaverView(this).also {
            it.setOnClickListener { finish() }
            setContentView(it)
        }
        hideBars()
    }

    private fun hideBars() = runCatching {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let { c ->
                c.hide(WindowInsets.Type.systemBars())
                c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) { finish(); return true }
        return super.dispatchTouchEvent(ev)
    }

    override fun onStart() { super.onStart(); view?.start() }
    override fun onStop() { view?.stop(); super.onStop() }
}

/** The phone's own screen saver pages, and whether ObsiTime is the one picked there. */
object SaverSystem {
    fun component(context: Context) = ComponentName(context, TimeDream::class.java)

    /** The phone's screen saver settings; the display settings where that page is missing. */
    fun openSettings(context: Context) {
        val dream = Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val display = Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val all = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(dream) }
            .recoverCatching { context.startActivity(display) }
            .recoverCatching { context.startActivity(all) }
    }

    fun preview(context: Context) {
        runCatching { context.startActivity(Intent(context, SaverPreviewActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /**
     * True when ObsiTime is the screen saver picked in the phone's settings, false when another is, null when the
     * phone does not say (newer Android keeps it private). Only a hint for the row's words.
     */
    fun picked(context: Context): Boolean? = runCatching {
        val v = Settings.Secure.getString(context.contentResolver, "screensaver_components") ?: return null
        v.split(',').any { ComponentName.unflattenFromString(it.trim()) == component(context) }
    }.getOrNull()
}

/**
 * Draws the screen saver. Redraws on the minute tick and when the tracker changes; no animation loop, so it costs
 * next to nothing on a charging phone.
 */
class SaverView(context: Context) : View(context) {
    private val app = context.applicationContext as ObsiTimeApp
    private val renderer = WallRenderer()
    private var scope: CoroutineScope? = null
    private var ticking = false
    private val bg = Color.BLACK
    private val fg = Color.WHITE

    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL); textAlign = Paint.Align.CENTER }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL); textAlign = Paint.Align.CENTER; letterSpacing = 0.04f }
    private val nextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER; letterSpacing = 0.02f }

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = invalidate()
    }

    init {
        setBackgroundColor(bg)
        contentDescription = "ObsiTime screen saver"
    }

    fun start() {
        if (scope != null) return
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        s.launch {
            combine(app.tracker.state, app.phone.state) { t, p -> t to p }.distinctUntilChanged().collect { invalidate() }
        }
        // Past midnight with the app closed: ask for the new day (cheap when nothing changed).
        runCatching { app.tracker.refreshIfOld(60_000L) }
        if (!ticking) {
            ticking = true
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(tick, f, Context.RECEIVER_NOT_EXPORTED) else context.registerReceiver(tick, f)
            }.onFailure { ticking = false }
        }
        invalidate()
    }

    fun stop() {
        scope?.cancel()
        scope = null
        if (ticking) { ticking = false; runCatching { context.unregisterReceiver(tick) } }
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    private fun a(c: Int, alpha: Float) = Color.argb((255 * alpha).toInt().coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        runCatching { paint(canvas, w, h) }
    }

    private fun paint(c: Canvas, w: Float, h: Float) {
        val p = app.phone.value
        val s = app.tracker.state.value
        val now = LocalDateTime.now()
        val minuteOfEpoch = System.currentTimeMillis() / 60_000L
        val short = minOf(w, h)
        val (dx, dy) = Saver.driftPx(minuteOfEpoch, short * 0.025f)
        val h24 = DateFormat.is24HourFormat(context)
        val clock = Saver.clock(now.hour * 60 + now.minute, h24)
        val date = runCatching {
            val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd")
            now.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
        }.getOrDefault("")
        c.save()
        c.translate(dx.toFloat(), dy.toFloat())
        val landscape = w > h * 1.1f
        if (Saver.clean(p.saverShow) == Saver.CLOCK) {
            clockPaint.textSize = short * 0.24f
            clockPaint.color = a(fg, 0.62f)
            datePaint.textSize = short * 0.045f
            datePaint.color = a(fg, 0.40f)
            val cy = h / 2f
            c.drawText(clock, w / 2f, cy + clockPaint.textSize * 0.32f, clockPaint)
            c.drawText(date, w / 2f, cy + clockPaint.textSize * 0.32f + datePaint.textSize * 2.2f, datePaint)
            c.restore()
            return
        }
        val model = WallSource.model(s)
        val colour = WallSource.colourer(context, s, bg)
        val show = WallLayout.Show(plan = true, running = true, name = true, alpha = 0.62f)
        val next = Saver.nextLine(model.plan, model.nowMin) { Hm.of(it, h24) }
        val ring: WallLayout.Ring
        val textX: Float
        val clockY: Float
        if (landscape) {
            val r = minOf(h * 0.30f, w * 0.18f)
            ring = WallLayout.Ring(w * 0.68f, h / 2f, r, r * 0.075f)
            textX = w * 0.30f
            clockPaint.textSize = minOf(h * 0.22f, w * 0.13f)
            clockY = h / 2f
        } else {
            val r = w * 0.27f
            ring = WallLayout.Ring(w / 2f, h * 0.54f, r, r * 0.075f)
            textX = w / 2f
            clockPaint.textSize = w * 0.20f
            clockY = h * 0.22f
        }
        clockPaint.color = a(fg, 0.62f)
        datePaint.textSize = short * 0.040f
        datePaint.color = a(fg, 0.40f)
        nextPaint.textSize = short * 0.038f
        nextPaint.color = a(fg, 0.48f)
        c.drawText(clock, textX, clockY, clockPaint)
        c.drawText(date, textX, clockY + datePaint.textSize * 2.0f, datePaint)
        renderer.ring(c, model, show, fg, bg, colour, ring)
        val y = if (landscape) clockY + datePaint.textSize * 2.0f + nextPaint.textSize * 2.4f else ring.cy + ring.r * WallLayout.RING_REACH + nextPaint.textSize * 2.6f
        if (next != null) c.drawText(next, textX, y, nextPaint)
        // The one thing, under the next block (or in its place), so a glance at the charging phone says it.
        Pyramid.screenLine(s.oneThing, s.oneThingAuto, p.screensOneThing)?.let { t ->
            c.drawText(t, textX, if (next != null) y + nextPaint.textSize * 1.9f else y, nextPaint)
        }
        c.restore()
    }
}
