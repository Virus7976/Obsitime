package app.obsitime.system

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.notify.TimeLinks
import app.obsitime.ObsiTimeApp
import app.obsitime.R
import app.obsitime.data.PhoneSettings
import app.obsitime.data.Plan
import app.obsitime.data.WakeHome
import app.obsitime.data.WakeNext
import app.obsitime.data.WakePlan
import app.obsitime.ui.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The wake alarm (Settings › Alarm): rings a lead before the first block of the plan, set with
 * [AlarmManager.setAlarmClock] so it shows in the status bar and as the phone's next alarm, like a clock app's.
 * Set again whenever the plan or a setting changes, at midnight, after a restart, a clock or zone change and an
 * update (all through [Alarms.armDaily]). The evening before, a quiet notice says when it rings, with Skip.
 *
 * Copied from open-source clocks: Fossify Clock (setAlarmClock with a show intent, re-arm on boot, time, zone and
 * update, a missed-alarm notice after the auto-stop) and yuriykulikov/AlarmClock (USE_EXACT_ALARM with
 * SCHEDULE_EXACT_ALARM up to Android 12, a full-screen alert activity in its own task).
 */
object WakeAlarm {
    const val RING = "app.obsitime.wake.RING"
    const val NOTICE = "app.obsitime.wake.NOTICE"
    const val SKIP = "app.obsitime.wake.SKIP"
    const val UNSKIP = "app.obsitime.wake.UNSKIP"
    const val TURN_ON = "app.obsitime.wake.TURN_ON"
    const val EXTRA_DATE = "wakeDate"
    const val EXTRA_SNOOZE = "wakeSnooze"
    const val EXTRA_TEST = "wakeTest"
    /** MainActivity's open value for Settings › Alarm. */
    const val OPEN = "alarm"

    const val CH_RING = "obsitime_wake_ring"
    const val CH_NOTICE = "obsitime_wake_notice"
    const val CH_AWAY = "obsitime_wake_away"
    const val ID_RING = 7301
    const val ID_NOTICE = 7302
    const val ID_MISSED = 7303

    private const val RC_RING = 7311
    private const val RC_SNOOZE = 7312
    private const val RC_NOTICE = 7313
    private const val RC_SHOW = 7314
    private const val TAG = "ObsiTimeWake"

    private var pending: Job? = null
    @Volatile private var lastArm = 0L

    fun rules(p: PhoneSettings) = WakePlan.Rules(
        lead = p.wakeLead.coerceIn(0, WakePlan.LEAD_MAX),
        days = p.wakeDays.filter { it in 1..7 }.toSet(),
        fallback = if (p.wakeFallback) TimeDates.parseHhmm(p.wakeFallbackAt) else null,
        skip = p.wakeSkip,
    )

