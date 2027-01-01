package app.obsitime.widget

import app.obsitime.data.Pyramid
import app.obsitime.system.PyramidNotice
import app.obsi.core.time.Now
import app.obsitime.data.DayStart
import app.obsitime.data.Hm
import app.obsitime.data.OffClock
import app.obsitime.data.GoalNow
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.widget.RemoteViewsCompat
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.notify.TimeActions
import app.obsitime.ObsiTimeApp
import app.obsitime.R
import app.obsitime.data.TasksConfig
import app.obsitime.data.WidgetPicks
import app.obsitime.data.WidgetState
import app.obsitime.system.Alarms
import app.obsitime.system.TimeReceiver
import app.obsitime.ui.MainActivity
import app.obsitime.ui.EntryActivity
import app.obsitime.ui.PickActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The three widgets (design §5.3), drawn from the tracker's state with RemoteViews. Every tap is a broadcast to
 * [TimeReceiver], which writes and redraws: no app opens, nothing polls. The times tick by themselves
 * (Chronometer). Colours follow the wallpaper on Android 12+ and the corners match the launcher's.
 */
object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun ids(context: Context, cls: Class<*>): IntArray =
        runCatching { AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, cls)) }.getOrNull() ?: IntArray(0)

    /** When the app last read the day note: the Tasks widget says "Updated 8:35". 0 before the first read. */
    @Volatile var readAt = 0L

    /** True while Refresh reads the day note: the widget shows a turning circle and "Updating…". */
    @Volatile var refreshing = false

    /** What the widget says while [refreshing]: "Syncing…" while GitSync pulls, then "Updating…". */
    @Volatile var refreshWord = "Updating…"

    /** Said after "Updated 7:40" when GitSync did not answer, so a stale list does not look fresh. */
    @Volatile var refreshNote = ""

    /** Asks the receiver to read the day note again (the Tasks widget's Refresh button). */
    const val REFRESH = "app.obsitime.action.REFRESH"

    /** The half-hour redraw, so Learn from me follows the clock ([WidgetPicks.nextTickMs]). */
    const val TICK = "app.obsitime.alarm.WIDGET_TICK"

    /** Redraws every ObsiTime widget. Cheap when there are none. */
    fun refreshAll(context: Context) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val m = AppWidgetManager.getInstance(app)
        val tasks = ids(app, TasksWidget::class.java)
        val nows = ids(app, NowWidget::class.java)
        tasks.forEach { drawTasks(app, m, it) }
        ids(app, OneTaskWidget::class.java).forEach { drawOne(app, m, it) }
        nows.forEach { drawNow(app, m, it) }
        armTick(app, tasks.isNotEmpty() || nows.isNotEmpty())
    }

    /**
     * Learn from me with a Tasks or Now widget out: draw again at the next :00 or :30. The alarm is inexact and
     * never wakes the phone, so it lands when the screen next comes on, which is when a widget can be seen. Each
     * redraw sets the next one; starts, stops and midnight redraw anyway. Recent and My pinned paths only change on
     * a tap, so they set none.
     */
    private fun armTick(app: ObsiTimeApp, shown: Boolean) {
        if (shown && WidgetPicks.of(app.phone.value.widgetPicks) == WidgetPicks.LEARN)
            Alarms.set(app, TICK, WidgetPicks.nextTickMs(System.currentTimeMillis(), java.time.ZoneId.systemDefault()), wake = false)
        else Alarms.cancel(app, TICK)
    }

    /**
     * What a tap just asked for, shown at once. Writing the daily note takes a few seconds; the widget does not
     * wait for it. [TimeReceiver] clears it when the write is done (or failed), and the real state is drawn.
     */
    private class Pending(val path: String?, val startMs: Long, val at: Long)
    @Volatile private var pending: Pending? = null

    /** Shows [path] running from now (null: nothing runs) on every widget, before the write lands. */
    fun preview(context: Context, path: String?) {
        // The daily note keeps whole minutes, so the clock starts on the minute and does not jump when the write lands.
        val now = System.currentTimeMillis()
        pending = Pending(path, now - now % 60_000L, SystemClock.elapsedRealtime())
        refreshAll(context)
    }

    /** The write is done: draw what is really there. */
    fun settled(context: Context) {
        if (pending == null) return
        pending = null
        refreshAll(context)
    }

    /** What runs and since when: the tap waiting to be written, else the tracker's state. */
    private fun running(s: app.obsitime.data.TrackState): Pair<String?, Long> {
        val p = pending?.takeIf { SystemClock.elapsedRealtime() - it.at < 20_000 }
        return if (p != null) p.path to p.startMs else s.running?.shown to s.runningStartMs
    }

    private const val IMMUTABLE = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun send(context: Context, code: Int, action: String, extras: Bundle.() -> Unit = {}): PendingIntent =
        PendingIntent.getBroadcast(context, code, Intent(context, TimeReceiver::class.java).setAction(action).putExtras(Bundle().apply(extras).apply { putString(TimeActions.EXTRA_FROM, "widget") }), IMMUTABLE)

    /** The entry sheet over the home screen: edit what runs ([EntryActivity.MODE_EDIT]) or stop it and say how it went. */
    private fun entry(context: Context, code: Int, mode: String): PendingIntent =
        PendingIntent.getActivity(context, code, EntryActivity.intent(context, mode).putExtra(TimeActions.EXTRA_FROM, "widget"), IMMUTABLE)

    private fun picker(context: Context, code: Int): PendingIntent =
        PendingIntent.getActivity(context, code, Intent(context, PickActivity::class.java).putExtra(TimeActions.EXTRA_FROM, "widget").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), IMMUTABLE)

    /** A path's colour, or the widget accent (which follows the wallpaper). */
    private fun colour(context: Context, path: String, rows: Map<String, PathRow>): Int {
        val hex = TimePaths.colourOf(path, rows)
        return if (hex.isEmpty()) context.getColor(R.color.ot_widget_accent) else runCatching { android.graphics.Color.parseColor(hex) }.getOrDefault(context.getColor(R.color.ot_widget_accent))
    }

    /** The Chronometer base for a start time: Android counts from it by itself. */
    private fun base(startMs: Long) = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - startMs).coerceAtLeast(0)

    // ------------------------------------------------------------ Tasks

    fun drawTasks(app: ObsiTimeApp, m: AppWidgetManager, wid: Int) {
        val views = if (Build.VERSION.SDK_INT >= 31) RemoteViews(
            mapOf(SizeF(110f, 110f) to tasks(app, wid, narrow = true), SizeF(250f, 110f) to tasks(app, wid, narrow = false)),
        ) else tasks(app, wid, narrow = width(m, wid) in 1..249)
        runCatching { m.updateAppWidget(wid, views) }
    }

    private fun width(m: AppWidgetManager, wid: Int) =
        runCatching { m.getAppWidgetOptions(wid).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) }.getOrDefault(0)

    private fun tasks(app: ObsiTimeApp, wid: Int, narrow: Boolean): RemoteViews {
        val s = app.tracker.state.value
        val p = app.phone.value
        val v = RemoteViews(app.packageName, R.layout.ot_widget_tasks)
        val (run, runStart) = running(s)
        val now = System.currentTimeMillis()
        val rate = pending == null && WidgetState.showRate(p.lastStop, now, s.today)
        // A switch keeps what runs on top, with Stop; the question for the last stop sits under it.
        v.setViewVisibility(R.id.ot_running, if (run != null) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.ot_rate, if (rate) View.VISIBLE else View.GONE)
        val config = p.tasks[wid] ?: TasksConfig()
        v.setViewVisibility(R.id.ot_start, if (run == null && !rate && config.showStart) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.ot_footer, if (config.showFooter) View.VISIBLE else View.GONE)
        if (run != null) {
            v.setTextViewText(R.id.ot_running_path, run)
            // The goal of what runs beside its clock, in words that stay true while it runs ("1h goal at 10:35").
            val goal = s.running?.takeIf { it.shown == run }?.let { r ->
                runCatching { GoalNow.runningLine(r, s.rows, s.today, app.tracker.weekSoFar(), s.runningStartMs) }.getOrNull()
            }
            v.setChronometer(R.id.ot_running_time, base(runStart), goal?.let { "%s · " + it.replace("%", "%%") }, true)
            v.setInt(R.id.ot_running_dot, "setColorFilter", colour(app, run, s.rows))
            // Stop stops right here, like a tap in the list switches: no app opens. "How was it?" then shows in
            // the widget. The row opens the entry for tags and a note.
            v.setOnClickPendingIntent(R.id.ot_running_stop, send(app, WidgetState.code(wid, 1), TimeActions.STOP))
            v.setOnClickPendingIntent(R.id.ot_running, entry(app, WidgetState.code(wid, 2), EntryActivity.MODE_EDIT))
            v.setContentDescription(R.id.ot_running, "Tracking $run. Tap to add tags or a note.")
            // A daily task on what runs: ticked right here, like Stop.
            val task = runCatching { Pyramid.forRunning(s.todayTasks, run)?.task?.name }.getOrNull()
            v.setViewVisibility(R.id.ot_running_task, if (task != null) View.VISIBLE else View.GONE)
            if (task != null) {
                val label = PyramidNotice.doneLabel(task)
                v.setTextViewText(R.id.ot_running_task, label)
                v.setContentDescription(R.id.ot_running_task, label)
                v.setOnClickPendingIntent(R.id.ot_running_task, PyramidNotice.taskDone(app, TimeReceiver::class.java, task))
            }
        }
        v.setOnClickPendingIntent(R.id.ot_start, picker(app, WidgetState.code(wid, 3)))
        // An empty part of the widget and the "Updated" line open the app; Refresh reads the day note again.
        val openApp = PendingIntent.getActivity(app, WidgetState.code(wid, 9), Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), IMMUTABLE)
        v.setOnClickPendingIntent(android.R.id.background, openApp)
        v.setOnClickPendingIntent(R.id.ot_updated, openApp)
        v.setOnClickPendingIntent(R.id.ot_list_empty, openApp)
        v.setViewVisibility(R.id.ot_refresh, if (refreshing) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.ot_refreshing, if (refreshing) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.ot_updated, if (refreshing) refreshWord else if (readAt > 0) refreshNote + "Updated " + java.time.Instant.ofEpochMilli(readAt).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { Hm.of(it.hour * 60 + it.minute) } else "Open ObsiTime")
        v.setOnClickPendingIntent(R.id.ot_refresh, PendingIntent.getBroadcast(app, WidgetState.code(wid, 10), Intent(app, TimeReceiver::class.java).setAction(REFRESH), IMMUTABLE))
        if (rate) {
            val last = p.lastStop!!
            v.setTextViewText(R.id.ot_rate_title, if (narrow) "How was it?" else "${TimePaths.leafOf(last.path)} · How was it?")
            listOf(R.id.ot_rate_bad to TimeActions.BAD, R.id.ot_rate_ok to TimeActions.OK, R.id.ot_rate_good to TimeActions.GOOD).forEachIndexed { i, (id, r) ->
                v.setOnClickPendingIntent(id, send(app, WidgetState.code(wid, 4 + i), TimeActions.RATE) {
                    putString(TimeActions.EXTRA_DATE, last.date)
                    putString(TimeActions.EXTRA_ID, last.id)
                    putString(TimeActions.EXTRA_RATING, r.toString())
                    putString(TimeActions.EXTRA_FROM, "widget")
                })
            }
            // Gone again in 2 minutes (an inexact alarm that does not wake the phone).
            WidgetState.rateEndsAt(p.lastStop, now, s.today)?.let { Alarms.set(app, TimeActions.ALARM_WIDGET, it + 1_000, wake = false) }
        }
        drawStrip(app, v, wid, narrow, config.showStrip)
        val archived = s.rows.filterValues { it.archived }.keys
        val top = runCatching { app.tracker.widgetPicks() }.getOrDefault(emptyList())
        val rows = WidgetState.tasks(config, p.favourites, s.recents, s.known, run, archived, s.lastUsed, top)
        val items = RemoteViewsCompat.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
        rows.forEach { r ->
            val row = RemoteViews(app.packageName, R.layout.ot_widget_task_row)
            row.setTextViewText(R.id.ot_row_label, r.label)
            row.setTextViewText(R.id.ot_row_parent, r.parent)
            row.setViewVisibility(R.id.ot_row_parent, if (narrow || r.parent.isEmpty()) View.GONE else View.VISIBLE)
            row.setInt(R.id.ot_row_dot, "setColorFilter", colour(app, r.path, s.rows))
            row.setContentDescription(R.id.ot_row, if (r.running) "${r.path}, running" else "Start ${r.path}")
            row.setOnClickFillInIntent(R.id.ot_row, Intent().putExtra(TimeActions.EXTRA_PATH, r.path))
            items.addItem(TimePaths.keyOf(r.path).hashCode().toLong(), row)
        }
        RemoteViewsCompat.setRemoteAdapter(app, v, wid, R.id.ot_list, items.build())
        v.setEmptyView(R.id.ot_list, R.id.ot_list_empty)
        // The list's rows fill in the path; the template must be mutable for that.
        val template = PendingIntent.getBroadcast(
            app, WidgetState.code(wid, 8),
            Intent(app, TimeReceiver::class.java).setAction(TimeActions.START).putExtra(TimeActions.EXTRA_FROM, "widget"),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
        )
        v.setPendingIntentTemplate(R.id.ot_list, template)
        return v
    }

    /** Today's strip on a wide Tasks widget, only once something was tracked today. */
    private fun drawStrip(app: ObsiTimeApp, v: RemoteViews, wid: Int, narrow: Boolean, wanted: Boolean = true) {
        val s = app.tracker.state.value
        val day = s.today
        val show = wanted && !narrow && day != null && (day.total > 0 || s.running != null)
        v.setViewVisibility(R.id.ot_strip, if (show) View.VISIBLE else View.GONE)
        if (!show || day == null) return
        val dm = app.resources.displayMetrics
        val opts = runCatching { AppWidgetManager.getInstance(app).getAppWidgetOptions(wid) }.getOrNull()
        val wDp = (opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0) ?: 0).takeIf { it > 0 } ?: 250
        val wPx = ((wDp - 20) * dm.density).toInt().coerceIn(40, 1600)
        val hPx = (6 * dm.density).toInt().coerceAtLeast(3)
        val nowMin = DayStart.point(Now(day.date, TimeDates.minuteOf(java.time.LocalDateTime.now()))).minute
        val bmp = WidgetStrip.draw(WidgetStrip.parts(day, nowMin), wPx, hPx, app.getColor(R.color.ot_widget_pill)) { colour(app, it, s.rows).let { c -> if (s.clock.isOff(it)) OffClock.quiet(c) else c } }
        v.setImageViewBitmap(R.id.ot_strip, bmp)
        v.setContentDescription(R.id.ot_strip, "Today, ${TimeDates.duration(day.total)} tracked")
    }

    // ------------------------------------------------------------ One task

    fun drawOne(app: ObsiTimeApp, m: AppWidgetManager, wid: Int) {
        val s = app.tracker.state.value
        val path = app.phone.value.oneTask[wid]
        val v = RemoteViews(app.packageName, R.layout.ot_widget_one)
        if (path == null) {
            v.setTextViewText(R.id.ot_one_label, "Pick")
            v.setViewVisibility(R.id.ot_one_time, View.GONE)
            v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(
                app, WidgetState.code(wid, 0),
                Intent(app, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), IMMUTABLE,
            ))
        } else {
            val (runPath, runStart) = running(s)
            val one = WidgetState.oneTask(path, runPath)
            v.setTextViewText(R.id.ot_one_label, one.label)
            v.setInt(R.id.ot_one_dot, "setColorFilter", colour(app, path, s.rows))
            v.setInt(android.R.id.background, "setBackgroundResource", if (one.running) R.drawable.ot_widget_running else R.drawable.ot_widget_bg)
            v.setViewVisibility(R.id.ot_one_time, if (one.running) View.VISIBLE else View.GONE)
            if (one.running) v.setChronometer(R.id.ot_one_time, base(runStart), null, true)
            v.setContentDescription(android.R.id.background, if (one.running) "Stop $path" else "Start $path")
            v.setOnClickPendingIntent(android.R.id.background, send(app, WidgetState.code(wid, 1), TimeActions.TOGGLE) { putString(TimeActions.EXTRA_PATH, path) })
        }
        runCatching { m.updateAppWidget(wid, v) }
    }

    // ------------------------------------------------------------ Now

    /**
     * The Now widget: 2×1 is what runs (or Start…); made taller it adds four paths to start or switch to with one
     * tap, right on the home screen. Both sizes are handed over at once on Android 12+, so a resize never waits.
     */
    fun drawNow(app: ObsiTimeApp, m: AppWidgetManager, wid: Int) {
        val views = if (Build.VERSION.SDK_INT >= 31) RemoteViews(
            mapOf(SizeF(110f, 40f) to now(app, wid, tall = false), SizeF(110f, 100f) to now(app, wid, tall = true)),
        ) else now(app, wid, tall = height(m, wid) >= 100)
        runCatching { m.updateAppWidget(wid, views) }
    }

    private fun height(m: AppWidgetManager, wid: Int) =
        runCatching { m.getAppWidgetOptions(wid).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) }.getOrDefault(0)

    private fun now(app: ObsiTimeApp, wid: Int, tall: Boolean): RemoteViews {
        val s = app.tracker.state.value
        val (runPath, runStart) = running(s)
        val n = WidgetState.now(runPath, runStart)
        val v = RemoteViews(app.packageName, if (tall) R.layout.ot_widget_now_tall else R.layout.ot_widget_now)
        if (tall) {
            val archived = s.rows.filterValues { it.archived }.keys
            val top = runCatching { app.tracker.widgetPicks() }.getOrDefault(emptyList())
            val quick = WidgetState.quick(app.phone.value.favourites, s.next, s.recents, runPath, archived, mode = app.phone.value.widgetPicks, top = top)
            val ids = listOf(R.id.ot_now_q1, R.id.ot_now_q2, R.id.ot_now_q3, R.id.ot_now_q4)
            v.setViewVisibility(R.id.ot_now_quick, if (quick.isEmpty()) View.GONE else View.VISIBLE)
            ids.forEachIndexed { i, id ->
                val p = quick.getOrNull(i)
                v.setViewVisibility(id, if (p == null) View.INVISIBLE else View.VISIBLE)
                if (p != null) {
                    v.setTextViewText(id, TimePaths.leafOf(p).ifEmpty { p })
                    v.setContentDescription(id, if (runPath != null) "Switch to $p" else "Start $p")
                    v.setOnClickPendingIntent(id, send(app, WidgetState.code(wid, 4 + i), TimeActions.START) { putString(TimeActions.EXTRA_PATH, p) })
                }
            }
        }
        v.setTextViewText(R.id.ot_now_path, n.label)
        if (n.path != null) {
            v.setViewVisibility(R.id.ot_now_time, View.VISIBLE)
            v.setViewVisibility(R.id.ot_now_stop, View.VISIBLE)
            v.setViewVisibility(R.id.ot_now_dot, View.VISIBLE)
            v.setChronometer(R.id.ot_now_time, base(n.startMs), null, true)
            v.setInt(R.id.ot_now_dot, "setColorFilter", colour(app, n.path, s.rows))
            v.setOnClickPendingIntent(R.id.ot_now_stop, send(app, WidgetState.code(wid, 1), TimeActions.STOP))
            v.setOnClickPendingIntent(R.id.ot_now_body, entry(app, WidgetState.code(wid, 2), EntryActivity.MODE_EDIT))
        } else {
            v.setViewVisibility(R.id.ot_now_time, View.GONE)
            v.setViewVisibility(R.id.ot_now_stop, View.GONE)
            v.setViewVisibility(R.id.ot_now_dot, View.GONE)
            v.setOnClickPendingIntent(android.R.id.background, picker(app, WidgetState.code(wid, 3)))
            v.setOnClickPendingIntent(R.id.ot_now_body, picker(app, WidgetState.code(wid, 3)))
        }
        return v
    }

    /** Draws once, holding the broadcast open until done (a closed app must finish its first frame). */
    fun async(provider: AppWidgetProvider, context: Context, block: (ObsiTimeApp) -> Unit) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val done = provider.goAsync()
        scope.launch {
            try {
                // The first draw after a restart reads the vault once, so the widget is never blank.
                if (!app.tracker.state.value.loaded) runCatching { app.tracker.load() }
                block(app)
            } finally { done.finish() }
        }
    }
}

class TasksWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        Widgets.async(this, context) { app -> ids.forEach { Widgets.drawTasks(app, manager, it) } }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.async(this, context) { app -> Widgets.drawTasks(app, manager, id) }

    override fun onDeleted(context: Context, ids: IntArray) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        app.phone.update { p -> p.copy(tasks = p.tasks - ids.toSet()) }
    }
}

class OneTaskWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        Widgets.async(this, context) { app -> ids.forEach { Widgets.drawOne(app, manager, it) } }

    override fun onDeleted(context: Context, ids: IntArray) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        app.phone.update { p -> p.copy(oneTask = p.oneTask - ids.toSet()) }
    }
}

class NowWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        Widgets.async(this, context) { app -> ids.forEach { Widgets.drawNow(app, manager, it) } }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.async(this, context) { app -> Widgets.drawNow(app, manager, id) }
}
