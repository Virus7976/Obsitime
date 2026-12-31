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
import app.obsitime.data.NoticeWords
import app.obsitime.data.PlanNotice
import app.obsitime.notify.shared.Phrase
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
        private const val CHANNEL = Notices.GOALS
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
            Notices.ensure(app)
            val minute = LocalDateTime.now().let { it.hour * 60 + it.minute }
            val words = Notices.say(app, if (behind.size == 1) NoticeWords.BEHIND else NoticeWords.BEHIND_MANY, behindVars(app, behind, s.plan, minute), Phrase(title, text))
            val open = TimeNotifications.activity(app, MainActivity::class.java, NOTE) { putString(TimeLinks.EXTRA_OPEN, TimeLinks.OPEN_TODAY) }
            val b = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(app.targets.smallIcon)
                .setColor(TimeNotifications.accent(app))
                .setContentTitle(words.title)
                .setContentText(words.text)
                .setGroup(Notices.GROUP)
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
            Notices.settle(app)
            app.phone.update { it.copy(goalNudgeSent = day.date) }
        }

        /**
         * The words' values: one goal ("Reading", "30m", planned at "19:00" when the plan still has it today, its
         * streak), or several ("2", "Reading 30m to go, Pushups 5 more"). Never says "not planned": just leaves it out.
         */
        fun behindVars(app: ObsiTimeApp, behind: List<app.obsitime.data.GoalNowItem>, plan: List<app.obsitime.data.Plan.Item>, minute: Int): Map<String, String> =
            behindVars(behind, plan, minute, { app.tracker.streakFor(it) })

        fun behindVars(behind: List<app.obsitime.data.GoalNowItem>, plan: List<app.obsitime.data.Plan.Item>, minute: Int, streak: (String) -> Int): Map<String, String> {
            fun left(i: app.obsitime.data.GoalNowItem) = if (i.count) "${i.left}" else app.obsi.core.time.TimeDates.duration(i.left)
            val one = behind.singleOrNull()
            return if (one != null) buildMap {
                put("task", Notices.leaf(one.path))
                put("left", left(one))
                put("words", one.words.replaceFirstChar { it.lowercase() })
                put("part", NoticeWords.partOf(minute))
                if (!one.count) PlanNotice.plannedAt(plan, one.path, minute)?.takeIf { it != "now" }?.let { put("plannedAt", it) }
                streak(one.path).takeIf { it >= 2 }?.let { put("streak", "$it") }
            } else mapOf(
                "count" to "${behind.size}",
                "list" to behind.joinToString(", ") { i -> Notices.leaf(i.path) + " " + (if (i.count) "${i.left} more" else app.obsi.core.time.TimeDates.duration(i.left) + " to go") },
            )
        }
    }
}
