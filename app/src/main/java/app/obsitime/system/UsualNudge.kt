package app.obsitime.system

import app.obsitime.data.Plan
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import app.obsi.core.notify.NoticeKit
import app.obsi.core.time.TimePaths
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.time.notify.TimeNotifications
import app.obsitime.ObsiTimeApp
import app.obsitime.data.UsualSlot
import app.obsitime.data.UsualTimes
import app.obsitime.data.WallClock
import java.time.ZoneId

/**
 * "Usually Reading now" with Start and Stop asking: the usual task at its usual time, learned from your days
 * ([UsualTimes]), never from AI. One inexact alarm at the next usual time of the day, re-set after every change.
 * Quiet on days off, outside awake hours, after "Quiet today" and when Do Not Disturb would hide it.
 */
object UsualNudge {
    const val ALARM = "app.obsitime.alarm.USUAL"
    const val OFF = "app.obsitime.action.USUAL_OFF"
    const val ON = "app.obsitime.action.USUAL_ON"
    /** [TimeActions.EXTRA_FROM] on its Start, so the receiver clears the card. */
    const val FROM = "usual"
    private const val ID = 9400
    private const val DONE_ID = 9401

    /** The alarm for the next usual time after [minute] today, or [retry] (a due slot held back) when sooner. */
    fun arm(context: Context, today: String, slots: List<UsualSlot>, minute: Int, asked: Set<String>, retry: Int? = null) {
        val next = listOfNotNull(UsualTimes.nextAt(slots, minute, asked), retry?.takeIf { it > minute }).minOrNull()
        if (next == null) { Alarms.cancel(context, ALARM); return }
        Alarms.set(context, ALARM, WallClock.msOf(today, next, ZoneId.systemDefault()) + 30_000L)
    }

    fun disarm(context: Context) { Alarms.cancel(context, ALARM); cancel(context) }

    fun post(app: ObsiTimeApp, slot: UsualSlot, date: String, switching: Boolean, private: Boolean) {
        TimeChannels.ensure(app)
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) return
        val t = app.targets
        val name = TimeActions.buttonLabel(slot.path, 24)
        val start = NoticeKit.broadcast(app, t.receiver, ID + 10, TimeActions.START) {
            putString(TimeActions.EXTRA_PATH, slot.path)
            putString(TimeActions.EXTRA_FROM, FROM)
        }
        val off = NoticeKit.broadcast(app, t.receiver, ID + 11, OFF) { putString(TimeActions.EXTRA_PATH, slot.path) }
        fun base() = Notification.Builder(app, TimeChannels.NUDGE)
            .setSmallIcon(t.smallIcon)
            .setColor(TimeNotifications.accent(app))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(40 * 60_000L)
            .setContentIntent(TimeNotifications.activity(app, t.picker, ID + 12) { putString(TimeActions.EXTRA_FROM, FROM) })
        val b = base()
            .setContentTitle(if (Plan.isPlanned(slot)) "Planned now: $name" else "Usually $name now")
            .setContentText(UsualTimes.why(slot, date))
            .setVisibility(if (private) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(null, if (switching) "Switch to $name" else "Start", start).build())
        // Your own plan has no "Stop asking": change the plan instead.
        if (!Plan.isPlanned(slot)) b.addAction(Notification.Action.Builder(null, "Stop asking", off).build())
        if (private) b.setPublicVersion(base().setContentTitle("A usual time").setContentText("Unlock to see it").build())
        // Each slot's card has its own tag: a card that replaced another under one id would keep the old card's
        // time-out and vanish early. One card at a time, so the one before goes first.
        cancel(app)
        runCatching { nm.notify(tagOf(date, slot), ID, b.build()) }
    }

    /** The tag of [slot]'s card on [date]: one per slot and day. */
    fun tagOf(date: String, slot: UsualSlot): String = "usual|$date|" + UsualTimes.askKey(slot)

    /** Clears every usual-time card, whichever slot posted it (and an untagged one from before tags). */
    fun cancel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.activeNotifications.filter { it.id == ID }.forEach { nm.cancel(it.tag, ID) } }
        nm.cancel(ID)
    }

    /**
     * Stop asking about [path]: it goes on the phone's off list, and a short card says so with Undo. The card is a
     * new one (its own id), since a replaced card would keep the old card's time-out.
     */
    fun turnOff(app: ObsiTimeApp, path: String) {
        val key = TimePaths.keyOf(path)
        app.phone.update { p -> if (p.usualOff.any { TimePaths.keyOf(it) == key }) p else p.copy(usualOff = p.usualOff + path) }
        cancel(app)
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        val undo = NoticeKit.broadcast(app, app.targets.receiver, ID + 13, ON) { putString(TimeActions.EXTRA_PATH, path) }
        val b = Notification.Builder(app, TimeChannels.NUDGE)
            .setSmallIcon(app.targets.smallIcon)
            .setColor(TimeNotifications.accent(app))
            .setContentTitle("No more suggestions for ${TimeActions.buttonLabel(path, 24)}")
            .setContentText("Turn them back on in Settings, Notifications")
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setTimeoutAfter(20_000L)
            .addAction(Notification.Action.Builder(null, "Undo", undo).build())
        runCatching { nm.notify(DONE_ID, b.build()) }
    }

    /** Undo of [turnOff], and the switch in Settings. */
    fun turnOn(app: ObsiTimeApp, path: String) {
        val key = TimePaths.keyOf(path)
        app.phone.update { p -> p.copy(usualOff = p.usualOff.filterNot { TimePaths.keyOf(it) == key }) }
        app.getSystemService(NotificationManager::class.java)?.cancel(DONE_ID)
        app.tracker.refresh()
    }
}
