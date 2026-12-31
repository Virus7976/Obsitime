package app.obsitime.system

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import app.obsi.core.time.TimeDates
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.time.notify.TimeLinks
import app.obsi.core.time.notify.TimeNotifications
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DayNote
import app.obsitime.data.DayReview
import app.obsitime.data.Plan
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * "Rate the day" at the shared `rate-at` time (Hours' Settings, "Rate the day from"; 20:00 by default): one inexact
 * alarm a day, like the evening check, re-set each time it fires and when the app starts. The card comes only when
 * the day is not rated yet, is not a day off or Quiet today, and has a plan or tracked time ([Tracker.rateCheck]).
 * A tap opens Review the day (Settings › Notifications turns it off and moves its time).
 */
object RateNudge {
    const val ALARM = "app.obsitime.alarm.RATE"
    /** [TimeLinks.EXTRA_OPEN] value that opens Rate the day. */
    const val OPEN = "rate"
    private const val ID = 9500

    /** The alarm for the next time `rate-at` comes. Only with a vault linked: the rating lives in the daily note. */
    fun arm(context: Context) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        if (app.tracker.treeUri() == null) { Alarms.cancel(context, ALARM); return }
        val at = DayReview.reviewMinute(app.phone.value.reviewAt, app.phone.value.cachedShared)
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atStartOfDay().plusMinutes(at.toLong())
        if (!next.isAfter(now)) next = next.plusDays(1)
        Alarms.set(context, ALARM, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
    }

    fun post(app: ObsiTimeApp, score: Plan.Score) {
        if (!app.phone.value.reviewNudge) return
        TimeChannels.ensure(app)
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) return
        val open = TimeNotifications.activity(app, app.targets.main, ID + 1) { putString(TimeLinks.EXTRA_OPEN, OPEN) }
        val text = score.percent?.let { "${TimeDates.duration(score.done)} of ${TimeDates.duration(score.planned)} of the plan kept ($it%)" }
            ?: "How did today go? Then plan tomorrow"
        val b = Notification.Builder(app, TimeChannels.NUDGE)
            .setSmallIcon(app.targets.smallIcon)
            .setColor(TimeNotifications.accent(app))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentTitle("Review your day")
            .setContentText(text)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Review", open).build())
        runCatching { nm.notify(ID, b.build()) }
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(ID)
    }
}
