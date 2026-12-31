package app.obsitime.system

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.obsi.core.notify.NoticeKit
import app.obsi.core.time.TimePaths
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeLinks
import app.obsi.core.time.notify.TimeNotifications
import app.obsitime.ObsiTimeApp
import app.obsitime.data.GoalNow
import app.obsitime.ui.MainActivity
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * "Goals still open" (Settings › Goals, off by default): once in the evening, at the time set, one quiet
 * notification when a daily goal (time or count) is not reached yet: "Reading: 40m to go today", with Start for
 * a single time goal. Nothing on a day every goal is met, on "Quiet today", or while that goal's path runs.
 * One inexact alarm a day, set again each time it fires and from [Alarms.armDaily], like the app's others.
 * Needs in AndroidManifest.xml: `<receiver android:name=".system.GoalNudge" android:exported="false" />`.
 */
class GoalNudge : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        if (intent.action != ACTION) return
        val done = goAsync()
        app.tracker.scope.launch {
            try {
                withTimeoutOrNull(9_000) { runCatching { app.tracker.refreshSync(); post(app) } }
            } finally {
                arm(app)
                done.finish()
            }
        }
    }

    companion object {
        private const val ACTION = "app.obsitime.GOAL_NUDGE"
        private const val CHANNEL = "goals"
        private const val NOTE = 7311
        /** [TimeActions.EXTRA_FROM] on its Start, so the receiver takes the card away. */
        const val FROM = "goal"

        fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTE)

        private fun pi(context: Context, create: Boolean): PendingIntent? {
            val i = Intent(context, GoalNudge::class.java).setAction(ACTION)
            val flags = PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
            return PendingIntent.getBroadcast(context, ACTION.hashCode(), i, flags)
        }

        /** Sets the alarm for the next time set when it is on; else takes it away. */
        fun arm(context: Context) {
            val app = context.applicationContext as? ObsiTimeApp ?: return
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val p = app.phone.value
            if (!p.goalNudge) {
                pi(context, false)?.let { am.cancel(it); it.cancel() }
                return
            }
            val at = MorningTime.nextAt(LocalDateTime.now(), p.goalNudgeAt).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pending = pi(context, true) ?: return
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending) }
        }

        private fun post(app: ObsiTimeApp) {
            val p = app.phone.value
            if (!p.goalNudge) return
            val s = app.tracker.state.value
            val day = s.today ?: return
            if (p.goalNudgeSent == day.date || p.quietDate == day.date) return
            val running = s.running?.shown
            // What runs now is being worked on: no need to say so.
            val behind = GoalNow.behind(GoalNow.all(s.rows, day, null, s.counts))
                .filter { running == null || it.count || !TimePaths.isUnder(running, it.path) }
            val (title, text) = GoalNow.nudgeWords(behind) ?: return
            val nm = app.getSystemService(NotificationManager::class.java) ?: return
            if (!nm.areNotificationsEnabled()) return
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Goals still open", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "An evening reminder when a daily goal is behind"
                })
            }
            val open = TimeNotifications.activity(app, MainActivity::class.java, NOTE) { putString(TimeLinks.EXTRA_OPEN, TimeLinks.OPEN_TODAY) }
            val b = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(app.targets.smallIcon)
                .setColor(TimeNotifications.accent(app))
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setTimeoutAfter(4 * 60 * 60_000L)
            // One time goal behind: Start it from here, no unlock or search.
            behind.singleOrNull()?.takeIf { !it.count }?.let { g ->
                val start = NoticeKit.broadcast(app, app.targets.receiver, NOTE + 1, TimeActions.START) {
                    putString(TimeActions.EXTRA_PATH, g.path)
                    putString(TimeActions.EXTRA_FROM, FROM)
                }
                b.addAction(0, TimeActions.startLabel(g.path), start)
            }
            runCatching { NotificationManagerCompat.from(app).notify(NOTE, b.build()) }
            app.phone.update { it.copy(goalNudgeSent = day.date) }
        }
    }
}
