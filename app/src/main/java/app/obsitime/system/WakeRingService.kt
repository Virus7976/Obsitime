package app.obsitime.system

import app.obsitime.data.Hm
import app.obsitime.data.OffClock
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsitime.ObsiTimeApp
import app.obsitime.R
import app.obsitime.data.Buzz
import app.obsitime.data.WAKE_SILENT
import app.obsitime.data.WakeMission
import app.obsitime.data.WakePlan
import app.obsitime.data.WakeVolume
import app.obsitime.ui.WakeRingActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The wake alarm ringing: a foreground service so it keeps going with the screen off, and a full-screen notice that
 * opens [WakeRingActivity] over the lock screen (a heads-up card when the phone is in use).
 *
 * Gentle start: it buzzes alone for a few seconds, then the sound grows from quiet to full over the time set. The
 * sound plays as an alarm (USAGE_ALARM), so Do Not Disturb's alarm rule applies, and it takes audio focus so music
 * pauses. A muted alarm volume is raised to half for the ring (or to Lowest ring volume, when set) and put back after. It stops on its own after the
 * limit set, and says so. A wake lock is held only while it rings, with a timeout.
 *
 * Foreground service type: mediaPlayback, since what it does in the background is play the alarm sound; that
 * type may start from an exact alarm and needs no Play declaration form. Patterns from Fossify Clock's AlarmService
 * (looping MediaPlayer on USAGE_ALARM, a repeating vibration, auto-dismiss with a missed-alarm notice, volume put
 * back) and AOSP DeskClock (audio focus, a timed wake lock).
 */
class WakeRingService : Service() {
    data class Ringing(val date: String, val path: String, val blockStart: Int, val since: Long, val test: Boolean)

    companion object {
        private const val START = "app.obsitime.wake.ring.START"
        private const val STOP = "app.obsitime.wake.ring.STOP"
        private const val SNOOZE = "app.obsitime.wake.ring.SNOOZE"
        private const val REPOST = "app.obsitime.wake.ring.REPOST"
        private const val TAG = "ObsiTimeWake"
        private const val BUZZ_FIRST_MS = 8_000L
        private const val TEST_LIMIT_MS = 60_000L

        private val _ringing = MutableStateFlow<Ringing?>(null)
        /** The alarm ringing now, or null. The ring screen follows it and closes when it ends. */
        val ringing: StateFlow<Ringing?> = _ringing

        /** When a ring was last asked for: the ring screen, opened at the same moment, waits this long for it. */
        @Volatile var startAsked = 0L
            private set

        /** [shown]: the ring screen was opened already (by the alarm's own activity or the app), so not again. */
        fun start(context: Context, date: String, path: String, blockStart: Int, test: Boolean, shown: Boolean = false) {
            startAsked = System.currentTimeMillis()
            val i = Intent(context, WakeRingService::class.java).setAction(START)
                .putExtra("date", date).putExtra("path", path).putExtra("block", blockStart).putExtra("test", test).putExtra("shown", shown)
            runCatching { ContextCompat.startForegroundService(context, i) }
                .onFailure { e ->
                    Log.w(TAG, "ring could not start: ${e.message}")
                    WakeAlarm.postMissed(context, "The alarm could not ring", "Open ObsiTime and check Settings › Alarm")
                }
        }

        /** The mission was done (or the button tapped): stop, buzz, and start the first block when that is on. */
        fun done(context: Context) = send(context, STOP)

        fun snooze(context: Context) = send(context, SNOOZE)

        private fun send(context: Context, action: String) {
            if (_ringing.value == null) return
            runCatching { context.startService(Intent(context, WakeRingService::class.java).setAction(action)) }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var wake: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private var volumeBefore = -1
    private var rampStep = 0
    private var notification: Notification? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> begin(intent)
            STOP -> end(stoppedByYou = true)
            SNOOZE -> snoozeNow()
            REPOST -> notification?.let { n -> runCatching { NotificationManagerCompat.from(this).notify(WakeAlarm.ID_RING, n) } }
            // Restarted by the system with no intent: nothing to ring for.
            else -> if (_ringing.value == null) { stopSelf(); return START_NOT_STICKY }
        }
        return START_NOT_STICKY
    }

    private fun app() = application as ObsiTimeApp

