package app.obsitime.data

import kotlin.math.roundToInt

/**
 * Is the wake alarm loud enough to wake you? Pure, so it is tested: the phone's numbers come in.
 *
 * Copied from AOSP DeskClock: its SilentSettingsModel checks, in this order, Do Not Disturb on Total silence
 * (INTERRUPTION_FILTER_NONE, the one filter that blocks alarms), then a muted alarm volume; its Unmute sets the
 * alarm volume to 11/16 of full. DeskClock warns only at 0; ObsiTime also warns below [LOW_PERCENT], since one step
 * up from silent does not wake most people. A sound turned off on purpose (Buzz only) is not warned about.
 */
object WakeVolume {
    const val LOW_PERCENT = 30

    /** Settings › Alarm › Lowest ring volume, percent of full. 0 lifts only a muted volume, to half (as before). */
    val LIFTS = listOf(0, 50, 70, 100)

    enum class Problem { SILENCE, LOW }

    enum class Say { POST, CLEAR, NONE }

    fun cleanLift(lift: Int): Int = if (lift in LIFTS) lift else 0

    /** The alarm volume the ring plays at: [volume], lifted to [lift] percent of [max] (or half, when muted and 0). */
    fun ringVolume(volume: Int, max: Int, lift: Int): Int {
        if (max <= 0) return volume
        val l = cleanLift(lift)
        val floor = if (l == 0) { if (volume <= 0) (max + 1) / 2 else 0 } else (max * l + 99) / 100
        return maxOf(volume, floor).coerceIn(0, max)
    }

    /** What would keep the alarm from being heard, or null. DeskClock's order: Total silence first. */
    fun problem(volume: Int, max: Int, lift: Int, totalSilence: Boolean, buzzOnly: Boolean): Problem? {
        if (buzzOnly) return null
        if (totalSilence) return Problem.SILENCE
        if (max <= 0) return null
        return if (ringVolume(volume, max, lift) * 100 < max * LOW_PERCENT) Problem.LOW else null
    }

    /** "Turn it up": DeskClock's Unmute level, 11/16 of full, never lower than it is. */
    fun fixVolume(volume: Int, max: Int): Int = if (max <= 0) volume else maxOf(volume, (max * 11f / 16f).roundToInt()).coerceIn(0, max)

    fun percent(volume: Int, max: Int): Int = if (max <= 0) 0 else (volume * 100f / max).roundToInt()

    /** Once a day: say it when there is a problem not said [today]; take it away once fixed. [said] is the day last said. */
    fun say(problem: Problem?, said: String, today: String): Say = when {
        problem == null -> if (said.isNotEmpty()) Say.CLEAR else Say.NONE
        said == today -> Say.NONE
        else -> Say.POST
    }
}
