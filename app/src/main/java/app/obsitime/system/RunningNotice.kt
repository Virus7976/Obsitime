package app.obsitime.system

import app.obsitime.data.Hm
import android.app.Notification
import android.app.NotificationManager
import android.app.RemoteInput
import android.content.Context
import android.content.LocusId
import android.graphics.drawable.Icon
import android.os.Build
import app.obsi.core.notify.NoticeKit
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.time.notify.TimeLinks
import app.obsi.core.time.notify.TimeNotifications
import app.obsi.core.time.notify.TimeTargets

/**
 * The running timer in the shade, built here in place of core's [TimeNotifications.running] (same id, so core's
 * cancelRunning still clears it). A plain Android stopwatch notification:
 * - the title is the path and nothing else; the time ticks in the header (setUsesChronometer), never glued to it,
 * - the text says when it started and what came before it today, so it is never out of date while it runs,
 * - it is collapsed like any quiet notification. It asks to be a Live Update (always open at the top, and on
 *   Samsung the time pressed onto the title) only when you turn that on in Settings › Notifications.
 */
object RunningNotice {
    private fun action(icon: Int, label: String, pi: android.app.PendingIntent) =
        Notification.Action.Builder(Icon.createWithResource("android", icon), label, pi)

    /** Stop with the app's own square, so it never looks like Pause (watches and Live Updates show the icon). */
    private fun stopAction(context: Context, pi: android.app.PendingIntent) =
        Notification.Action.Builder(Icon.createWithResource(context, app.obsitime.R.drawable.ic_widget_stop), "Stop", pi)

    /**
     * "Since 04:53 · 33m earlier today", or "Since 04:53" when nothing came before. A note, when there is one, wins.
     * [plan] (PlanNotice.runningLine, "Block until 14:00 · then Reading at 14:00") comes next, then [goal]
     * (GoalNow.runningLine, "1h goal at 10:35"). Both stay true while the run goes on; with the plan line, "earlier
     * today" is left out so the line stays short.
     */
    fun text(run: DayEntry, earlier: Int, goal: String? = null, plan: String? = null, oneThing: String? = null, clock: (Int) -> String = { Hm.of(it) }): String {
        val note = run.note.trim().replace(Regex("""\s+"""), " ")
        val base = if (note.isNotEmpty()) note else {
            val since = "Since ${clock(run.start)}"
            if (earlier > 0 && plan.isNullOrBlank()) "$since · ${TimeDates.duration(earlier)} earlier today" else since
        }
        // The one thing leads: it is what makes the day good ("The one thing · 40m in").
        return listOf(oneThing, base, plan, goal).filterNot { it.isNullOrBlank() }.joinToString(" · ")
    }

    /** "The one thing · 40m in" ([before]: minutes on it today before this run, so it stays true while it runs). */
    fun oneThingLine(before: Int): String = if (before > 0) "The one thing · ${TimeDates.duration(before)} in" else "The one thing"

    /**
     * The paths to put on the card as Start buttons: the likeliest next ones, never what runs, at most two.
     * Pure, for tests.
     */
    fun switchPicks(run: String, next: List<String>): List<String> {
        val key = TimePaths.keyOf(run)
        return next.filter { TimePaths.keyOf(it).let { k -> k.isNotEmpty() && k != key } }.distinctBy { TimePaths.keyOf(it) }.take(2)
    }

    /**
     * The calm lock-screen card (Settings › Notifications › On the lock screen, unless Whole card): the task name,
     * or "Tracking" when names are hidden, the time ticking beside it, and Stop and Switch, which work without
     * unlocking. No second line, nothing else to read. Android shows it only when the phone hides sensitive
     * notification content on the lock screen; otherwise the lock screen shows the whole card.
     */
    private fun lockVersion(base: Notification.Builder, context: Context, path: String, private: Boolean, live: Boolean, stop: android.app.PendingIntent, switch: android.app.PendingIntent): Notification =
        base.setContentTitle(app.obsitime.data.LockScreen.title(private, path))
            .addAction(stopAction(context, stop).build())
            .addAction(action(android.R.drawable.ic_menu_rotate, "Switch", switch).build())
            .apply { if (live) addExtras(NoticeKit.promoteExtras()) }
            .build()

