package app.obsitime.system

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * The light ticks on start and stop (brief "An extension of the phone"). Uses the view's own haptics, so it
 * follows the phone's "Touch feedback" setting and needs no permission. In Compose: `Haptics.start(LocalView.current)`.
 */
object Haptics {
    /** A timer started (or switched): a confirm tick on Android 11+, a short tick before. */
    fun start(view: View) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** A timer stopped: a clock tick, a little softer than start. */
    fun stop(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** A task started or switched on this screen. With Buzz on task change on, the tracker buzzes instead, so never both. */
    fun taskStart(view: View) {
        if (!Buzzer.on(view.context)) start(view)
    }

    /** A task stopped on this screen. As [taskStart]. */
    fun taskStop(view: View) {
        if (!Buzzer.on(view.context)) stop(view)
    }

    /** A dragged block snapped to the next slot: the lightest tick. */
    fun snap(view: View) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 27) HapticFeedbackConstants.TEXT_HANDLE_MOVE else HapticFeedbackConstants.CLOCK_TICK)
    }

    /** A hold opened a menu. */
    fun hold(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    /** Something was refused (an empty path, nothing to stop). */
    fun no(view: View) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
    }
}
