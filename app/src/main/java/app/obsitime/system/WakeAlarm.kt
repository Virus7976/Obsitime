package app.obsitime.system

import app.obsitime.data.Hm
import app.obsitime.data.OffClock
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
import app.obsitime.data.WakeVolume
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
 * update (all through [Alarms.armDaily]). The evening before, the one evening notice ([EveningCard]) says when it
 * rings, with Skip.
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
    const val VOLUME_UP = "app.obsitime.wake.VOLUME_UP"
    const val EXTRA_DATE = "wakeDate"
    const val EXTRA_SNOOZE = "wakeSnooze"
    const val EXTRA_TEST = "wakeTest"
    /** MainActivity's open value for Settings › Alarm. */
    const val OPEN = "alarm"

    const val CH_RING = "obsitime_wake_ring"
    const val CH_NOTICE = "obsitime_wake_notice"
    const val CH_AWAY = "obsitime_wake_away"
    const val ID_RING = TimeIds.WAKE_RING
    /** Older versions' evening notice; only cleared now. */
    const val ID_NOTICE = 7302
    const val ID_MISSED = TimeIds.WAKE_MISSED

    private const val RC_RING = 7311
    private const val RC_SNOOZE = 7312
    private const val RC_NOTICE = 7313
    private const val RC_SHOW = 7314
    private const val RC_TEST = 7316
    private const val TAG = "ObsiTimeWake"

    private var pending: Job? = null
    @Volatile private var lastArm = 0L

    fun rules(p: PhoneSettings) = WakePlan.Rules(
        lead = p.wakeLead.coerceIn(0, WakePlan.LEAD_MAX),
        days = p.wakeDays.filter { it in 1..7 }.toSet(),
        fallback = if (p.wakeFallback) TimeDates.parseHhmm(p.wakeFallbackAt) else null,
        skip = p.wakeSkip,
        rang = p.wakeRang,
    )

    /** Exact alarms allowed: always below Android 12, else the phone's "Alarms and reminders" switch. */
    fun canExact(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
        runCatching { context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true }.getOrDefault(false)

    /** Android 14+: the alarm may cover the lock screen. */
    fun canFullScreen(context: Context): Boolean = Build.VERSION.SDK_INT < 34 ||
        runCatching { context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true }.getOrDefault(true)

    fun canNotify(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /**
     * The "Alarm ringing" notice kind is on at high importance. Lowered or off (by a long press on a notice, or in
     * Android's settings), it can't open the ring screen. Channels keep what the user set, so this is read, never reset.
     */
    fun ringChannelOn(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return true
        val ch = nm.getNotificationChannel(CH_RING) ?: return true
        val groupOff = Build.VERSION.SDK_INT >= 28 && ch.group?.let { g -> nm.getNotificationChannelGroup(g)?.isBlocked } == true
        return ch.importance >= NotificationManager.IMPORTANCE_HIGH && !groupOff
    }

    /** "Appear on top": lets the ring screen open by itself when the full-screen notice can't. */
    fun canOverlay(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** The ring screen opens on its own over the lock screen: notices on, the ringing kind on, and full screen allowed. */
    fun ringScreenAllowed(context: Context): Boolean = canNotify(context) && ringChannelOn(context) && canFullScreen(context)

    /** What Settings › Alarm says is in the way of the ring screen, with its one-tap fix; null when nothing is. */
    fun ringScreenBlock(context: Context): RingBlock? = when {
        !canNotify(context) -> RingBlock.NOTICES
        !ringChannelOn(context) -> RingBlock.CHANNEL
        !canFullScreen(context) -> RingBlock.FULL_SCREEN
        else -> null
    }

    enum class RingBlock { NOTICES, CHANNEL, FULL_SCREEN }

    fun openOverlaySettings(context: Context) =
        open(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${context.packageName}")))

    fun openRingChannel(context: Context) {
        channels(context)
        open(context, Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, CH_RING))
    }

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
            // Beside the Time channels, so Android's list shows every ObsiTime kind together.
            runCatching { nm.createNotificationChannelGroup(android.app.NotificationChannelGroup("time", "Time")) }
            // The ring's own notice is silent: the ring service plays the sound and the buzz itself.
            nm.createNotificationChannel(NotificationChannel(CH_RING, "Alarm ringing", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "The wake alarm while it rings, over the lock screen."
                group = "time"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
            nm.createNotificationChannel(NotificationChannel(CH_AWAY, "Alarm off or quiet", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When the alarm is off or did not ring: alarms not allowed, away, already going, or it stopped on its own."
                group = "time"
            })
            // Tomorrow's alarm is a line in the evening notice now.
            if (nm.getNotificationChannel(CH_NOTICE) != null) nm.deleteNotificationChannel(CH_NOTICE)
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
        // The evening notice carries tomorrow's alarm: its time is set (or taken away) with the alarm's.
        cancel(app, RC_NOTICE)
        Alarms.armEvening(app)
        val p = app.phone.value
        if (!p.wakeOn) {
            cancel(app, RC_RING); cancel(app, RC_NOTICE)
            if (p.wakeNext != null) app.phone.update { it.copy(wakeNext = null) }
            sayVolume(app, set = false)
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
        // Alarms and reminders not allowed: nothing could ring on time, so the alarm is off and says so once.
        if (next != null && !canExact(app)) {
            cancel(app, RC_RING)
            if (p.wakeNext != null) app.phone.update { it.copy(wakeNext = null) }
            if (!app.phone.value.wakeExactSaid) {
                postNoExact(app)
                app.phone.update { it.copy(wakeExactSaid = true) }
            }
            Log.i(TAG, "exact alarms not allowed: off")
            return
        }
        if (p.wakeExactSaid) app.phone.update { it.copy(wakeExactSaid = false) }
        runCatching { NotificationManagerCompat.from(app).cancel(ID_NO_EXACT_TAG, ID_MISSED) }
        if (next == null) {
            cancel(app, RC_RING); cancel(app, RC_NOTICE)
            if (p.wakeNext != null) app.phone.update { it.copy(wakeNext = null) }
            sayVolume(app, set = false)
            Log.i(TAG, "no alarm to set")
            return
        }
        schedule(app, next)
        app.phone.update { it.copy(wakeNext = next) }
        sayRingScreen(app)
        sayVolume(app, set = true)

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

    /**
     * setAlarmClock, only: an inexact alarm may not start the ring from the background, so it would never ring.
     * Without "Alarms and reminders" the wake alarm is off, and Settings › Alarm and one notice say so. False = not set.
     *
     * The operation stays a broadcast. An activity operation was tried: Android 15 blocks an alarm clock's
     * activity from the background ("Background activity launch blocked", the system as sender does not lend its
     * right), so only the full-screen notice or "Appear on top" can open the ring screen by itself.
     */
    private fun at(context: Context, ms: Long, date: String, snooze: Boolean, test: Boolean, rc: Int): Boolean {
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        if (!canExact(context)) return false
        return runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(ms, showIntent(context)), ringIntent(context, date, snooze, test, rc)) }.isSuccess
    }

    private fun schedule(context: Context, n: WakeNext) = at(context, n.at, n.date, snooze = false, test = false, rc = RC_RING)

    /** Snooze: ring again in [minutes], the same alarm, past the home and tracking checks. */
    fun snooze(context: Context, date: String, minutes: Int) =
        at(context, System.currentTimeMillis() + minutes * 60_000L, date, snooze = true, test = false, rc = RC_SNOOZE)

    private fun cancel(context: Context, rc: Int) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val action = if (rc == RC_NOTICE) NOTICE else RING
        val pi = PendingIntent.getBroadcast(context, rc, Intent(context, WakeReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
        pi?.let { runCatching { am.cancel(it) }; it.cancel() }
    }

    /** Opens the ring screen from the app while it is on screen, which Android allows with no permission. */
    fun openRingScreen(context: Context) {
        val i = Intent(context, app.obsitime.ui.WakeRingActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        runCatching { context.startActivity(i) }.onFailure { Log.w(TAG, "ring screen could not open: ${it.message}") }
    }

    // ------------------------------------------------------------ Words

    /** "6:30". */
    fun clock(ms: Long): String = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime()
        .let { Hm.of(it.hour * 60 + it.minute) }

    /** "Alarm at 6:30 for Gym", or "Alarm at 7:00" on a day with no plan. */
    fun title(n: WakeNext): String = "Alarm at ${clock(n.at)}" + (leaf(n.path)?.let { " for $it" } ?: "")

    /** "Tomorrow, 30 min before Gym at 7:00" or "Tomorrow, no plan yet". */
    fun line(n: WakeNext, lead: Int): String {
        val day = WakePlan.dayWord(n.date, LocalDate.now())
        val block = leaf(n.path) ?: return "$day, no plan yet"
        val at = if (n.blockStart >= 0) Hm.of(n.blockStart) else ""
        return if (lead <= 0) "$day, as $block starts" else "$day, ${TimeDates.duration(lead)} before $block at $at"
    }

    fun leaf(path: String): String? = path.takeIf { it.isNotBlank() }?.let { TimePaths.leafOf(it).ifEmpty { it } }

    // ------------------------------------------------------------ Notices

    fun action(context: Context, action: String, date: String, rc: Int) = PendingIntent.getBroadcast(
        context, rc, Intent(context, WakeReceiver::class.java).setAction(action).putExtra(EXTRA_DATE, date),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** At ring time, away: "You're away, so the alarm stayed quiet". The evening's "You're away" is in [EveningCard]. */
    fun postAway(context: Context) {
        postMissed(context, "You're away, so the alarm stayed quiet", "Only ring at home is on in Settings › Alarm")
    }

    /** After a ring nobody stopped, or a quiet skip for tracking: says what happened, like a clock's missed alarm. */
    fun postMissed(context: Context, title: String, text: String) {
        channels(context)
        val b = NotificationCompat.Builder(context, CH_AWAY).setSmallIcon(R.drawable.ic_stat_time_alarm)
            .setCategory(NotificationCompat.CATEGORY_STATUS).setAutoCancel(true).setContentIntent(showIntent(context))
            .setContentTitle(title).setContentText(text)
        notify(context, ID_MISSED, b.build())
    }

    private const val ID_NO_EXACT_TAG = "exact"

    /** "Your alarm is off: allow alarms", with the fix. Tagged, so it is not the missed-alarm notice. */
    fun postNoExact(context: Context) {
        channels(context)
        val fix = PendingIntent.getActivity(
            context, 7315,
            if (Build.VERSION.SDK_INT >= 31) Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${context.packageName}"))
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(context, CH_AWAY).setSmallIcon(R.drawable.ic_stat_time_alarm)
            .setCategory(NotificationCompat.CATEGORY_ERROR).setAutoCancel(true).setContentIntent(showIntent(context))
            .setContentTitle("Your alarm is off: allow alarms")
            .setContentText("Android needs Alarms and reminders on for ObsiTime to ring on time.")
            .addAction(0, "Allow alarms", fix)
        runCatching { if (canNotify(context)) NotificationManagerCompat.from(context).notify(ID_NO_EXACT_TAG, ID_MISSED, b.build()) }
    }

    private const val ID_NO_SCREEN_TAG = "ringscreen"

    /**
     * The alarm is set but its ring screen can't open on its own (full screen not allowed, or the ringing notices
     * lowered): one notice with the fix, said once until it is fixed. It still rings, with a heads-up notice.
     */
    private fun sayRingScreen(app: ObsiTimeApp) {
        val block = ringScreenBlock(app)?.takeIf { !canOverlay(app) }
        val said = app.phone.value.wakeFullSaid
        if (block == null) {
            if (said) {
                app.phone.update { it.copy(wakeFullSaid = false) }
                runCatching { NotificationManagerCompat.from(app).cancel(ID_NO_SCREEN_TAG, ID_MISSED) }
            }
            return
        }
        // Notices off: nothing can say it; Settings › Alarm does.
        if (said || block == RingBlock.NOTICES) return
        postNoRingScreen(app, block)
        app.phone.update { it.copy(wakeFullSaid = true) }
    }

    @android.annotation.SuppressLint("MissingPermission")
    internal fun postNoRingScreen(context: Context, block: RingBlock) {
        channels(context)
        val fix = if (block == RingBlock.CHANNEL)
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, CH_RING)
        else if (Build.VERSION.SDK_INT >= 34) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:${context.packageName}"))
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
        val pi = PendingIntent.getActivity(context, 7317, fix, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(context, CH_AWAY).setSmallIcon(R.drawable.ic_stat_time_alarm)
            .setCategory(NotificationCompat.CATEGORY_ERROR).setAutoCancel(true).setContentIntent(showIntent(context))
            .setContentTitle("Your alarm can't cover the lock screen")
            .setContentText(if (block == RingBlock.CHANNEL) "Alarm ringing notices are turned down, so it rings with only a notice." else "It rings with only a notice and the screen stays off.")
            .addAction(0, if (block == RingBlock.CHANNEL) "Turn them up" else "Allow full screen", pi)
        runCatching { if (canNotify(context)) NotificationManagerCompat.from(context).notify(ID_NO_SCREEN_TAG, ID_MISSED, b.build()) }
    }

    // ------------------------------------------------------------ Volume

    private const val ID_VOLUME_TAG = "volume"

    /** The alarm volume now and its full, or null when the phone gives none. */
    fun alarmVolume(context: Context): Pair<Int, Int>? = runCatching {
        val am = context.getSystemService(android.media.AudioManager::class.java) ?: return null
        am.getStreamVolume(android.media.AudioManager.STREAM_ALARM) to am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM)
    }.getOrNull()

    /** Do Not Disturb on Total silence: the one setting that silences alarms too (DeskClock's check). */
    fun totalSilence(context: Context): Boolean = runCatching {
        context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE
    }.getOrDefault(false)

    /** What would keep the alarm from being heard ([WakeVolume.problem]), or null. */
    fun volumeProblem(context: Context): WakeVolume.Problem? {
        val p = (context.applicationContext as? ObsiTimeApp)?.phone?.value ?: return null
        val (v, max) = alarmVolume(context) ?: return null
        return WakeVolume.problem(v, max, p.wakeVolumeMin, totalSilence(context), buzzOnly = p.wakeSound == app.obsitime.data.WAKE_SILENT)
    }

    /** "It's at 14%. Tap to turn it up to 71%". */
    fun volumeLine(context: Context): String {
        val (v, max) = alarmVolume(context) ?: return ""
        return "It's at ${WakeVolume.percent(v, max)}%. Tap to turn it up to ${WakeVolume.percent(WakeVolume.fixVolume(v, max), max)}%"
    }

    /** "Turn it up": the alarm volume to DeskClock's Unmute level, and the notice about it goes. [show] shows the slider. */
    fun turnUp(context: Context, show: Boolean) {
        val am = context.getSystemService(android.media.AudioManager::class.java) ?: return
        runCatching {
            val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM)
            val v = am.getStreamVolume(android.media.AudioManager.STREAM_ALARM)
            am.setStreamVolume(android.media.AudioManager.STREAM_ALARM, WakeVolume.fixVolume(v, max), if (show) android.media.AudioManager.FLAG_SHOW_UI else 0)
        }.onFailure { Log.w(TAG, "volume not set: ${it.message}") }
        (context.applicationContext as? ObsiTimeApp)?.let { sayVolume(it, set = true) }
    }

    fun openDnd(context: Context) = open(context, Intent("android.settings.ZEN_MODE_SETTINGS"))

    /**
     * The alarm is set and would not be heard (volume low, or Total silence): one notice with the fix, once a day,
     * taken away when fixed. [set] false: no alarm is set, so any such notice goes.
     */
    private fun sayVolume(app: ObsiTimeApp, set: Boolean) {
        val problem = if (set) volumeProblem(app) else null
        val said = app.phone.value.wakeVolSaid
        when (WakeVolume.say(problem, said, LocalDate.now().toString())) {
            WakeVolume.Say.CLEAR -> {
                app.phone.update { it.copy(wakeVolSaid = "") }
                runCatching { NotificationManagerCompat.from(app).cancel(ID_VOLUME_TAG, ID_MISSED) }
            }
            WakeVolume.Say.POST -> {
                postVolume(app, problem ?: return)
                app.phone.update { it.copy(wakeVolSaid = LocalDate.now().toString()) }
            }
            WakeVolume.Say.NONE -> Unit
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    internal fun postVolume(context: Context, problem: WakeVolume.Problem) {
        channels(context)
        val b = NotificationCompat.Builder(context, CH_AWAY).setSmallIcon(R.drawable.ic_stat_time_alarm)
            .setCategory(NotificationCompat.CATEGORY_ERROR).setAutoCancel(true).setContentIntent(showIntent(context))
        if (problem == WakeVolume.Problem.SILENCE) {
            val pi = PendingIntent.getActivity(context, 7318, Intent("android.settings.ZEN_MODE_SETTINGS"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            b.setContentTitle("Do Not Disturb silences the alarm")
                .setContentText("It's on Total silence, so the alarm won't make a sound.")
                .addAction(0, "Change it", pi)
        } else {
            val pct = alarmVolume(context)?.let { (v, max) -> WakeVolume.percent(v, max) } ?: 0
            b.setContentTitle("Alarm volume is low")
                .setContentText("It's at $pct%, so the alarm may not wake you.")
                .addAction(0, "Turn it up", PendingIntent.getBroadcast(
                    context, 7319, Intent(context, WakeReceiver::class.java).setAction(VOLUME_UP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ))
        }
        runCatching { if (canNotify(context)) NotificationManagerCompat.from(context).notify(ID_VOLUME_TAG, ID_MISSED, b.build()) }
    }

    fun cancelNotice(context: Context) = runCatching { NotificationManagerCompat.from(context).cancel(ID_NOTICE) }

    @android.annotation.SuppressLint("MissingPermission")
    private fun notify(context: Context, id: Int, n: Notification) {
        runCatching { if (canNotify(context)) NotificationManagerCompat.from(context).notify(id, n) }
    }

    // ------------------------------------------------------------ Actions

    /** Skip [date]'s alarm (the evening notice, Settings, Review the day), and set the next one. */
    suspend fun skip(app: ObsiTimeApp, date: String) {
        app.phone.update { it.copy(wakeSkip = date) }
        armNow(app)
        EveningCard.alarmChanged(app)
    }

    suspend fun unskip(app: ObsiTimeApp) {
        app.phone.update { it.copy(wakeSkip = "") }
        armNow(app)
        EveningCard.alarmChanged(app)
    }

    /** "Turn it on" after the evening found you away: it rings at [date] after all. */
    suspend fun turnOn(app: ObsiTimeApp, date: String) {
        app.phone.update { it.copy(wakeAwayOk = date, wakeAway = "") }
        armNow(app)
        EveningCard.alarmChanged(app)
    }

    /**
     * The evening notice's time: set the alarm from the plan as it is now, check home, and say what the evening
     * notice should about [date]'s alarm ([EveningCard.alarmPart]).
     */
    suspend fun evening(app: ObsiTimeApp, date: String): app.obsitime.data.EveningDigest.Alarm? {
        if (!app.phone.value.wakeOn) return null
        armNow(app)
        val p = app.phone.value
        val n = p.wakeNext?.takeIf { it.date == date }
        if (n != null && p.wakeHome && p.wakeHomes.isNotEmpty() && p.wakeAwayOk != date && WakeHome.eveningAway(WakeNet.now(app), p.wakeHomes)) {
            app.phone.update { it.copy(wakeAway = date) }
        } else if (p.wakeAway == date) app.phone.update { it.copy(wakeAway = "") }
        return EveningCard.alarmPart(app, date)
    }

    /**
     * The alarm went off. Rings unless Only ring at home says you're away, or you're already tracking something you
     * started lately. A snooze rings with no checks: you were already woken here. Runs at once in the receiver, so the
     * ring service starts inside the window Android gives an alarm clock; the next alarm is set after.
     */
    fun fired(app: ObsiTimeApp, date: String, snooze: Boolean, test: Boolean) {
        val p = app.phone.value
        if (!test && !p.wakeOn) return
        // Once a day, rung or kept quiet: a block moved later after this must not ring again ([WakePlan.Rules.rang]).
        if (!test && !snooze) app.phone.update { it.copy(wakeRang = date) }
        if (!test && !snooze) {
            if (p.wakeHome && p.wakeAwayOk != date &&
                !WakeHome.shouldRing(true, WakeNet.now(app), p.wakeHomes, eveningAway = p.wakeAway == date)
            ) {
                Log.i(TAG, "away: quiet")
                postAway(app)
                return
            }
            // Only what is already read: a cold start rings rather than wait on the vault.
            val run = if (app.tracker.state.value.loaded) app.tracker.now() else null
            // Off the clock (Sleep, a nap) running is not "already going": the alarm is what ends it.
            val asleep = app.tracker.state.value.running?.let { OffClock.current.isOff(it) } == true
            if (!asleep && WakePlan.quietForTracking(p.wakeQuietIfTracking, run?.startMs, System.currentTimeMillis())) {
                Log.i(TAG, "tracking: quiet")
                postMissed(app, "You're already going, so the alarm stayed quiet", "${run?.path} is running")
                return
            }
        }
        val n = p.wakeNext?.takeIf { it.date == date }
        cancelNotice(app)
        WakeRingService.start(app, date, n?.path.orEmpty(), n?.blockStart ?: -1, test)
    }

    /**
     * A test ring in [seconds] through setAlarmClock, the same path as the morning's, so it can be checked with the
     * app closed and the phone locked (Settings › Alarm › Test with the phone locked, and app.obsitime.debug.TestRing).
     * A test ring writes nothing and leaves the real alarm as it is.
     */
    fun testIn(context: Context, seconds: Int): Boolean {
        val n = (context.applicationContext as? ObsiTimeApp)?.phone?.value?.wakeNext
        return at(context, System.currentTimeMillis() + seconds.coerceAtLeast(1) * 1_000L, n?.date ?: LocalDate.now().toString(), snooze = false, test = true, rc = RC_TEST)
    }

    /**
     * Settings › Alarm › Test: rings now the way it will in the morning, and stops on its own after a minute. The app
     * is on screen, so the ring screen opens from here at once, with no permission needed.
     */
    fun test(context: Context) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val n = app.phone.value.wakeNext
        WakeRingService.start(app, n?.date ?: LocalDate.now().toString(), n?.path.orEmpty(), n?.blockStart ?: -1, test = true, shown = true)
        openRingScreen(context)
    }
}

/** The wake alarm's own alarms and notice buttons. Not exported: only ObsiTime's own pending intents reach it. */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val date = intent.getStringExtra(WakeAlarm.EXTRA_DATE).orEmpty()
        if (intent.action == WakeAlarm.RING) {
            val test = intent.getBooleanExtra(WakeAlarm.EXTRA_TEST, false)
            runCatching { WakeAlarm.fired(app, date, intent.getBooleanExtra(WakeAlarm.EXTRA_SNOOZE, false), test) }
            // A test ring leaves the real alarm as it is.
            if (test) return
        }
        val done = goAsync()
        app.tracker.scope.launch {
            try {
                withTimeoutOrNull(9_000) {
                    when (intent.action) {
                        WakeAlarm.RING -> WakeAlarm.armNow(app)
                        // An evening alarm set by an older version: the evening notice says it now.
                        WakeAlarm.NOTICE -> WakeAlarm.armNow(app)
                        WakeAlarm.SKIP -> WakeAlarm.skip(app, date)
                        WakeAlarm.UNSKIP -> WakeAlarm.unskip(app)
                        WakeAlarm.TURN_ON -> WakeAlarm.turnOn(app, date)
                        WakeAlarm.VOLUME_UP -> WakeAlarm.turnUp(app, show = false)
                    }
                }
            } finally { done.finish() }
        }
    }
}