    /** Exact alarms allowed: always below Android 12, else the phone's "Alarms and reminders" switch. */
    fun canExact(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
        runCatching { context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true }.getOrDefault(false)

    /** Android 14+: the alarm may cover the lock screen. */
    fun canFullScreen(context: Context): Boolean = Build.VERSION.SDK_INT < 34 ||
        runCatching { context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true }.getOrDefault(true)

    fun canNotify(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun openExactSettings(context: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        open(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${context.packageName}")))
    }

    fun openFullScreenSettings(context: Context) {
        if (Build.VERSION.SDK_INT < 34) return
        open(context, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:${context.packageName}")))
    }

    fun openNotificationSettings(context: Context) =
        open(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))

    private fun open(context: Context, i: Intent) {
        runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    fun channels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            // The ring's own notice is silent: the ring service plays the sound and the buzz itself.
            nm.createNotificationChannel(NotificationChannel(CH_RING, "Alarm ringing", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "The wake alarm while it rings"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
            nm.createNotificationChannel(NotificationChannel(CH_NOTICE, "Alarm the evening before", NotificationManager.IMPORTANCE_LOW).apply {
                description = "When tomorrow's alarm rings, with Skip"
            })
            nm.createNotificationChannel(NotificationChannel(CH_AWAY, "Alarm off or missed", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "The alarm is off because you're away, or it stopped on its own"
            })
        }
    }

    /** Set again soon: many changes in a row (a drag on the plan) set it once. [force] skips the 10-minute rest. */
    fun soon(context: Context, force: Boolean = true) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        if (!app.phone.value.wakeOn && app.phone.value.wakeNext == null) return
        if (!force && System.currentTimeMillis() - lastArm < 10 * 60_000L) return
        pending?.cancel()
        pending = app.tracker.scope.launch {
            delay(1_500)
            runCatching { armNow(app) }.onFailure { Log.w(TAG, "arm failed: ${it.message}") }
        }
    }

    /** Set it now from today's and the next two days' plans. */
    suspend fun armNow(app: ObsiTimeApp) {
        lastArm = System.currentTimeMillis()
        channels(app)
        val p = app.phone.value
        if (!p.wakeOn) {
            cancel(app, RC_RING); cancel(app, RC_NOTICE)
            if (p.wakeNext != null) app.phone.update { it.copy(wakeNext = null) }
            return
        }
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val plans = HashMap<String, List<Plan.Item>>()
        var failed = false
        for (i in 0..2) {
            val d = today.plusDays(i.toLong()).toString()
            val read = withTimeoutOrNull(8_000) { runCatching { app.tracker.readPlan(d) }.getOrNull() }
            if (read != null) plans[d] = read else failed = true
        }
        val zone = ZoneId.systemDefault()
        var ring = WakePlan.next(now, plans, rules(p))
        var next = ring?.let { WakeNext(it.date, WakePlan.epochMs(it.at, zone), it.path.orEmpty(), it.blockStart ?: -1, canExact(app)) }
        // A plan that could not be read (a slow folder after a restart) keeps the alarm already set for its day.
        val prev = p.wakeNext
        if (failed && prev != null && prev.at > System.currentTimeMillis() && prev.date != p.wakeSkip && (next == null || prev.at < next.at)) {
            next = prev.copy(exact = canExact(app)); ring = null
        }
        if (next == null) {
            cancel(app, RC_RING); cancel(app, RC_NOTICE)
            if (p.wakeNext != null) app.phone.update { it.copy(wakeNext = null) }
            Log.i(TAG, "no alarm to set")
            return
        }
        schedule(app, next)
        app.phone.update { it.copy(wakeNext = next) }
        armNotice(app, next)
        Log.i(TAG, "alarm ${next.date} at ${java.time.Instant.ofEpochMilli(next.at)} for '${next.path}' exact=${next.exact}")
    }

    private fun ringIntent(context: Context, date: String, snooze: Boolean, test: Boolean = false, rc: Int = RC_RING): PendingIntent =
        PendingIntent.getBroadcast(
            context, rc,
            Intent(context, WakeReceiver::class.java).setAction(RING).putExtra(EXTRA_DATE, date).putExtra(EXTRA_SNOOZE, snooze).putExtra(EXTRA_TEST, test),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun showIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, RC_SHOW,
        Intent(context, MainActivity::class.java).putExtra(TimeLinks.EXTRA_OPEN, OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** setAlarmClock when exact alarms are allowed; else the closest Android allows, and Settings says it may be late. */
    private fun at(context: Context, ms: Long, op: PendingIntent) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        if (canExact(context)) {
            val ok = runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(ms, showIntent(context)), op) }.isSuccess
            if (ok) return
        }
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, op) }
    }

    private fun schedule(context: Context, n: WakeNext) = at(context, n.at, ringIntent(context, n.date, snooze = false))

    /** Snooze: ring again in [minutes], the same alarm, past the home and tracking checks. */
    fun snooze(context: Context, date: String, minutes: Int) =
        at(context, System.currentTimeMillis() + minutes * 60_000L, ringIntent(context, date, snooze = true, rc = RC_SNOOZE))