    /**
     * Posts or updates the timer. False when notifications are off. [next]: the likeliest next paths; the two best
     * become Start buttons (on the phone, the lock screen and a watch), so switching needs no search.
     */
    fun post(context: Context, t: TimeTargets, run: DayEntry, startMs: Long, earlier: Int, recents: List<String>, private: Boolean, live: Boolean, next: List<String> = emptyList(), full: Boolean = false, goal: String? = null, plan: String? = null, breakLine: String? = null, oneThing: String? = null, taskDone: String? = null, steps: List<String> = emptyList(), stepsPath: String = ""): Boolean {
        TimeChannels.ensure(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!nm.areNotificationsEnabled()) return false
        val open = TimeNotifications.activity(context, t.main, 9100) {
            putString(TimeLinks.EXTRA_OPEN, TimeLinks.OPEN_TODAY)
            putString(TimeLinks.EXTRA_DATE, run.date)
        }
        val stop = NoticeKit.broadcast(context, t.receiver, 9101, TimeActions.STOP)
        val switch = TimeNotifications.activity(context, t.picker, 9102) { putString(TimeActions.EXTRA_FROM, "notification") }
        val notePi = NoticeKit.broadcast(context, t.receiver, 9103, TimeActions.NOTE, mutable = true) {
            putString(TimeActions.EXTRA_DATE, run.date)
            putString(TimeActions.EXTRA_ID, run.id)
        }
        val note = RemoteInput.Builder(TimeActions.KEY_TEXT).setLabel("Add a note").build()
        val typedSwitch = RemoteInput.Builder(TimeActions.KEY_TEXT).setLabel("Path").apply {
            if (recents.isNotEmpty()) setChoices(recents.take(5).toTypedArray())
        }.build()
        val switchWear = NoticeKit.broadcast(context, t.receiver, 9104, TimeActions.SWITCH_TYPED, mutable = true)
        val picks = switchPicks(run.shown, next)
        val starts: List<() -> Notification.Action> = picks.mapIndexed { i, p ->
            val pi = NoticeKit.broadcast(context, t.receiver, 9106 + i, TimeActions.START) {
                putString(TimeActions.EXTRA_PATH, p)
                putString(TimeActions.EXTRA_FROM, "running")
            }
            ({ action(android.R.drawable.ic_media_play, TimeActions.startLabel(p), pi).build() })
        }
        // Break reminders (BreakNudge): the card's one line says it, and its buttons are Break and Snooze, no new notice.
        val breakActions: List<() -> Notification.Action> = if (breakLine.isNullOrBlank()) emptyList() else listOf(
            { action(android.R.drawable.ic_media_pause, "Break ${app.obsitime.data.BreakNudge.BREAK_MIN} min", NoticeKit.broadcast(context, t.receiver, 9108, BreakNotice.TAKE)).build() },
            { action(android.R.drawable.ic_lock_idle_alarm, "Snooze ${app.obsitime.data.BreakNudge.SNOOZE_MIN}", NoticeKit.broadcast(context, t.receiver, 9109, BreakNotice.SNOOZE)).build() },
        )
        // The pyramid: "Done: Read" ticks the running path's daily task; "+1 Dials" counts a funnel step. Two at most.
        val pyramid: List<() -> Notification.Action> = buildList<() -> Notification.Action> {
            taskDone?.let { n -> add { action(android.R.drawable.checkbox_on_background, PyramidNotice.doneLabel(n), PyramidNotice.taskDone(context, t.receiver, n)).build() } }
            steps.take(2).forEachIndexed { i, st -> add { action(android.R.drawable.ic_input_add, "+1 $st", PyramidNotice.stepAdd(context, t.receiver, stepsPath.ifBlank { run.shown }, st, i)).build() } }
        }.take(2)
        val category = if (Build.VERSION.SDK_INT >= 31) "stopwatch" else Notification.CATEGORY_STATUS
        // Settings › Screens › Lock screen › Off: kept off the lock screen altogether, still in the shade.
        val hidden = runCatching { (context.applicationContext as? app.obsitime.ObsiTimeApp)?.phone?.value?.lockHidden == true }.getOrDefault(false)
        fun timer() = Notification.Builder(context, TimeChannels.RUNNING)
            .setSmallIcon(t.smallIcon)
            .setColor(TimeNotifications.accent(context))
            .setWhen(startMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(category)
            .setContentIntent(open)
        val b = timer()
            .setContentTitle(run.shown)
            .setContentText(breakLine?.takeIf { it.isNotBlank() } ?: text(run, earlier, goal, plan, oneThing, TimeActions.phoneClock(context)))
            .setVisibility(if (hidden) Notification.VISIBILITY_SECRET else if (full) Notification.VISIBILITY_PUBLIC else Notification.VISIBILITY_PRIVATE)
            .setDeleteIntent(NoticeKit.broadcast(context, t.receiver, 9105, TimeActions.DISMISSED))
            .addAction(stopAction(context, stop).build())
            .apply {
                // Three buttons fit: Stop, then the two likeliest next paths. With fewer, Switch (search) and Note.
                // A break line takes the two places: Break 10 min and Snooze 15.
                if (breakActions.isNotEmpty()) breakActions.forEach { addAction(it()) } else if (pyramid.isNotEmpty()) {
                    pyramid.forEach { addAction(it()) }
                    starts.take(2 - pyramid.size).forEach { addAction(it()) }
                } else {
                    starts.forEach { addAction(it()) }
                    if (starts.size < 2) addAction(action(android.R.drawable.ic_menu_rotate, "Switch", switch).build())
                    if (starts.isEmpty()) addAction(action(android.R.drawable.ic_menu_edit, "Note", notePi).addRemoteInput(note).setAllowGeneratedReplies(false).build())
                }
            }
            .extend(
                Notification.WearableExtender()
                    .addAction(stopAction(context, stop).build())
                    .apply { pyramid.forEach { addAction(it()) } }
                    .apply { starts.forEach { addAction(it()) } }
                    .addAction(action(android.R.drawable.ic_menu_rotate, "Switch", switchWear).addRemoteInput(typedSwitch).build())
                    .addAction(action(android.R.drawable.ic_menu_edit, "Note", notePi).addRemoteInput(note).build()),
            )
        if (!full && !hidden) b.setPublicVersion(lockVersion(timer(), context, run.shown, private, live, stop, switch))
        val key = "path:" + TimePaths.keyOf(run.shown)
        if (Build.VERSION.SDK_INT >= 29) b.setLocusId(LocusId(key))
        b.setShortcutId(key)
        // No chip text: Android shows that in place of the time, and a timer's chip should tick by itself.
        if (live) b.addExtras(NoticeKit.promoteExtras())
        return runCatching { nm.notify(TimeNotifications.RUNNING_ID, b.build()); true }.getOrDefault(false)
    }
}
