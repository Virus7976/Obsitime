package app.obsitime.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.obsi.core.time.TimeDates
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * "Make the daily note: Every morning" (Settings › Storage): one inexact alarm a day, at the time set, that makes
 * today's daily note from the template even when nothing is tracked. Like the app's other alarms it is
 * `setAndAllowWhileIdle` (no exact alarm, no service, no wake lock) and is set again each time it fires, when the
 * app starts and after a restart ([Alarms.armDaily] calls [arm]).
 * Needs in AndroidManifest.xml: `<receiver android:name=".system.MorningNote" android:exported="false" />`.
 */
class MorningNote : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        if (intent.action != ACTION) return
        val done = goAsync()
        app.tracker.scope.launch {
            try {
                // A broadcast has about 10 seconds; a slow cloud folder must not get the app stopped.
                withTimeoutOrNull(9_000) { runCatching { app.tracker.morningNote() } }
            } finally {
                arm(app)
                done.finish()
            }
        }
    }

    companion object {
        private const val ACTION = "app.obsitime.MORNING_NOTE"

        private fun pi(context: Context, create: Boolean): PendingIntent? {
            val i = Intent(context, MorningNote::class.java).setAction(ACTION)
            val flags = PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
            return PendingIntent.getBroadcast(context, ACTION.hashCode(), i, flags)
        }

        /** Sets the alarm for the next morning when "Every morning" is on with a vault linked; else takes it away. */
        fun arm(context: Context) {
            val app = context.applicationContext as? ObsiTimeApp ?: return
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val p = app.phone.value
            if (!p.morningNote || app.tracker.treeUri() == null) {
                pi(context, false)?.let { am.cancel(it); it.cancel() }
                return
            }
            val at = MorningTime.nextAt(LocalDateTime.now(), p.morningNoteAt).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pending = pi(context, true) ?: return
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending) }
        }
    }
}

/** When the morning alarm goes. Pure (no Android), so tested. */
object MorningTime {
    /** The next time [at] ("06:00") comes after [now]: today when it is still ahead, else tomorrow. */
    fun nextAt(now: LocalDateTime, at: String): LocalDateTime {
        val minute = TimeDates.parseHhmm(at) ?: (6 * 60)
        val t = now.toLocalDate().atStartOfDay().plusMinutes(minute.toLong())
        return if (t.isAfter(now)) t else t.plusDays(1)
    }
}
