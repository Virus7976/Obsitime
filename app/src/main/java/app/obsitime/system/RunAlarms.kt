package app.obsitime.system

import app.obsitime.data.OffClock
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
import app.obsitime.data.GoalPing
import app.obsitime.data.NoticeWords
import app.obsitime.data.Plan
import app.obsitime.data.PlanNotice
import app.obsitime.notify.shared.Phrase
import app.obsi.core.notify.NoticeKit
import app.obsi.core.time.notify.TimeActions
import app.obsitime.data.UsualLength
import app.obsitime.ui.MainActivity
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Two quiet alarms about what runs now (brief "From the market comparison"):
 *
 * - **Left running**: once a run goes past what that path usually takes (see [UsualLength]; [hours], 3 by
 *   default, for a path with little history), one calm notification, "Still School? 3h 12m so far, usually 50m",
 *   with **Stop at 15:40** (when the screen last went dark before the quiet stretch, else the usual end),
 *   **Stop now** and **Keep**. Keep means no more asking about this entry. On by default; off in [setOn].
 * - **Focus**: "Start for 25 min" sets one ping when the time is up. The entry keeps running until Stop.
 * - **Goal reached**: one ping when what runs reaches today's goal or limit of its path (see [GoalPing]), with
 *   Stop and Keep going. On by default; off in [setGoalOn].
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
            ACTION_DISMISS_GOAL -> NotificationManagerCompat.from(app).cancel(NOTE_GOAL)
            ACTION_DISMISS_END -> NotificationManagerCompat.from(app).cancel(NOTE_END)
            ACTION_LEFT, ACTION_FOCUS, ACTION_STOP_AT, ACTION_GOAL -> {
                val done = goAsync()
                app.tracker.scope.launch {
                    try {
                        withTimeoutOrNull(9_000) {
                            app.tracker.refreshSync()
                            val run = app.tracker.state.value.running
                            if (run == null || run.id != id) {
                                NotificationManagerCompat.from(app).cancel(
                                    when (intent.action) { ACTION_FOCUS -> NOTE_FOCUS; ACTION_GOAL -> NOTE_GOAL; else -> NOTE_LEFT },
                                )
                                return@withTimeoutOrNull
                            }
                            // Off the clock (switched since the alarm was set): no "Still Sleep?" or goal card.
                            if (OffClock.current.isOff(run) && (intent.action == ACTION_LEFT || intent.action == ACTION_GOAL)) return@withTimeoutOrNull
                            when (intent.action) {
                                ACTION_LEFT -> left(app)
                                ACTION_GOAL -> goalUp(app)
                                ACTION_FOCUS -> focusUp(app, intent.getIntExtra(EXTRA_MINUTES, 0))
                                else -> {
                                    NotificationManagerCompat.from(app).cancel(NOTE_LEFT)
                                    NotificationManagerCompat.from(app).cancel(NOTE_FOCUS)
                                    NotificationManagerCompat.from(app).cancel(NOTE_GOAL)
                                    NotificationManagerCompat.from(app).cancel(NOTE_END)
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
        const val ACTION_GOAL = "app.obsitime.alarm.GOAL"
        private const val ACTION_DISMISS_GOAL = "app.obsitime.action.DISMISS_GOAL"
        private const val ACTION_DISMISS_END = "app.obsitime.action.DISMISS_END"
        private const val NOTE_END = TimeIds.BLOCK_END
        /** The goal moment last posted, "runId@minute", so the alarm and a block end never post it twice. */
        private const val GOAL_DONE = "goal-done"
        /** The block end last told, "date|minute", by its own card or folded into the goal notice. */
        private const val END_DONE = "end-done"
        private const val LAST_RUN = "last-run"
        private const val EXTRA_ID = "id"
        private const val EXTRA_MINUTES = "minutes"
        private const val EXTRA_AT = "at"
        const val CHANNEL = "left-running"
        private const val NOTE_LEFT = TimeIds.LEFT
        private const val NOTE_FOCUS = TimeIds.FOCUS
        private const val NOTE_GOAL = TimeIds.GOAL
        private const val GOAL_ON = "goal-on"
        private const val GOAL_ARMED = "goal-armed"
        private const val PREFS = "run-alarms"
        private const val ON = "left-on"
        private const val HOURS = "left-hours"
        private const val KEPT = "kept"
        /** The run "Still X?" was posted for: asked once, never again for that run (dismissed means dismissed). */
        private const val ASKED = "asked"
        private const val ARMED = "armed"
        private const val SCREEN = "screen"

        /** A quiet stretch must be this long for its start to be offered as the stop time. */
        private const val QUIET_MS = 45 * 60_000L

        private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun isOn(c: Context): Boolean = prefs(c).getBoolean(ON, true)
        fun hours(c: Context): Int = prefs(c).getInt(HOURS, 3)

        fun goalOn(c: Context): Boolean = prefs(c).getBoolean(GOAL_ON, true)

        /** Keep going was picked for [runId] (here or on the running card): no more asking about it. */
        fun kept(c: Context, runId: String): Boolean = prefs(c).getString(KEPT, null) == runId

        /** Keep going on the running card: the same as Keep on the notification, which goes too. */
        fun keep(c: Context, runId: String) {
            prefs(c).edit().putString(KEPT, runId).apply()
            NotificationManagerCompat.from(c).cancel(NOTE_LEFT)
        }

        /**
         * The best guess at when a long run really ended, in ms: when the screen went dark for a long stretch after
         * [startMs], else the start plus the path's usual length. Null when there is no better guess than now.
         */
        fun stopGuess(c: Context, startMs: Long, usual: UsualLength.Usual?, minutes: Int): Long? =
            quietSince(c, startMs) ?: UsualLength.usualEnd(usual, minutes)?.let { startMs + it * 60_000L }

        /** Turns the Goal reached ping on or off. */
        fun setGoalOn(c: Context, on: Boolean) {
            prefs(c).edit().putBoolean(GOAL_ON, on).remove(GOAL_ARMED).apply()
            if (!on) { cancel(c, ACTION_GOAL); NotificationManagerCompat.from(c).cancel(NOTE_GOAL) }
        }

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
        fun follow(c: Context, runId: String?, startMs: Long, usual: UsualLength.Usual? = null, goal: GoalPing.Ping? = null, offClock: Boolean = false) {
            val p = prefs(c)
            if (runId == null) {
                if (p.getString(ARMED, null) != null) { cancel(c, ACTION_LEFT); p.edit().remove(ARMED).apply() }
                if (p.getString(GOAL_ARMED, null) != null) { cancel(c, ACTION_GOAL); p.edit().remove(GOAL_ARMED).apply() }
                NotificationManagerCompat.from(c).cancel(NOTE_LEFT)
                NotificationManagerCompat.from(c).cancel(NOTE_GOAL)
                NotificationManagerCompat.from(c).cancel(NOTE_END)
                cancel(c, ACTION_FOCUS)
                return
            }
            // A new run: the block end and goal cards were about the one before.
            if (p.getString(LAST_RUN, null) != runId) {
                NotificationManagerCompat.from(c).cancel(NOTE_END)
                NotificationManagerCompat.from(c).cancel(NOTE_GOAL)
                p.edit().putString(LAST_RUN, runId).apply()
            }
            // Off the clock (sleep): no "Still Sleep?" and no goal card while it runs.
            if (offClock) {
                if (p.getString(ARMED, null) != null) { cancel(c, ACTION_LEFT); p.edit().remove(ARMED).apply() }
                if (p.getString(GOAL_ARMED, null) != null) { cancel(c, ACTION_GOAL); p.edit().remove(GOAL_ARMED).apply() }
                NotificationManagerCompat.from(c).cancel(NOTE_LEFT)
                NotificationManagerCompat.from(c).cancel(NOTE_GOAL)
                return
            }
            // Goal reached: armed for the moment this run reaches today's goal; moves when an edit moves it.
            if (goal == null || !goalOn(c)) {
                if (p.getString(GOAL_ARMED, null) != null) { cancel(c, ACTION_GOAL); p.edit().remove(GOAL_ARMED).apply() }
            } else {
                val goalKey = "$runId@${goal.atMs}"
                if (p.getString(GOAL_ARMED, null) != goalKey) {
                    pi(c, ACTION_GOAL, runId)?.let { set(c, it, goal.atMs) }
                    p.edit().putString(GOAL_ARMED, goalKey).apply()
                }
            }
            // A new run: "Still School?" was about the one before, so it goes.
            if (p.getString(ARMED, null)?.startsWith("$runId@") == false) NotificationManagerCompat.from(c).cancel(NOTE_LEFT)
            if (!isOn(c) || p.getString(KEPT, null) == runId || p.getString(ASKED, null) == runId) return
            // When to ask follows the path's own usual length; a changed answer (more history, a new setting) re-arms.
            val after = UsualLength.askAfter(usual, hours(c))
            val key = "$runId@$after"
            if (p.getString(ARMED, null) == key) return
            val at = maxOf(System.currentTimeMillis() + 60_000L, startMs + after * 60_000L)
            pi(c, ACTION_LEFT, runId)?.let { set(c, it, at) }
            p.edit().putString(ARMED, key).apply()
        }

        /** "Start for 25 min": one ping after [minutes] if [runId] still runs. */
        fun focus(c: Context, runId: String, minutes: Int) {
            if (minutes <= 0) return
            pi(c, ACTION_FOCUS, runId, { putExtra(EXTRA_MINUTES, minutes) })?.let { set(c, it, System.currentTimeMillis() + minutes * 60_000L) }
        }

        /** Made each time before posting (cheap). With Do Not Disturb access it may also pass DND (see DndPass). */
        fun ensureChannel(c: Context) = Notices.ensure(c)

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
            val usual = app.tracker.usualFor(run.shown)
            // The best guess at when it really ended: the phone put down, else the end of a usual run.
            val guess = stopGuess(app, s.runningStartMs, usual, minutes)
            val name = Notices.leaf(run.shown)
            val text = TimeDates.duration(minutes) + " so far" + (usual?.let { ", usually " + TimeDates.duration(it.median) } ?: "")
            val vars = buildMap {
                put("task", name)
                put("so_far", TimeDates.duration(minutes))
                usual?.let { put("usual", TimeDates.duration(it.median)) }
            }
            val words = Notices.say(app, NoticeWords.LEFT, vars, Phrase("Still $name?", text))
            val b = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(app.targets.smallIcon)
                .setColor(TimeNotifications.accent(app))
                .setContentTitle(words.title)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentText(words.text)
                .setGroup(Notices.GROUP)
                .setContentIntent(open(app))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
            if (guess != null) {
                val clock = LocalDateTime.ofInstant(Instant.ofEpochMilli(guess), ZoneId.systemDefault()).let { t -> t.hour * 60 + t.minute }
                b.addAction(0, "Stop at " + TimeDates.hhmm(clock), pi(app, ACTION_STOP_AT, run.id, { putExtra(EXTRA_AT, guess) }))
            }
            // Its own request code, so it never overwrites the Stop at … above.
            val stopNow = PendingIntent.getBroadcast(
                app, NOTE_LEFT + 10,
                Intent(app, RunAlarms::class.java).setAction(ACTION_STOP_AT).putExtra(EXTRA_ID, run.id).putExtra(EXTRA_AT, 0L),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(0, "Stop now", stopNow)
            b.addAction(0, "Keep", pi(app, ACTION_KEEP, run.id))
            val n = b.build()
            prefs(app).edit().putString(ASKED, run.id).apply()
            runCatching { NotificationManagerCompat.from(app).notify(NOTE_LEFT, n) }
            Notices.settle(app)
        }

        /**
         * One ping: "Read: 1h today" (a goal) or "Phone: 1h today, at your limit", with Stop and Keep going, in
         * varied words that say what the plan holds next. When the run's block ends at about the same moment, this
         * one notice says both (the block end card then stays away). [earlyMs]: how early it may come. True when posted.
         */
        private fun goalUp(app: ObsiTimeApp, earlyMs: Long = 2 * 60_000L): Boolean {
            if (!goalOn(app)) return false
            val s = app.tracker.state.value
            val run = s.running ?: return false
            val now = System.currentTimeMillis()
            // An inexact alarm can come a little late; one that comes early (an edit moved the goal on) waits.
            val ping = GoalPing.next(run, s.rows, s.today, s.runningStartMs, now, lateMs = 90 * 60_000L) ?: return false
            if (ping.atMs > now + earlyMs) return false
            val mark = "${run.id}@${ping.atMs / 60_000L}"
            if (prefs(app).getString(GOAL_DONE, null) == mark) return false
            channel(app)
            val clock = LocalDateTime.now().let { it.hour * 60 + it.minute }
            val holding = PlanNotice.holding(s.plan, clock)?.takeIf { PlanNotice.covers(it, run.shown) }
            val next = Plan.after(s.plan, clock, run.shown)
            val vars = buildMap {
                put("task", Notices.leaf(ping.path))
                put("target", TimeDates.duration(ping.target))
                next?.let { put("next", Notices.leaf(it.path)); put("nextAt", TimeDates.hhmm(it.start)) }
                holding?.takeIf { it.end - clock > 3 }?.let { put("until", TimeDates.hhmm(it.end)) }
                app.tracker.streakFor(ping.path).takeIf { it >= 2 }?.let { put("streak", "${it}") }
            }
            val words = Notices.say(app, if (ping.limit) NoticeWords.LIMIT else NoticeWords.GOAL, vars, Phrase(GoalPing.title(ping), GoalPing.text(ping)))
            // The block of what runs ends within a few minutes: this notice is that moment too.
            s.plan.filter { PlanNotice.covers(it, run.shown) && kotlin.math.abs(it.end - clock) <= 3 }.maxByOrNull { it.end }?.let {
                prefs(app).edit().putString(END_DONE, "${s.today?.date}|${it.end}").apply()
            }
            prefs(app).edit().putString(GOAL_DONE, mark).apply()
            val stop = PendingIntent.getBroadcast(
                app, NOTE_GOAL,
                Intent(app, RunAlarms::class.java).setAction(ACTION_STOP_AT).putExtra(EXTRA_ID, run.id).putExtra(EXTRA_AT, 0L),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val keep = PendingIntent.getBroadcast(
                app, NOTE_GOAL + 1,
                Intent(app, RunAlarms::class.java).setAction(ACTION_DISMISS_GOAL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(app.targets.smallIcon)
                .setColor(TimeNotifications.accent(app))
                .setContentTitle(words.title)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentText(words.text)
                .setContentIntent(open(app))
                .setAutoCancel(true)
                .setGroup(Notices.GROUP)
                .addAction(0, "Stop", stop)
                .addAction(0, "Keep going", keep)
                .apply { if (next != null && next.start - clock <= 15) addAction(0, TimeActions.startLabel(next.path), startPi(app, NOTE_GOAL + 2, next.path)) }
                .build()
            runCatching { NotificationManagerCompat.from(app).notify(NOTE_GOAL, n) }
            Notices.settle(app)
            return true
        }

        /** Start [path] from a card (ends what runs). */
        private fun startPi(app: ObsiTimeApp, code: Int, path: String): PendingIntent =
            NoticeKit.broadcast(app, app.targets.receiver, code, TimeActions.START) {
                putString(TimeActions.EXTRA_PATH, path)
                putString(TimeActions.EXTRA_FROM, "notification")
            }

        /**
         * A planned block ended while its task still runs (PlanBell, Settings › Notifications › When a block ends):
         * "Math block is over · Next: Reading at 14:00" with Stop, Start Reading and Keep going. When the run's goal
         * is reached at about the same moment, the goal notice says both. True when a notice was posted.
         */
        fun blockEnded(app: ObsiTimeApp, ended: PlanNotice.Ended): Boolean {
            val s = app.tracker.state.value
            val run = s.running ?: return false
            val date = s.today?.date ?: return false
            val key = "$date|${ended.block.end}"
            if (prefs(app).getString(END_DONE, null) == key) return false
            if (goalUp(app, earlyMs = 3 * 60_000L)) return true
            channel(app)
            val clock = LocalDateTime.now().let { it.hour * 60 + it.minute }
            val minutes = ((System.currentTimeMillis() - s.runningStartMs) / 60_000L).toInt()
            val name = Notices.leaf(ended.block.path)
            val next = ended.next
            val vars = buildMap {
                put("task", name)
                put("so_far", TimeDates.duration(minutes))
                next?.let { put("next", Notices.leaf(it.path)); put("nextAt", TimeDates.hhmm(it.start)) }
                PlanNotice.keptSoFar(s.plan, s.today, clock)?.let { put("kept", it) }
            }
            val words = if (next != null) Notices.say(app, NoticeWords.PLAN_END, vars, Phrase("$name block is over", "Next: ${Notices.leaf(next.path)} at ${TimeDates.hhmm(next.start)}"))
            else Notices.say(app, NoticeWords.PLAN_END_LAST, vars, Phrase("$name block is over", "That was the last block on today's plan"))
            val stop = PendingIntent.getBroadcast(
                app, NOTE_END,
                Intent(app, RunAlarms::class.java).setAction(ACTION_STOP_AT).putExtra(EXTRA_ID, run.id).putExtra(EXTRA_AT, 0L),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val keep = PendingIntent.getBroadcast(
                app, NOTE_END + 1,
                Intent(app, RunAlarms::class.java).setAction(ACTION_DISMISS_END),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val b = NotificationCompat.Builder(app, Notices.PLAN)
                .setSmallIcon(app.targets.smallIcon)
                .setColor(TimeNotifications.accent(app))
                .setContentTitle(words.title)
                .setContentText(words.text)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentIntent(open(app))
                .setAutoCancel(true)
                .setGroup(Notices.GROUP)
                .setTimeoutAfter(30 * 60_000L)
                .addAction(0, "Stop", stop)
            if (next != null && next.start - clock <= 30) b.addAction(0, TimeActions.startLabel(next.path), startPi(app, NOTE_END + 2, next.path))
            b.addAction(0, "Keep going", keep)
            prefs(app).edit().putString(END_DONE, key).apply()
            runCatching { NotificationManagerCompat.from(app).notify(NOTE_END, b.build()) }
            Notices.settle(app)
            return true
        }

        /** One ping: "25 min of Math is up". */
        private fun focusUp(app: ObsiTimeApp, minutes: Int) {
            val run = app.tracker.state.value.running ?: return
            channel(app)
            val name = Notices.leaf(run.shown)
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
            val clock = LocalDateTime.now().let { it.hour * 60 + it.minute }
            val next = Plan.after(app.tracker.state.value.plan, clock, run.shown)
            val vars = buildMap {
                put("task", name)
                put("minutes", "$minutes")
                next?.let { put("next", Notices.leaf(it.path)); put("nextAt", TimeDates.hhmm(it.start)) }
            }
            val words = Notices.say(app, NoticeWords.FOCUS, vars, Phrase("$minutes min of $name is up", "It keeps running until you stop it."))
            val n = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(app.targets.smallIcon)
                .setColor(TimeNotifications.accent(app))
                .setContentTitle(words.title)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentText(words.text)
                .setGroup(Notices.GROUP)
                .setContentIntent(open(app))
                .setAutoCancel(true)
                .addAction(0, "Stop", stopNow)
                .addAction(0, "Keep going", keep)
                .build()
            runCatching { NotificationManagerCompat.from(app).notify(NOTE_FOCUS, n) }
            Notices.settle(app)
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