    private fun begin(intent: Intent) {
        val r = Ringing(
            intent.getStringExtra("date").orEmpty(), intent.getStringExtra("path").orEmpty(), intent.getIntExtra("block", -1),
            System.currentTimeMillis(), intent.getBooleanExtra("test", false),
        )
        val p = app().phone.value
        if (_ringing.value != null) stopSound()
        _ringing.value = r
        WakeAlarm.channels(this)
        val n = buildNotification(r)
        notification = n
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= 29) startForeground(WakeAlarm.ID_RING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(WakeAlarm.ID_RING, n)
        }.onFailure { Log.w(TAG, "foreground failed: ${it.message}") }.isSuccess
        if (!ok) { _ringing.value = null; stopSelf(); return }
        // "Appear on top" allowed: the ring screen opens itself, over another app too, like a clock's. Without it the
        // full-screen notice opens it; when that is not allowed either, this is tried anyway and Android may block it.
        if (!intent.getBooleanExtra("shown", false) && (WakeAlarm.canOverlay(this) || !WakeAlarm.ringScreenAllowed(this))) openRingScreen()
        val limitMs = if (r.test) TEST_LIMIT_MS else p.wakeLimit.coerceIn(1, 120) * 60_000L
        wake = runCatching {
            getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ObsiTime:wake")?.apply { acquire(limitMs + 60_000L) }
        }.getOrNull()
        if (p.wakeVibrate) vibrate()
        val ramp = p.wakeRamp.coerceIn(0, 600)
        if (p.wakeSound != WAKE_SILENT) {
            if (ramp > 0 && p.wakeVibrate) handler.postDelayed({ play(p.wakeSound, ramp) }, BUZZ_FIRST_MS) else play(p.wakeSound, ramp)
        }
        handler.postDelayed({ limitReached(r, limitMs) }, limitMs)
        Log.i(TAG, "ringing ${r.date} '${r.path}' test=${r.test}")
    }

    /**
     * Opens the ring screen straight away. Android lets a background app do that only with "Appear on top" allowed
     * (as Fossify Clock asks for); without it the start is blocked, and the sound and the heads-up notice are left.
     */
    private fun openRingScreen() {
        val i = Intent(this, WakeRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        runCatching { startActivity(i) }.onFailure { Log.w(TAG, "ring screen could not open: ${it.message}") }
        Log.i(TAG, "ring screen asked to open, overlay=${WakeAlarm.canOverlay(this)}")
    }

    private fun buildNotification(r: Ringing): Notification {
        val full = PendingIntent.getActivity(
            this, 7331, Intent(this, WakeRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val repost = PendingIntent.getService(this, 7332, Intent(this, WakeRingService::class.java).setAction(REPOST), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val p = app().phone.value
        val block = WakeAlarm.leaf(r.path)
        val title = if (block != null && r.blockStart >= 0) "$block at ${Hm.of(r.blockStart)}" else "Time to get up"
        val mission = WakeMission.effective(p.wakeMission, p.wakeCode)
        val text = when (mission) {
            WakeMission.CODE -> "Scan your code to stop it"
            WakeMission.NFC -> "Tap your NFC tag to stop it"
            else -> "Open to stop it"
        }
        val b = NotificationCompat.Builder(this, WakeAlarm.CH_RING).setSmallIcon(R.drawable.ic_stat_time_alarm)
            .setContentTitle(title).setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOngoing(true).setAutoCancel(false)
            .setFullScreenIntent(full, true).setContentIntent(full).setDeleteIntent(repost)
            // No setSilent: a silenced notice never opens full screen. The channel itself has no sound or buzz.
        // Only the plain button mission may stop from the notice; a code or tag needs the ring screen.
        if (mission == WakeMission.BUTTON) b.addAction(0, "Stop", full)
        return b.build()
    }

    private fun alarmAttrs() = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    private fun play(sound: String, rampSec: Int) {
        val am = getSystemService(AudioManager::class.java)
        runCatching {
            if (am != null) {
                // Read again right at the ring: a volume turned down since the evening is lifted too.
                val cur = am.getStreamVolume(AudioManager.STREAM_ALARM)
                val want = WakeVolume.ringVolume(cur, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), app().phone.value.wakeVolumeMin)
                if (want > cur) {
                    volumeBefore = cur
                    am.setStreamVolume(AudioManager.STREAM_ALARM, want, 0)
                }
                if (Build.VERSION.SDK_INT >= 26) {
                    focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(alarmAttrs()).build().also { am.requestAudioFocus(it) }
                }
            }
        }
        val uri = sound.takeIf { it.isNotEmpty() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val candidates = listOfNotNull(
            uri,
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        )
        // A picked sound that was deleted falls back to the phone's alarm sound, then any sound at all.
        for (u in candidates) {
            val mp = runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(alarmAttrs())
                    setDataSource(this@WakeRingService, u)
                    isLooping = true
                    prepare()
                }
            }.getOrNull() ?: continue
            player = mp
            val start = if (rampSec > 0) 0.05f else 1f
            mp.setVolume(start, start)
            runCatching { mp.start() }
            if (rampSec > 0) ramp(rampSec)
            return
        }
        Log.w(TAG, "no sound could play; buzz only")
        if (!app().phone.value.wakeVibrate) vibrate()
    }

    private fun ramp(rampSec: Int) {
        val steps = (rampSec * 2).coerceAtLeast(1)
        rampStep = 0
        val tick = object : Runnable {
            override fun run() {
                val mp = player ?: return
                rampStep++
                // Grows on a curve: loudness is heard in steps of ratio, not of size.
                val f = (rampStep.toFloat() / steps).coerceIn(0f, 1f)
                val v = (0.05f + 0.95f * f * f)
                runCatching { mp.setVolume(v, v) }
                if (rampStep < steps) handler.postDelayed(this, 500)
            }
        }
        handler.postDelayed(tick, 500)
    }

    private fun vibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)

    private fun vibrate() {
        runCatching {
            val v = vibrator() ?: return
            if (!v.hasVibrator()) return
            val effect = VibrationEffect.createWaveform(longArrayOf(0, 600, 400, 600, 1200), 0)
            if (Build.VERSION.SDK_INT >= 33) v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            else @Suppress("DEPRECATION") v.vibrate(effect, alarmAttrs())
        }
    }

    private fun stopSound() {
        handler.removeCallbacksAndMessages(null)
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { vibrator()?.cancel() }
        val am = getSystemService(AudioManager::class.java)
        runCatching { focus?.let { am?.abandonAudioFocusRequest(it) } }
        focus = null
        if (volumeBefore >= 0) runCatching { am?.setStreamVolume(AudioManager.STREAM_ALARM, volumeBefore, 0) }
        volumeBefore = -1
        runCatching { if (wake?.isHeld == true) wake?.release() }
        wake = null
    }

    private fun limitReached(r: Ringing, limitMs: Long) {
        if (_ringing.value != r) return
        Log.i(TAG, "limit reached")
        if (!r.test) WakeAlarm.postMissed(this, "The alarm rang for ${TimeDates.duration((limitMs / 60_000L).toInt())} and stopped", "It stops on its own after the time set in Settings › Alarm")
        end(stoppedByYou = false)
    }

    private fun snoozeNow() {
        val r = _ringing.value ?: return
        val p = app().phone.value
        val used = p.wakeSnoozed.takeIf { it.startsWith("${r.date}|") }?.substringAfter('|')?.toIntOrNull() ?: 0
        if (!WakeMission.canSnooze(p.wakeSnooze, used, p.wakeSnoozeMax)) return
        app().phone.update { it.copy(wakeSnoozed = "${r.date}|${used + 1}") }
        if (!r.test) WakeAlarm.snooze(this, r.date, p.wakeSnoozeMin.coerceIn(1, 60))
        finishRing()
    }

    private fun end(stoppedByYou: Boolean) {
        val r = _ringing.value
        finishRing()
        if (r == null || !stoppedByYou) return
        // Stopped: one buzz to say so, and the first block starts on the time log (whose start buzz is that one).
        val buzzOff = Buzz.clean(app().phone.value.buzz) == Buzz.OFF
        fun buzz() = Buzzer.play(this, Buzz.Event.START, if (buzzOff) Buzz.LIGHT else app().phone.value.buzz)
        if (r.test) { buzz(); return }
        val app = app()
        // Reminders give you an hour to get going ([NotTracking.sleeping]).
        app.phone.update { it.copy(wakeWokeAt = System.currentTimeMillis()) }
        app.tracker.scope.launch {
            runCatching {
                app.tracker.ensureLoaded()
                // Sleep (or anything off the clock) running ends now: the block you woke for takes over, or it just
                // stops. Either way the one buzz is that start or stop.
                val asleep = app.tracker.state.value.running?.let { OffClock.current.isOff(it) } == true
                if (WakePlan.shouldStart(app.phone.value.wakeStartBlock, r.path, app.tracker.now()?.path?.let { TimePaths.keyOf(it) }, TimePaths::keyOf)) {
                    if (buzzOff) buzz()
                    app.tracker.startNow(r.path, inApp = false)
                } else if (asleep) {
                    if (buzzOff) buzz()
                    app.tracker.stopNow()
                } else buzz()
            }.onFailure { Log.w(TAG, "start failed: ${it.message}") }
        }
    }

    private fun finishRing() {
        stopSound()
        _ringing.value = null
        notification = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        stopSound()
        _ringing.value = null
        super.onDestroy()
    }
}
