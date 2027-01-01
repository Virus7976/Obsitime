package app.obsitime.system

import app.obsitime.data.Hm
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
import app.obsitime.data.GoalNow
import app.obsitime.data.NoticeWords
import app.obsitime.data.PlanNotice
import app.obsitime.data.UsualSlot
import app.obsitime.notify.shared.Phrase
import app.obsi.core.time.TimeDates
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
    private const val ID = TimeIds.USUAL
    private const val DONE_ID = TimeIds.USUAL_DONE

    /** The alarm for the next usual time after [minute] today, or [retry] (a due slot held back) when sooner. */
    fun arm(context: Context, today: String, slots: List<UsualSlot>, minute: Int, asked: Set<String>, retry: Int? = null) {
        val next = listOfNotNull(UsualTimes.nextAt(slots, minute, asked), retry?.takeIf { it > minute }).minOrNull()
        if (next == null) { Alarms.cancel(context, ALARM); return }
        Alarms.set(context, ALARM, WallClock.msOf(today, next, ZoneId.systemDefault()) + 30_000L)
    }

    fun disarm(context: Context) { Alarms.cancel(context, ALARM); cancel(context) }

    /**
     * [running]: what runs now (a planned card then offers Switch), with [runMinutes] so far. The words vary
     * (Settings › Notifications › Wording) and say what the plan says: until when, how much is kept so far.
     */
    fun post(app: ObsiTimeApp, slot: UsualSlot, date: String, switching: Boolean, private: Boolean, running: String? = null, runMinutes: Int = 0) {
        Notices.ensure(app)
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) return
        val t = app.targets
        val name = TimeActions.buttonLabel(slot.path, 24)
        val start = NoticeKit.broadcast(app, t.receiver, ID + 10, TimeActions.START) {
            putString(TimeActions.EXTRA_PATH, slot.path)
            putString(TimeActions.EXTRA_FROM, FROM)
        }
        val off = NoticeKit.broadcast(app, t.receiver, ID + 11, OFF) { putString(TimeActions.EXTRA_PATH, slot.path) }
        val planned = Plan.isPlanned(slot)
        val s = app.tracker.state.value
        val block = if (planned) s.plan.firstOrNull { !it.done && it.start == slot.minute && TimePaths.keyOf(it.path) == TimePaths.keyOf(slot.path) } else null
        val minute = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
        val goalLeft = runCatching { GoalNow.forPath(slot.path, s.rows, s.today, null) }.getOrNull()?.takeIf { it.atLeast && !it.reached && it.per == "day" }
        val vars = buildMap {
            put("task", Notices.leaf(slot.path))
            put("at", Hm.of(slot.minute))
            block?.let { put("until", Hm.of(it.end)) }
            put("part", NoticeWords.partOf(minute))
            put("why", UsualTimes.why(slot, date))
            PlanNotice.keptSoFar(s.plan, s.today, minute)?.let { put("kept", it) }
            goalLeft?.let { put("goalLeft", TimeDates.duration(it.left)) }
            running?.let { put("from", Notices.leaf(it)) }
            if (runMinutes > 0) put("so_far", TimeDates.duration(runMinutes))
        }
        val words = when {
            !planned -> Notices.say(app, NoticeWords.USUAL, vars, Phrase("Usually $name now", UsualTimes.why(slot, date)))
            switching && running != null -> Notices.say(app, NoticeWords.PLAN_SWITCH, vars, Phrase("Planned now: $name", UsualTimes.why(slot, date)))
            else -> Notices.say(app, NoticeWords.PLAN_START, vars, Phrase("Planned now: $name", UsualTimes.why(slot, date)))
        }
        fun base() = Notification.Builder(app, if (planned) Notices.PLAN else Notices.USUAL)
            .setSmallIcon(t.smallIcon)
            .setColor(TimeNotifications.accent(app))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(40 * 60_000L)
            .setGroup(Notices.GROUP)
            .setContentIntent(TimeNotifications.activity(app, t.picker, ID + 12) { putString(TimeActions.EXTRA_FROM, FROM) })
        val b = base()
            .setContentTitle(words.title)
            .setContentText(words.text)
            .setVisibility(if (private) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(null, if (switching) "Switch to $name" else "Start", start).build())
        // Your own plan has no "Stop asking": change the plan instead.
        if (!Plan.isPlanned(slot)) b.addAction(Notification.Action.Builder(null, "Stop asking", off).build())
        if (private) b.setPublicVersion(base().setContentTitle(if (planned) "A planned block" else "A usual time").setContentText("Unlock to see it").build())
        // Each slot's card has its own tag: a card that replaced another under one id would keep the old card's
        // time-out and vanish early. One card at a time, so the one before goes first.
        cancel(app)
        runCatching { nm.notify(tagOf(date, slot), ID, b.build()) }
        Notices.settle(app)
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
