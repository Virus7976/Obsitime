package app.obsitime.system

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

    /** "Since 04:53 · 33m earlier today", or "Since 04:53" when nothing came before. A note, when there is one, wins. */
    fun text(run: DayEntry, earlier: Int): String {
        val note = run.note.trim().replace(Regex("""\s+"""), " ")
        if (note.isNotEmpty()) return note
        val since = "Since ${TimeDates.hhmm(run.start)}"
        return if (earlier > 0) "$since · ${TimeDates.duration(earlier)} earlier today" else since
    }

    /** Posts or updates the timer. False when notifications are off. */
    fun post(context: Context, t: TimeTargets, run: DayEntry, startMs: Long, earlier: Int, recents: List<String>, private: Boolean, live: Boolean): Boolean {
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
        val category = if (Build.VERSION.SDK_INT >= 31) "stopwatch" else Notification.CATEGORY_STATUS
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
            .setContentText(text(run, earlier))
            .setVisibility(if (private) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
            .setDeleteIntent(NoticeKit.broadcast(context, t.receiver, 9105, TimeActions.DISMISSED))
            .addAction(stopAction(context, stop).build())
            .addAction(action(android.R.drawable.ic_menu_rotate, "Switch", switch).build())
            .addAction(action(android.R.drawable.ic_menu_edit, "Note", notePi).addRemoteInput(note).setAllowGeneratedReplies(false).build())
            .extend(
                Notification.WearableExtender()
                    .addAction(stopAction(context, stop).build())
                    .addAction(action(android.R.drawable.ic_menu_rotate, "Switch", switchWear).addRemoteInput(typedSwitch).build())
                    .addAction(action(android.R.drawable.ic_menu_edit, "Note", notePi).addRemoteInput(note).build()),
            )
        // Hidden paths: the lock screen says "Tracking" and the time; Stop and Switch work without unlocking.
        if (private) b.setPublicVersion(
            timer().setContentTitle("Tracking")
                .addAction(stopAction(context, stop).build())
                .addAction(action(android.R.drawable.ic_menu_rotate, "Switch", switch).build())
                .apply { if (live) addExtras(NoticeKit.promoteExtras()) }
                .build(),
        )
        val key = "path:" + TimePaths.keyOf(run.shown)
        if (Build.VERSION.SDK_INT >= 29) b.setLocusId(LocusId(key))
        b.setShortcutId(key)
        // No chip text: Android shows that in place of the time, and a timer's chip should tick by itself.
        if (live) b.addExtras(NoticeKit.promoteExtras())
        return runCatching { nm.notify(TimeNotifications.RUNNING_ID, b.build()); true }.getOrDefault(false)
    }
}
