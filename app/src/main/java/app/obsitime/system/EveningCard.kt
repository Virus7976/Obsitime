package app.obsitime.system

import app.obsitime.data.DayStart
import app.obsitime.data.Hm
import app.obsitime.data.WakePlan
import app.obsitime.R
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.obsi.core.notify.NoticeKit
import app.obsi.core.time.TimeDates
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.time.notify.TimeLinks
import app.obsi.core.time.notify.TimeNotifications
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DayReview
import app.obsitime.data.EveningDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The one evening notice ([EveningDigest]), on the Evening channel, at the evening time (Settings › Notifications ›
 * In the evening): how the day went with Review, time not tracked with Fill in, goals still open with Start, and
 * tomorrow's alarm with Skip. It goes out once a day. Its buttons redraw it in place, quietly.
 * Same id as core's evening check, so core's cancelEvening still clears it.
 */
object EveningCard {
    private val ID = TimeNotifications.EVENING_ID
    /** [TimeActions.EXTRA_FROM] on its goal Start, so the receiver redraws the card without goals. */
    const val FROM = "evening"

    /** Minute of the day the evening notice comes: Review from on this phone, else Hours' "Rate the day from". */
    fun minute(app: ObsiTimeApp): Int = DayReview.reviewMinute(app.phone.value.reviewAt, app.phone.value.cachedShared)

    /** "20:00", for Settings' subtitles. */
    fun clock(app: ObsiTimeApp): String = Hm.of(minute(app))

    /** True when any part of the evening notice is on, so its alarm is set. */
    fun anyOn(app: ObsiTimeApp): Boolean = app.phone.value.let { p ->
        p.evening || p.reviewNudge || p.goalNudge || (p.wakeOn && (p.wakeNotice || p.wakeHome))
    }

    /** The next time the evening notice comes, ms. */
    fun nextAt(app: ObsiTimeApp, now: LocalDateTime = LocalDateTime.now()): Long {
        var at = now.toLocalDate().atStartOfDay().plusMinutes(minute(app).toLong())
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** When the next day begins after [now] with the day starting at [start] minutes. */
    fun nextDayStart(now: LocalDateTime, start: Int): LocalDateTime {
        val at = now.toLocalDate().atStartOfDay().plusMinutes(start.toLong())
        return if (at.isAfter(now)) at else at.plusDays(1)
    }

    fun showing(context: Context): Boolean = runCatching {
        context.getSystemService(NotificationManager::class.java)?.activeNotifications?.any { it.id == ID } == true
    }.getOrDefault(false)

    /** Posts [c] (or takes the card away when it is empty). [heard]: may make a sound; redraws never do. */
    @android.annotation.SuppressLint("MissingPermission")
    fun post(app: ObsiTimeApp, c: EveningDigest.Card, heard: Boolean) {
        app.phone.update { it.copy(eveningCard = c) }
        val (title, lines) = EveningDigest.words(c) ?: run { cancel(app); return }
        val nm = NotificationManagerCompat.from(app)
        if (!nm.areNotificationsEnabled()) return
        Notices.ensure(app)
        val t = app.targets
        val lead = EveningDigest.lead(c)
        val review = TimeNotifications.activity(app, t.main, 9302) { putString(TimeLinks.EXTRA_OPEN, RateNudge.OPEN) }
        val fill = TimeNotifications.activity(app, t.main, 9300) {
            putString(TimeLinks.EXTRA_OPEN, TimeLinks.OPEN_GAPS)
            putString(TimeLinks.EXTRA_DATE, c.date)
        }
        val today = TimeNotifications.activity(app, t.main, 9303) { putString(TimeLinks.EXTRA_OPEN, TimeLinks.OPEN_TODAY) }
        val goalStart = c.goalPath.takeIf { it.isNotBlank() && c.goals != null }?.let { path ->
            TimeActions.startLabel(path) to NoticeKit.broadcast(app, t.receiver, 9304, TimeActions.START) {
                putString(TimeActions.EXTRA_PATH, path)
                putString(TimeActions.EXTRA_FROM, FROM)
            }
        }
        val content = when (lead) {
            EveningDigest.Lead.REVIEW -> review
            EveningDigest.Lead.UNTRACKED -> fill
            EveningDigest.Lead.GOALS -> today
            else -> WakeAlarm.showIntent(app)
        }
        // Gone when the day ends (midnight, or the day start with Day starts at): "today" means nothing tomorrow.
        val untilMidnight = java.time.Duration.between(LocalDateTime.now(), nextDayStart(LocalDateTime.now(), DayStart.current)).toMillis()
        val b = NotificationCompat.Builder(app, TimeChannels.EVENING)
            .setSmallIcon(if (lead == EveningDigest.Lead.ALARM) R.drawable.ic_stat_time_alarm else t.smallIcon)
            .setColor(TimeNotifications.accent(app))
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(app, TimeChannels.EVENING).setSmallIcon(t.smallIcon).setColor(TimeNotifications.accent(app))
                    .setContentTitle(if (lead == EveningDigest.Lead.ALARM) title else "Your evening check").setContentText("Unlock to see it").build(),
            )
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(!heard)
            .setContentIntent(content)
            .setTimeoutAfter(untilMidnight.coerceAtLeast(60_000L))
        // The lead's button first, then the alarm's, then a goal's Start when there is room.
        when (lead) {
            EveningDigest.Lead.REVIEW -> b.addAction(0, "Review", review)
            EveningDigest.Lead.UNTRACKED -> b.addAction(0, "Fill in", fill)
            EveningDigest.Lead.GOALS -> goalStart?.let { (label, pi) -> b.addAction(0, label, pi) } ?: b.addAction(0, "Open", today)
            else -> {}
        }
        c.alarm?.let { a ->
            val action = when (a.state) {
                EveningDigest.Alarm.State.SET -> WakeAlarm.SKIP
                EveningDigest.Alarm.State.SKIPPED -> WakeAlarm.UNSKIP
                EveningDigest.Alarm.State.AWAY -> WakeAlarm.TURN_ON
            }
            b.addAction(0, EveningDigest.alarmAction(a), WakeAlarm.action(app, action, a.date, 7322))
            if (lead == EveningDigest.Lead.ALARM && a.state == EveningDigest.Alarm.State.SET) b.addAction(0, "Change", WakeAlarm.showIntent(app))
        }
        if (lead != EveningDigest.Lead.GOALS) goalStart?.let { (label, pi) -> b.addAction(0, label, pi) }
        // The one thing for tomorrow, typed right on the card, when there is room and none is set yet.
        val tomorrow = TimeDates.addDays(c.date, 1)
        @android.annotation.SuppressLint("RestrictedApi")
        val room = b.mActions.size < 3
        if (room && app.tracker.state.value.vault && app.phone.value.oneThingFor != tomorrow) {
            val (pi, input) = PyramidNotice.oneThingReply(app, t.receiver, tomorrow)
            b.addAction(NotificationCompat.Action.Builder(0, "One thing for tomorrow", pi).addRemoteInput(androidx.core.app.RemoteInput.Builder(input.resultKey).setLabel(input.label).build()).setAllowGeneratedReplies(false).build())
        }
        runCatching { nm.notify(ID, b.build()) }
    }

