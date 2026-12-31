package app.obsitime.data

/**
 * "When nothing is tracked" (Settings › Notifications): the reminder that comes when no timer runs, and how it
 * escalates. Copied from Toggl Track's "Remind me to track" (one quiet notice after a set idle time, inside your
 * working hours, never while a timer runs) and the step-up pattern of alarm apps (notice, then a buzz, then a
 * sound that grows louder). Open-source trackers (Timetagger, Kimai mobile, Traggo) keep only the quiet notice,
 * which is why that is the default here. No Android in it.
 *
 * Steps after the last stop: [after] minutes, then twice that, then four times (20, 40, 80 by default, as before),
 * then nothing more until something runs again.
 */
object NotTracking {
    const val OFF = "off"
    const val NOTICE = "notice"
    const val BUZZ = "buzz"
    const val RAMP = "ramp"

    val CHOICES = listOf(OFF to "Off", NOTICE to "Notice", BUZZ to "Notice, then buzz", RAMP to "Ramp up to a sound")
    val AFTER = listOf(10, 15, 20, 30, 45, 60)
    /** "Not now" holds it back this long. */
    const val SNOOZE_MS = 60 * 60_000L

    enum class Level { NOTICE, BUZZ, RAMP }

    fun clean(mode: String?): String = if (mode in listOf(OFF, NOTICE, BUZZ, RAMP)) mode!! else NOTICE

    /** Minutes after the stop for step [step] (0, 1, 2), or null when the steps are over. */
    fun at(step: Int, after: Int): Int? {
        val a = if (after in 1..240) after else 20
        return if (step in 0..2) a shl step else null
    }

    /** How loud step [step] is in [mode]: always a notice first; then a buzz; the sound only with [RAMP]. */
    fun level(mode: String, step: Int): Level? = when (clean(mode)) {
        OFF -> null
        NOTICE -> Level.NOTICE
        BUZZ -> if (step >= 1) Level.BUZZ else Level.NOTICE
        else -> when { step >= 2 -> Level.RAMP; step == 1 -> Level.BUZZ; else -> Level.NOTICE }
    }

    /**
     * Why the reminder must not come now, or null when it may. [running]: a timer runs here or on another device
     * (read from the vault just before). [everTracked]: a brand-new user is never reminded before tracking anything.
     */
    fun block(
        mode: String, running: Boolean, everTracked: Boolean, dayOff: Boolean, awake: Boolean, dnd: Boolean,
        quietToday: Boolean, snoozedUntil: Long, nowMs: Long, step: Int, sleeping: Boolean = false,
    ): String? = when {
        clean(mode) == OFF -> "off"
        running -> "tracking"
        !everTracked -> "new"
        dayOff -> "day off"
        quietToday -> "quiet today"
        !awake || sleeping -> "asleep"
        dnd -> "do not disturb"
        nowMs < snoozedUntil -> "not now"
        step > 2 -> "enough"
        else -> null
    }

    /** A reminder can wait this long after the alarm was stopped: time to get up. */
    const val AFTER_WAKE_MS = 60 * 60_000L

    /**
     * The sleep window the wake alarm and the evening notice mark: no reminder while the alarm rings, after the
     * evening notice went out today, before today's alarm rings, or within an hour of stopping it. A block planned
     * now ([blockDue]) still gets its reminder, except while the alarm rings.
     */
    fun sleeping(nowMs: Long, eveningDone: Boolean, alarmTodayAt: Long?, ringing: Boolean, wokeAtMs: Long, blockDue: Boolean): Boolean = when {
        ringing -> true
        blockDue -> false
        eveningDone -> true
        alarmTodayAt != null && nowMs < alarmTodayAt -> true
        wokeAtMs > 0 && nowMs >= wokeAtMs && nowMs - wokeAtMs < AFTER_WAKE_MS -> true
        else -> false
    }
}
