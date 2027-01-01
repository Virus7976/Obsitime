package app.obsitime.system

import android.content.Context

/**
 * Break reminders on the phone ([app.obsitime.data.BreakNudge]): one inexact alarm at the moment the stretch that
 * runs reaches `break-after` (or Snooze 15's end), set again after every change. When it fires the running card
 * gets its one line with Break 10 min and Snooze 15; those buttons land in [TimeReceiver] as [TAKE] and [SNOOZE].
 * No polling, no exact alarm, no wake lock.
 */
object BreakNotice {
    const val ALARM = "app.obsitime.alarm.BREAK"
    const val TAKE = "app.obsitime.action.BREAK_TAKE"
    const val SNOOZE = "app.obsitime.action.BREAK_SNOOZE"

    /** The alarm set last (ms, 0 = none), so a refresh that changed nothing sets nothing. */
    @Volatile private var armed = 0L

    /** Sets the alarm for about [atMs], or takes it away when null. */
    fun arm(context: Context, atMs: Long?) {
        val at = atMs ?: 0L
        if (at == armed) return
        armed = at
        if (atMs == null) Alarms.cancel(context, ALARM)
        // A few seconds past, so "now" has reached it when the alarm lands.
        else Alarms.set(context, ALARM, atMs + 5_000L)
    }

    /** After the alarm fired: the next [arm] sets it again even for the same moment. */
    fun fired() { armed = 0L }
}
