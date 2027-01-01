package app.obsitime.system

import app.obsitime.data.DayStart
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.obsi.core.time.TimeDates
import app.obsi.core.time.notify.TimeActions
import app.obsitime.ObsiTimeApp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The few alarms ObsiTime sets (design §5.4), all inexact `setAndAllowWhileIdle`, each re-set by the receiver
 * that fires it: the gap nudge, the evening check, Rate the day and midnight. No exact alarms, no wake locks.
 */
object Alarms {
    private fun pi(context: Context, action: String, create: Boolean): PendingIntent? {
        val i = Intent(context, TimeReceiver::class.java).setAction(action)
        val flags = PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(context, action.hashCode(), i, flags)
    }

    /** Sets [action] for about [atMs]. [wake] = may wake the phone (the nudge and the evening check do). */
    fun set(context: Context, action: String, atMs: Long, wake: Boolean = true) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val p = pi(context, action, true) ?: return
        runCatching { am.setAndAllowWhileIdle(if (wake) AlarmManager.RTC_WAKEUP else AlarmManager.RTC, atMs, p) }
    }

    fun cancel(context: Context, action: String) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        pi(context, action, false)?.let { am.cancel(it); it.cancel() }
    }

    /**
     * The one evening notice ([EveningCard]) at its time when any part of it is on; else no alarm. Review the
     * day, time not tracked, goals still open and tomorrow's alarm all come in it, so there is one alarm for all.
     */
    fun armEvening(context: Context) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        if (EveningCard.anyOn(app)) set(context, TimeActions.ALARM_EVENING, EveningCard.nextAt(app))
        else cancel(context, TimeActions.ALARM_EVENING)
    }

    /** The evening notice and midnight, the next time each comes. */
    fun armDaily(context: Context) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val zone = ZoneId.systemDefault()
        armEvening(context)
        // A minute past midnight, so "today" has turned over everywhere. It need not wake the phone. With Day starts
        // at (04:00) the day turns over then instead; midnight still comes first, for the daily note of the new date.
        val now = java.time.LocalDateTime.now()
        val midnight = listOf(LocalDate.now().plusDays(1).atStartOfDay(), EveningCard.nextDayStart(now, DayStart.current))
            .filter { it.isAfter(now) }.min().plusMinutes(1)
        set(context, TimeActions.ALARM_MIDNIGHT, midnight.atZone(zone).toInstant().toEpochMilli(), wake = false)
        MorningNote.arm(context)
        RateNudge.arm(context)
        GoalNudge.arm(context)
        // The wake alarm reads the plan again: a new day, a restart, a clock change or an update.
        WakeAlarm.soon(context)
    }
}
