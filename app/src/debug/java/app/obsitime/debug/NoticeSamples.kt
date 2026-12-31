package app.obsitime.debug

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.time.notify.TimeNotifications
import app.obsitime.ObsiTimeApp
import app.obsitime.data.EveningDigest
import app.obsitime.system.EveningCard
import app.obsitime.data.NoticeWords
import app.obsitime.system.Notices
import app.obsitime.system.RunAlarms
import app.obsitime.notify.shared.Phrase

/**
 * Debug builds only. Posts one sample of each reminder with made-up values, so the words, channels and grouping
 * can be looked at without touching the vault. Extra "clear" true takes them away again.
 * adb shell am broadcast -n app.obsitime/.debug.NoticeSamples [--ez clear true]
 */
class NoticeSamples : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (intent.getBooleanExtra("clear", false)) { (8800..8820).forEach { nm.cancel(it) }; nm.cancel(7399); EveningCard.cancel(app); return }
        Notices.ensure(app)
        val v = mapOf(
            "task" to "Reading", "from" to "Email", "at" to "14:00", "until" to "15:00", "next" to "Math", "nextAt" to "15:30",
            "so_far" to "1h 10m", "usual" to "50m", "left" to "30m", "target" to "1h", "words" to "at least 1h a day", "streak" to "4",
            "minutes" to "25", "gap" to "40m", "last" to "Email", "untracked" to "2h 10m", "kept" to "1h of 2h", "part" to "afternoon",
            "why" to "Planned at 14:00", "count" to "2", "list" to "Reading 30m to go, Pushups 5 more", "plannedAt" to "19:00",
        )
        val none = PendingIntent.getBroadcast(app, 8899, Intent(app, NoticeSamples::class.java).putExtra("clear", true), PendingIntent.FLAG_IMMUTABLE)
        val samples = listOf(
            Notices.PLAN to NoticeWords.PLAN_START to listOf("Start Reading"),
            Notices.PLAN to NoticeWords.PLAN_SWITCH to listOf("Switch to Reading", ),
            Notices.PLAN to NoticeWords.PLAN_END to listOf("Stop", "Start Math", "Keep going"),
            RunAlarms.CHANNEL to NoticeWords.GOAL to listOf("Stop", "Keep going"),
            RunAlarms.CHANNEL to NoticeWords.LEFT to listOf("Stop at 15:40", "Stop now", "Keep"),
            TimeChannels.NUDGE to NoticeWords.NUDGE_PLAN to listOf("Start Reading", "Switch", "Not now"),
        )
        samples.forEachIndexed { i, (ck, actions) ->
            val (channel, kind) = ck
            val w = Notices.say(app, kind, v, Phrase(kind))
            val b = Notification.Builder(app, channel)
                .setSmallIcon(app.targets.smallIcon)
                .setColor(TimeNotifications.accent(app))
                .setContentTitle(w.title)
                .setContentText(w.text)
                .setGroup(Notices.GROUP)
                .setOnlyAlertOnce(true)
            actions.forEach { b.addAction(Notification.Action.Builder(null, it, none).build()) }
            nm.notify(8800 + i, b.build())
        }
        Notices.settle(app)
        // The one evening notice with every part (a sample only: its buttons act on the real alarm, so do not tap Skip).
        val today = java.time.LocalDate.now().toString()
        EveningCard.post(app, EveningDigest.Card(
            today, review = "3h of 4h of the plan kept (75%)", untracked = "1h 10m not tracked today", goals = "Reading: 30m to go today",
            goalPath = "Reading",
            alarm = EveningDigest.Alarm(java.time.LocalDate.now().plusDays(1).toString(), "Alarm at 6:30 for Gym", "Tomorrow, 30m before Gym at 7:00", EveningDigest.Alarm.State.SET),
        ), heard = false)
    }
}