    /** Tomorrow's one thing was set from the card: it redraws without the reply. */
    fun oneThingSet(app: ObsiTimeApp) = redraw(app) { it }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(ID) }
    }

    /** Redraws the card through [change] when it is showing today; else only keeps the change for later. */
    fun redraw(app: ObsiTimeApp, change: (EveningDigest.Card) -> EveningDigest.Card) {
        val c = app.phone.value.eveningCard ?: return
        val next = change(c)
        if (!showing(app) || c.date != DayStart.today(LocalDateTime.now())) { app.phone.update { it.copy(eveningCard = next) }; return }
        if (next.empty) { app.phone.update { it.copy(eveningCard = next) }; cancel(app); return }
        post(app, next, heard = false)
    }

    /** Tomorrow's alarm as the card says it, from what is set now. Null when the alarm is off or has nothing to say. */
    fun alarmPart(app: ObsiTimeApp, date: String): EveningDigest.Alarm? {
        val p = app.phone.value
        if (!p.wakeOn) return null
        if (p.wakeAway == date) return EveningDigest.Alarm(date, "", "", EveningDigest.Alarm.State.AWAY)
        if (!p.wakeNotice) return null
        if (p.wakeSkip == date) {
            val next = p.wakeNext
            val line = next?.let { "Next: ${WakePlan.dayWord(it.date, LocalDate.now())} at ${WakeAlarm.clock(it.at)}" } ?: "No other alarm is set"
            return EveningDigest.Alarm(date, "", line, EveningDigest.Alarm.State.SKIPPED)
        }
        val n = p.wakeNext?.takeIf { it.date == date } ?: return null
        return EveningDigest.Alarm(date, WakeAlarm.title(n), WakeAlarm.line(n, p.wakeLead), EveningDigest.Alarm.State.SET)
    }

    /** The alarm changed (Skip, Undo, Turn it on): the card shows it now. */
    fun alarmChanged(app: ObsiTimeApp) {
        val c = app.phone.value.eveningCard ?: return
        val date = c.alarm?.date ?: LocalDate.now().plusDays(1).toString()
        redraw(app) { EveningDigest.withAlarm(it, alarmPart(app, date)) }
    }
}
