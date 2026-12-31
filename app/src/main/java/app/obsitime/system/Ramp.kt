package app.obsitime.system

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * The last step of "Ramp up to a sound" (Settings › Notifications › When nothing is tracked): the phone's alarm
 * sound, starting very soft and growing louder over [LENGTH_MS], then it stops by itself. Any tap on a notice,
 * widget or tile, opening the app, or starting a task stops it at once. Never loops, never holds a wake lock.
 */
object Ramp {
    private const val LENGTH_MS = 8_000L
    private const val STEPS = 16
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var tone: Ringtone? = null

    fun play(context: Context) {
        stop()
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) ?: return
        val r = runCatching { RingtoneManager.getRingtone(context.applicationContext, uri) }.getOrNull() ?: return
        runCatching {
            r.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            if (Build.VERSION.SDK_INT >= 28) r.volume = 0.05f
            r.play()
        }.onFailure { return }
        tone = r
        for (i in 1..STEPS) main.postDelayed({
            if (tone === r && Build.VERSION.SDK_INT >= 28) runCatching { r.volume = (0.05f + 0.95f * i / STEPS).coerceAtMost(1f) }
        }, LENGTH_MS * i / STEPS)
        main.postDelayed({ if (tone === r) stop() }, LENGTH_MS)
    }

    fun stop() {
        val r = tone ?: return
        tone = null
        main.removeCallbacksAndMessages(null)
        runCatching { r.stop() }
    }
}