    private fun cancel(context: Context, rc: Int) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val action = if (rc == RC_NOTICE) NOTICE else RING
        val pi = PendingIntent.getBroadcast(context, rc, Intent(context, WakeReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
        pi?.let { runCatching { am.cancel(it) }; it.cancel() }
    }

    /** The evening notice at its time the evening before the alarm's day, when that is still ahead and before the ring. */
    private fun armNotice(context: Context, n: WakeNext) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val p = app.phone.value
        if (!p.wakeNotice && !p.wakeHome) { cancel(context, RC_NOTICE); return }
        val minute = TimeDates.parseHhmm(p.wakeNoticeAt) ?: (21 * 60)
        val day = runCatching { LocalDate.parse(n.date) }.getOrNull() ?: return
        val at = WakePlan.epochMs(day.minusDays(1).atStartOfDay().plusMinutes(minute.toLong()), ZoneId.systemDefault())
        if (at <= System.currentTimeMillis() || at >= n.at) { cancel(context, RC_NOTICE); return }
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, RC_NOTICE, Intent(context, WakeReceiver::class.java).setAction(NOTICE).putExtra(EXTRA_DATE, n.date),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // A notice can come a few minutes late, so it is inexact and wakes nothing exactly.
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    // ------------------------------------------------------------ Words

    /** "6:30". */
    fun clock(ms: Long): String = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime()
        .let { TimeDates.hhmm(it.hour * 60 + it.minute) }

    /** "Alarm at 6:30 for Gym", or "Alarm at 7:00" on a day with no plan. */
    fun title(n: WakeNext): String = "Alarm at ${clock(n.at)}" + (leaf(n.path)?.let { " for $it" } ?: "")

    /** "Tomorrow, 30 min before Gym at 7:00" or "Tomorrow, no plan yet". */
    fun line(n: WakeNext, lead: Int): String {
        val day = WakePlan.dayWord(n.date, LocalDate.now())
        val block = leaf(n.path) ?: return "$day, no plan yet"
        val at = if (n.blockStart >= 0) TimeDates.hhmm(n.blockStart) else ""
        return if (lead <= 0) "$day, as $block starts" else "$day, ${TimeDates.duration(lead)} before $block at $at"
    }

    fun leaf(path: String): String? = path.takeIf { it.isNotBlank() }?.let { TimePaths.leafOf(it).ifEmpty { it } }

    // ------------------------------------------------------------ Notices

    private fun action(context: Context, action: String, date: String, rc: Int) = PendingIntent.getBroadcast(
        context, rc, Intent(context, WakeReceiver::class.java).setAction(action).putExtra(EXTRA_DATE, date),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** "Alarm at 6:30 for Gym" with Skip and Change; or, skipped, "Tomorrow's alarm is skipped" with Undo. */
    fun postEvening(context: Context, n: WakeNext?, skippedDate: String? = null) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        channels(context)
        val b = NotificationCompat.Builder(context, CH_NOTICE).setSmallIcon(R.drawable.ic_stat_time_alarm)
            .setCategory(NotificationCompat.CATEGORY_REMINDER).setOnlyAlertOnce(true).setAutoCancel(true)
            .setContentIntent(showIntent(context))
        if (skippedDate != null) {
            val day = WakePlan.dayWord(skippedDate, LocalDate.now())
            b.setContentTitle("$day's alarm is skipped").setContentText(n?.let { "Next: ${WakePlan.dayWord(it.date, LocalDate.now())} at ${clock(it.at)}" } ?: "No other alarm is set")
                .addAction(0, "Undo", action(context, UNSKIP, skippedDate, 7321))
        } else {
            n ?: return
            b.setContentTitle(title(n)).setContentText(line(n, app.phone.value.wakeLead))
                .addAction(0, "Skip", action(context, SKIP, n.date, 7322))
                .addAction(0, "Change", showIntent(context))
        }
        notify(context, ID_NOTICE, b.build())
    }

    /** "You're away, so tomorrow's alarm is off" with Turn it on. */
    fun postAway(context: Context, date: String, atRing: Boolean) {
        channels(context)
        val day = WakePlan.dayWord(date, LocalDate.now()).lowercase()
        val b = NotificationCompat.Builder(context, CH_AWAY).setSmallIcon(R.drawable.ic_stat_time_alarm)
            .setCategory(NotificationCompat.CATEGORY_STATUS).setAutoCancel(true).setContentIntent(showIntent(context))
        if (atRing) b.setContentTitle("You're away, so the alarm stayed quiet").setContentText("Only ring at home is on in Settings › Alarm")
        else b.setContentTitle("You're away, so $day's alarm is off").setContentText("Not on your home Wi-Fi. Tap Turn it on if you'll be home.")
            .addAction(0, "Turn it on", action(context, TURN_ON, date, 7323))
        notify(context, ID_NOTICE, b.build())
    }

    /** After a ring nobody stopped, or a quiet skip for tracking: says what happened, like a clock's missed alarm. */
    fun postMissed(context: Context, title: String, text: String) {
        channels(context)
        val b = NotificationCompat.Builder(context, CH_AWAY).setSmallIcon(R.drawable.ic_stat_time_alarm)
            .setCategory(NotificationCompat.CATEGORY_STATUS).setAutoCancel(true).setContentIntent(showIntent(context))
            .setContentTitle(title).setContentText(text)
        notify(context, ID_MISSED, b.build())
    }

    fun cancelNotice(context: Context) = runCatching { NotificationManagerCompat.from(context).cancel(ID_NOTICE) }

    @android.annotation.SuppressLint("MissingPermission")
    private fun notify(context: Context, id: Int, n: Notification) {
        runCatching { if (canNotify(context)) NotificationManagerCompat.from(context).notify(id, n) }
    }

    // ------------------------------------------------------------ Actions

    /** Skip [date]'s alarm (the notice, Settings, Review the day), and set the next one. */
    suspend fun skip(app: ObsiTimeApp, date: String) {
        app.phone.update { it.copy(wakeSkip = date) }
        armNow(app)
    }

    suspend fun unskip(app: ObsiTimeApp) {
        app.phone.update { it.copy(wakeSkip = "") }
        armNow(app)
    }

    /** The evening notice time: set the alarm from the plan as it is now, check home, and say when it rings. */
    suspend fun evening(app: ObsiTimeApp, date: String) {
        armNow(app)
        val p = app.phone.value
        val n = p.wakeNext?.takeIf { it.date == date } ?: return
        if (p.wakeHome && p.wakeHomes.isNotEmpty() && p.wakeAwayOk != date && WakeHome.eveningAway(WakeNet.now(app), p.wakeHomes)) {
            app.phone.update { it.copy(wakeAway = date) }
            postAway(app, date, atRing = false)
            return
        }
        if (p.wakeAway == date) app.phone.update { it.copy(wakeAway = "") }
        if (p.wakeNotice) postEvening(app, n)
    }

    /**
     * The alarm went off. Rings unless Only ring at home says you're away, or you're already tracking something you
     * started lately. A snooze rings with no checks: you were already woken here. Runs at once in the receiver, so the
     * ring service starts inside the window Android gives an alarm clock; the next alarm is set after.
     */
    fun fired(app: ObsiTimeApp, date: String, snooze: Boolean, test: Boolean) {
        val p = app.phone.value
        if (!test && !p.wakeOn) return
        if (!test && !snooze) {
            if (p.wakeHome && p.wakeAwayOk != date &&
                !WakeHome.shouldRing(true, WakeNet.now(app), p.wakeHomes, eveningAway = p.wakeAway == date)
            ) {
                Log.i(TAG, "away: quiet")
                postAway(app, date, atRing = true)
                return
            }
            // Only what is already read: a cold start rings rather than wait on the vault.
            val run = if (app.tracker.state.value.loaded) app.tracker.now() else null
            if (WakePlan.quietForTracking(p.wakeQuietIfTracking, run?.startMs, System.currentTimeMillis())) {
                Log.i(TAG, "tracking: quiet")
                postMissed(app, "You're already going, so the alarm stayed quiet", "${run?.path} is running")
                return
            }
        }
        val n = p.wakeNext?.takeIf { it.date == date }
        cancelNotice(app)
        WakeRingService.start(app, date, n?.path.orEmpty(), n?.blockStart ?: -1, test)
    }

    /** Settings › Alarm › Test: rings now the way it will in the morning, and stops on its own after a minute. */
    fun test(context: Context) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val n = app.phone.value.wakeNext
        WakeRingService.start(app, n?.date ?: LocalDate.now().toString(), n?.path.orEmpty(), n?.blockStart ?: -1, test = true)
    }
}

