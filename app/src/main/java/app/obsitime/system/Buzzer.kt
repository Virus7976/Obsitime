package app.obsitime.system

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Buzz

/**
 * Plays [Buzz] patterns on the phone's vibrator. Called from the tracker, so a start, switch or stop buzzes the
 * same from the app, the notification, the tile, a widget or a shortcut. It plays as a notification vibration,
 * so the phone's own vibration settings and silent mode still quiet it. Each buzz is logged ("ObsiTimeBuzz"),
 * which is how it is checked on an emulator with no vibrator.
 */
object Buzzer {
    private const val TAG = "ObsiTimeBuzz"

    /** Plays [event] at the strength set in Settings. [strength] overrides it (the plan's buzz uses the same strength). */
    fun play(context: Context, event: Buzz.Event, strength: String? = null) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val s = strength ?: app.phone.value.buzz
        val p = Buzz.pattern(event, s) ?: return
        Log.i(TAG, "buzz ${event.name.lowercase()} ${Buzz.clean(s)}")
        runCatching {
            val v = vibrator(context) ?: return
            if (!v.hasVibrator()) return
            val effect = if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(p.timings, p.amplitudes, -1)
            else VibrationEffect.createWaveform(p.timings, -1)
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            }
        }.onFailure { Log.w(TAG, "buzz failed: ${it.message}") }
    }

    /** True when the buzz is on, so the app's own touch tick on Start and Stop steps aside for it. */
    fun on(context: Context): Boolean =
        (context.applicationContext as? ObsiTimeApp)?.phone?.value?.buzz?.let { Buzz.clean(it) != Buzz.OFF } == true

    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
}
