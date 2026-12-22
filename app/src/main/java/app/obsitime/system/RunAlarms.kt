package app.obsitime.system

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.notify.TimeLinks
import app.obsi.core.time.notify.TimeNotifications
import app.obsitime.ObsiTimeApp
import app.obsitime.ui.MainActivity
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Two quiet alarms about what runs now (brief "From the market comparison"):
 *
 * - **Left running**: once a run passes [hours] (3 by default), one calm notification, "Still School? 3h 12m",
 *   with **Stop at 15:40** (when the screen last went dark before the quiet stretch) and **Keep**. Keep means no
 *   more asking about this entry. On by default; off in [setOn].
 * - **Focus**: "Start for 25 min" sets one ping when the time is up. The entry keeps running until Stop.
 *
 * Both are inexact `setAndAllowWhileIdle` alarms, like the app's others: no exact alarms, no wake locks.
 * Needs in AndroidManifest.xml: `<receiver android:name=".system.RunAlarms" android:exported="false" />`.
 */
class RunAlarms : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val id = intent.getStringExtra(EXTRA_ID).orEmpty()
        when (intent.action) {
            ACTION_DISMISS_FOCUS -> NotificationManagerCompat.from(app).cancel(NOTE_FOCUS)
            ACTION_KEEP -> {
                prefs(app).edit().putString(KEPT, id).apply()
                NotificationManagerCompat.from(app).cancel(NOTE_LEFT)
            }
            ACTION_LEFT, ACTION_FOCUS, ACTION_STOP_AT -> {
                val done = goAsync()
                app.tracker.scope.launch {
                    try {
                        withTimeoutOrNull(9_000) {
                            app.tracker.refreshSync()
                            val run = app.tracker.state.value.running
                            if (run == null || run.id != id) {
                                NotificationManagerCompat.from(app).cancel(if (intent.action == ACTION_FOCUS) NOTE_FOCUS else NOTE_LEFT)
                                return@withTimeoutOrNull
                            }
                            when (intent.action) {
                                ACTION_LEFT -> left(app)
                                ACTION_FOCUS -> focusUp(app, intent.getIntExtra(EXTRA_MINUTES, 0))
                                else -> {
                                    NotificationManagerCompat.from(app).cancel(NOTE_LEFT)
                                    NotificationManagerCompat.from(app).cancel(NOTE_FOCUS)
                                    val at = intent.getLongExtra(EXTRA_AT, 0L)
                                    val time = if (at > 0) LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()) else LocalDateTime.now()
                                    app.tracker.stopAtNow(time)
                                }
                            }
                        }
                    } finally { done.finish() }
                }
            }
        }
    }

    companion object {
        const val ACTION_LEFT = "app.obsitime.alarm.LEFT_RUNNING"
        const val ACTION_FOCUS = "app.obsitime.alarm.FOCUS"
        const val ACTION_KEEP = "app.obsitime.action.KEEP_RUNNING"
        const val ACTION_STOP_AT = "app.obsitime.action.STOP_AT"
        private const val ACTION_DISMISS_FOCUS = "app.obsitime.action.DISMISS_FOCUS"
        private const val EXTRA_ID = "id"
        private const val EXTRA_MINUTES = "minutes"
        private const val EXTRA_AT = "at"
        const val CHANNEL = "left-running"
        private const val NOTE_LEFT = 7301
        private const val NOTE_FOCUS = 7302
        private const val PREFS = "run-alarms"
        private const val ON = "left-on"
        private const val HOURS = "left-hours"
        private const val KEPT = "kept"
        private const val ARMED = "armed"
        private const val SCREEN = "screen"

        /** A quiet stretch must be this long for its start to be offered as the stop time. */
        private const val QUIET_MS = 45 * 60_000L

        private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun isOn(c: Context): Boolean = prefs(c).getBoolean(ON, true)
        fun hours(c: Context): Int = prefs(c).getInt(HOURS, 3)

        /** Turns Left running on or off, and sets after how many hours it asks (1 to 12). */
        fun setOn(c: Context, on: Boolean, hours: Int = hours(c)) {
            prefs(c).edit().putBoolean(ON, on).putInt(HOURS, hours.coerceIn(1, 12)).remove(ARMED).apply()
            if (!on) cancel(c, ACTION_LEFT)
        }

        private fun pi(c: Context, action: String, id: String, extra: Intent.() -> Unit = {}, create: Boolean = true): PendingIntent? {
            val i = Intent(c, RunAlarms::class.java).setAction(action).putExtra(EXTRA_ID, id).apply(extra)
            val flags = PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
            return PendingIntent.getBroadcast(c, action.hashCode(), i, flags)
        }

        private fun set(c: Context, p: PendingIntent, atMs: Long) {
            val am = c.getSystemService(AlarmManager::class.java) ?: return
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, p) }
        }

        private fun cancel(c: Context, action: String) {
            val am = c.getSystemService(AlarmManager::class.java) ?: return
            pi(c, action, "", create = false)?.let { am.cancel(it); it.cancel() }
        }

        /**
         * Called whenever the running entry is known (after every change): arms the Left running check for this
         * run once, or clears it when nothing runs. Cheap to call often: it does nothing when already armed.
         */
        fun follow(c: Context, runId: String?, startMs: Long) {
            val p = prefs(c)
            if (runId == null) {
                if (p.getString(ARMED, null) != null) { cancel(c, ACTION_LEFT); p.edit().remove(ARMED).apply() }
                NotificationManagerCompat.from(c).cancel(NOTE_LEFT)
                cancel(c, ACTION_FOCUS)
                return
            }
            // A new run: "Still School?" was about the one before, so it goes.
            if (p.getString(ARMED, null)?.startsWith("$runId@") == false) NotificationManagerCompat.from(c).cancel(NOTE_LEFT)
            if (!isOn(c) || p.getString(KEPT, null) == runId) return
            val key = "$runId@${hours(c)}"
            if (p.getString(ARMED, null) == key) return
            val at = maxOf(System.currentTimeMillis() + 60_000L, startMs + hours(c) * 3_600_000L)
            pi(c, ACTION_LEFT, runId)?.let { set(c, it, at) }
            p.edit().putString(ARMED, key).apply()
        }

        /** "Start for 25 min": one ping after [minutes] if [runId] still runs. */
        fun focus(c: Context, runId: String, minutes: Int) {
            if (minutes <= 0) return
            pi(c, ACTION_FOCUS, runId, { putExtra(EXTRA_MINUTES, minutes) })?.let { set(c, it, System.currentTimeMillis() + minutes * 60_000L) }
        }

        /** Made each time before posting (cheap). With Do Not Disturb access it may also pass DND (see DndPass). */
        fun ensureChannel(c: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = c.getSystemService(NotificationManager::class.java) ?: return
            val dnd = DndPass.hasAccess(c)
            if (nm.getNotificationChannel(CHANNEL) != null && !dnd) return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Left running and focus", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "A timer that ran for hours, and the end of a focus stretch"
                    group = "time"
                    if (dnd) setBypassDnd(true)
                },
            )
        }

        private fun channel(c: Context) = ensureChannel(c)

        /** Opens the app on today, where the running block is. */
        private fun open(c: Context): PendingIntent =
            TimeNotifications.activity(c, MainActivity::class.java, NOTE_LEFT) { putString(TimeLinks.EXTRA_OPEN, TimeLinks.OPEN_TODAY) }

        /** "Still School? 3h 12m" with Stop at … and Keep. */
        private fun left(app: ObsiTimeApp) {
            val s = app.tracker.state.value
            val run = s.running ?: return
            if (prefs(app).getString(KEPT, null) == run.id) return
            channel(app)
            val minutes = ((System.currentTimeMillis() - s.runningStartMs) / 60_000L).toInt()
            val dark = quietSince(app, s.runningStartMs)
            val stopAt = pi(app, ACTION_STOP_AT, run.id, { putExtra(EXTRA_AT, dark ?: 0L) })
            val stopLabel = dark?.let { "Stop at " + TimeDates.hhmm(LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()).let { t -> t.hour * 60 + t.minute }) } ?: "Stop now"
            val name = TimePaths.leafOf(run.shown).ifEmpty { run.shown }
            val n = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(app.targets.smallIcon)
                .setColor(TimeNotifications.accent(app))
                .setContentTitle("Still $name?")
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentText(TimeDates.duration(minutes) + " so far")
                .setContentIntent(open(app))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .addAction(0, stopLabel, stopAt)
                .addAction(0, "Keep", pi(app, ACTION_KEEP, run.id))
                .build()
            runCatching { NotificationManagerCompat.from(app).notify(NOTE_LEFT, n) }
        }

        /** One ping: "25 min of Math is up". */
        private fun focusUp(app: ObsiTimeApp, minutes: Int) {
            val run = app.tracker.state.value.running ?: return
            channel(app)
            val name = TimePaths.leafOf(run.shown).ifEmpty { run.shown }
            // Its own request codes, so these never overwrite the Stop at … of Left running.
            val stopNow = PendingIntent.getBroadcast(
                app, NOTE_FOCUS,
                Intent(app, RunAlarms::class.java).setAction(ACTION_STOP_AT).putExtra(EXTRA_ID, run.id).putExtra(EXTRA_AT, 0L),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val keep = PendingIntent.getBroadcast(
                app, NOTE_FOCUS + 1,
                Intent(app, RunAlarms::class.java).setAction(ACTION_DISMISS_FOCUS),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(app.targets.smallIcon)
                .setColor(TimeNotifications.accent(app))
                .setContentTitle("$minutes min of $name is up")
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentText("It keeps running until you stop it.")
                .setContentIntent(open(app))
                .setAutoCancel(true)
                .addAction(0, "Stop", stopNow)
                .addAction(0, "Keep going", keep)
                .build()
            runCatching { NotificationManagerCompat.from(app).notify(NOTE_FOCUS, n) }
        }

        // ------------------------------------------------------------ When the screen went dark

        /**
         * Notes when the screen goes on and off while the app runs, so Left running can offer the moment you put the
         * phone down. A dynamic receiver: nothing runs for it when the app is not alive, and nothing is kept but
         * the last few times.
         */
        fun watchScreen(app: Context) {
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    val p = prefs(c)
                    val list = p.getString(SCREEN, "").orEmpty().split(',').filter { it.isNotEmpty() }.takeLast(40)
                    val mark = (if (i.action == Intent.ACTION_SCREEN_OFF) "d" else "u") + System.currentTimeMillis()
                    p.edit().putString(SCREEN, (list + mark).joinToString(",")).apply()
                }
            }
            val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) }
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(r, f)
            }
        }

        private fun quietSince(c: Context, afterMs: Long): Long? {
            val marks = prefs(c).getString(SCREEN, "").orEmpty().split(',').filter { it.length > 1 }
                .mapNotNull { m -> m.drop(1).toLongOrNull()?.let { (m[0] == 'd') to it } }
            return ScreenMarks.quietStart(marks, afterMs, System.currentTimeMillis(), QUIET_MS)
        }
    }
}

/** The screen on/off arithmetic of Left running, apart so it can be tested. */
object ScreenMarks {
    /**
     * The start of the latest stretch of at least [quietMs] with the screen off, after [afterMs]. [marks] are
     * (wentDark, time) in time order; a stretch still going at [nowMs] counts up to now. Null when there is none.
     */
    fun quietStart(marks: List<Pair<Boolean, Long>>, afterMs: Long, nowMs: Long, quietMs: Long): Long? {
        var best: Long? = null
        var darkAt: Long? = null
        for ((dark, t) in marks.sortedBy { it.second }) {
            if (dark) { if (darkAt == null) darkAt = t }
            else {
                val d = darkAt
                if (d != null && d >= afterMs && t - d >= quietMs) best = d
                darkAt = null
            }
        }
        val d = darkAt
        if (d != null && d >= afterMs && nowMs - d >= quietMs) best = d
        return best
    }
}
