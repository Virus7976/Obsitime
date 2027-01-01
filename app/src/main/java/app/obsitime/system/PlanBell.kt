package app.obsitime.system

import app.obsitime.data.DayStart
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import app.obsitime.ObsiTimeApp
import app.obsitime.data.WakePlan
import app.obsitime.data.Buzz
import app.obsitime.data.Plan
import app.obsitime.data.PlanBells
import app.obsitime.data.PlanNotice
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Today's plan, felt on the phone: a buzz when a block starts or ends (Settings › Plan › Buzz at block times), and
 * Do Not Disturb for the length of a critical block (Do Not Disturb in critical blocks). Both are off by default.
 * One inexact alarm at the next block start or end, set again each time the plan is read and each time it fires.
 */
object PlanBell {
    const val ALARM = "app.obsitime.alarm.PLAN_BELL"

    /** The alarm set last, as "date|minute", so a refresh that changed nothing sets nothing. */
    @Volatile private var armed = ""
    /** The block time already rung, as "date|minute", so a late or repeated alarm buzzes once. */
    @Volatile private var rung = ""

    /** Sets (or clears) the alarm for the next block start or end in [plan], today's plan on [date]. */
    fun arm(context: Context, date: String, plan: List<Plan.Item>) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val p = app.phone.value
        val now = LocalDateTime.now()
        // Minutes from the plan's own midnight: with Day starts at, the plan of the day before runs on past 1440.
        val minute = minuteOf(date, now)
        // A critical block ticked done or taken out leaves no alarm to end its Do Not Disturb, so end it here.
        if (PlanBells.dndOver(plan, minute, p.dndByUs, isToday(date, now))) dnd(context, false)
        // Block ends also post a card while their task runs, and each block time renews the running card's plan line.
        val next = if (p.planBuzz || p.criticalDnd || p.planEnds) PlanBells.next(plan, minute) else null
        val key = if (next == null) "" else "$date|$next"
        if (key == armed) return
        armed = key
        if (next == null) { Alarms.cancel(context, ALARM); return }
        val at = runCatching { LocalDate.parse(date) }.getOrNull()?.atStartOfDay()?.plusMinutes(next.toLong()) ?: return
        // A few seconds past the minute, so "now" has reached it when the alarm lands.
        Alarms.set(context, ALARM, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 5_000L)
    }

    /**
     * The alarm fired: tell the block time just reached, put Do Not Disturb where the plan wants it, set the next.
     * One notice per moment: a block that starts now gets its Start card at once (Switch when something else runs),
     * a block that ends while its task runs gets the end card (or the goal notice, when that lands too), and the plain
     * buzz comes only when no card did, since the card makes its own sound.
     */
    suspend fun ring(context: Context) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val s = app.tracker.state.value
        val date = s.today?.date ?: return
        val now = LocalDateTime.now()
        val minute = minuteOf(date, now)
        val p = app.phone.value
        if (isToday(date, now)) {
            val hit = PlanBells.rangAt(s.plan, minute)
            // The block the wake alarm is waking you for (ringing now, or stopped in the last 10 min): the alarm
            // already said it, and stopping it starts the block, so no card or buzz on top.
            val ring = WakeRingService.ringing.value
            val woke = p.wakeWokeAt > 0 && System.currentTimeMillis() - p.wakeWokeAt in 0..10 * 60_000L
            val alarmBlock = hit != null && ((ring != null && ring.blockStart == hit) || (woke && WakePlan.firstBlock(s.plan)?.start == hit))
            if (hit != null && rung != "$date|$hit" && alarmBlock) rung = "$date|$hit"
            if (hit != null && rung != "$date|$hit") {
                rung = "$date|$hit"
                val run = s.running?.shown
                var told = false
                if (p.planEnds) PlanNotice.ended(s.plan, hit, run)?.let { told = runCatching { RunAlarms.blockEnded(app, it) }.getOrDefault(false) }
                if (!told && Plan.due(s.plan, minute, s.today, run)?.start == hit) told = runCatching { app.tracker.usualCheck() }.getOrDefault(false)
                // The plan's buzz has its own shape; Off for tasks still lets it through at Light.
                // Never outside the day's awake hours (core isAwake, per weekday): a night block stays silent.
                val awake = runCatching { s.shared.isAwake(now) }.getOrDefault(true)
                if (p.planBuzz && !told && awake) Buzzer.play(context, Buzz.Event.BLOCK, if (Buzz.clean(p.buzz) == Buzz.OFF) Buzz.LIGHT else p.buzz)
            }
            dnd(context, PlanBells.inCritical(s.plan, minute))
        }
        armed = ""
        arm(context, date, s.plan)
    }

    /** [date] is today as you see it (Day starts at). */
    private fun isToday(date: String, now: LocalDateTime): Boolean = date == DayStart.today(now)

    /** Minutes from [date]'s midnight to [now]: past 1440 in the small hours of the day after. */
    private fun minuteOf(date: String, now: LocalDateTime): Int =
        runCatching { java.time.Duration.between(java.time.LocalDate.parse(date).atStartOfDay(), now).toMinutes().toInt() }
            .getOrDefault(now.hour * 60 + now.minute).coerceIn(0, 2 * 24 * 60)

    /** A setting changed: Do Not Disturb follows at once (on mid-block, or off), and the alarm is set again. */
    fun changed(context: Context) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val s = app.tracker.state.value
        val date = s.today?.date ?: return
        val now = LocalDateTime.now()
        dnd(context, isToday(date, now) && PlanBells.inCritical(s.plan, minuteOf(date, now)))
        armed = ""
        arm(context, date, s.plan)
    }

    /**
     * Do Not Disturb on for a critical block, off at its end, only when that setting is on and the phone gave
     * ObsiTime Do Not Disturb access. Never turns off a Do Not Disturb you turned on yourself.
     */
    fun dnd(context: Context, wantOn: Boolean) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val p = app.phone.value
        if (!p.criticalDnd && !p.dndByUs) return
        if (!DndPass.hasAccess(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val on = nm.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }
        when (PlanBells.dnd(wantOn && p.criticalDnd, on, p.dndByUs)) {
            true -> runCatching {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                app.phone.update { it.copy(dndByUs = true) }
                Log.i("ObsiTimeBuzz", "dnd on for a critical block")
            }
            false -> runCatching {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                app.phone.update { it.copy(dndByUs = false) }
                Log.i("ObsiTimeBuzz", "dnd off, critical block over")
            }
            null -> if (!wantOn && p.dndByUs) app.phone.update { it.copy(dndByUs = false) }
        }
    }
}