/** The wake alarm's own alarms and notice buttons. Not exported: only ObsiTime's own pending intents reach it. */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val date = intent.getStringExtra(WakeAlarm.EXTRA_DATE).orEmpty()
        if (intent.action == WakeAlarm.RING) {
            runCatching { WakeAlarm.fired(app, date, intent.getBooleanExtra(WakeAlarm.EXTRA_SNOOZE, false), intent.getBooleanExtra(WakeAlarm.EXTRA_TEST, false)) }
        }
        val done = goAsync()
        app.tracker.scope.launch {
            try {
                withTimeoutOrNull(9_000) {
                    when (intent.action) {
                        WakeAlarm.RING -> WakeAlarm.armNow(app)
                        WakeAlarm.NOTICE -> WakeAlarm.evening(app, date)
                        WakeAlarm.SKIP -> { WakeAlarm.skip(app, date); WakeAlarm.postEvening(app, app.phone.value.wakeNext, skippedDate = date) }
                        WakeAlarm.UNSKIP -> { WakeAlarm.unskip(app); app.phone.value.wakeNext?.let { WakeAlarm.postEvening(app, it) } ?: WakeAlarm.cancelNotice(app) }
                        WakeAlarm.TURN_ON -> {
                            app.phone.update { it.copy(wakeAwayOk = date, wakeAway = "") }
                            WakeAlarm.armNow(app)
                            app.phone.value.wakeNext?.let { WakeAlarm.postEvening(app, it) } ?: WakeAlarm.cancelNotice(app)
                        }
                    }
                }
            } finally { done.finish() }
        }
    }
}
