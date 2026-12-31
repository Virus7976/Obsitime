package app.obsitime.data

/**
 * The buzz when a task starts, switches or stops, and at planned block times. Pure, so the patterns and the
 * choices are tested; system/Buzzer plays them. Each event has its own shape, so you can tell them apart in a
 * pocket: one tap to start, two to switch, one longer and softer to stop, three quick ones for the plan.
 */
object Buzz {
    const val OFF = "off"
    const val LIGHT = "light"
    const val STRONG = "strong"

    /** Settings › Notifications › Buzz on task change. Light by default. */
    val CHOICES = listOf(OFF to "Off", LIGHT to "Light", STRONG to "Strong")

    enum class Event { START, SWITCH, STOP, BLOCK }

    /** A waveform: [timings] in ms, off then on in turn (it starts with a pause of 0), [amplitudes] 0..255 each. */
    class Pattern(val timings: LongArray, val amplitudes: IntArray)

    /** Anything not known (an old or hand-edited file) reads as Light, never as an error. */
    fun clean(strength: String): String = if (CHOICES.any { it.first == strength }) strength else LIGHT

    /** What changed: nothing ran and now it does = START, one ran and another does = SWITCH, it ran and now not = STOP. */
    fun eventOf(wasRunning: Boolean, nowRunning: Boolean): Event? = when {
        !wasRunning && nowRunning -> Event.START
        wasRunning && nowRunning -> Event.SWITCH
        wasRunning && !nowRunning -> Event.STOP
        else -> null
    }

    /** The waveform for [event] at [strength], or null when the buzz is off. */
    fun pattern(event: Event, strength: String): Pattern? {
        val s = clean(strength)
        if (s == OFF) return null
        val strong = s == STRONG
        val amp = if (strong) 255 else 110
        val soft = if (strong) 160 else 70
        val tap = if (strong) 55L else 35L
        return when (event) {
            Event.START -> Pattern(longArrayOf(0, tap), intArrayOf(0, amp))
            Event.SWITCH -> Pattern(longArrayOf(0, tap, 90, tap), intArrayOf(0, amp, 0, amp))
            Event.STOP -> Pattern(longArrayOf(0, tap * 3), intArrayOf(0, soft))
            Event.BLOCK -> Pattern(longArrayOf(0, tap, 80, tap, 80, tap), intArrayOf(0, amp, 0, amp, 0, amp))
        }
    }
}

/** What the running timer shows on the lock screen. Pure, so tested. */
object LockScreen {
    /** The task name and the time, nothing else. The default. */
    const val TASK = "task"
    /** "Tracking" and the time. */
    const val TIME = "time"
    /** The whole card, as in the shade. */
    const val FULL = "full"

    /** Nothing on the lock screen: the card waits in the shade until you unlock. */
    const val OFF = "off"

    val CHOICES = listOf(TASK to "Task and time", TIME to "Only the time", FULL to "Whole card", OFF to "Off")

    /** The choice from the stored switches (hiding paths was a switch before this choice). */
    fun styleOf(privateLock: Boolean, lockFull: Boolean, hidden: Boolean = false): String = when {
        hidden -> OFF
        privateLock -> TIME
        lockFull -> FULL
        else -> TASK
    }

    fun styleOf(p: PhoneSettings): String = styleOf(p.privateLock, p.lockFull, p.lockHidden)

    /** The switches for a choice. Off keeps names hidden too, so nothing else on the lock screen shows the path. */
    fun apply(style: String, p: PhoneSettings): PhoneSettings = when (style) {
        TIME -> p.copy(privateLock = true, lockFull = false, lockHidden = false)
        FULL -> p.copy(privateLock = false, lockFull = true, lockHidden = false)
        OFF -> p.copy(privateLock = true, lockFull = false, lockHidden = true)
        else -> p.copy(privateLock = false, lockFull = false, lockHidden = false)
    }

    /** One line under the choice, saying what the lock screen shows. */
    fun hint(style: String): String = when (style) {
        TIME -> "\"Tracking\" and the time, with Stop and Switch"
        FULL -> "The whole card, as in the shade"
        OFF -> "Nothing on the lock screen. It waits in the shade."
        else -> "The task and the time, with Stop and Switch"
    }

    /** The title on the lock screen: the path, or "Tracking" when names are hidden. The time ticks beside it. */
    fun title(privateLock: Boolean, path: String): String = if (privateLock || path.isBlank()) "Tracking" else path
}

/**
 * Planned block times: when to buzz and when a critical block wants Do Not Disturb. Pure, so tested. Blocks
 * ticked done are left out: nothing is left to remind you of.
 */
object PlanBells {
    private fun live(plan: List<Plan.Item>) = plan.filter { !it.done && it.end > it.start }

    /** The next minute after [minute] where a block starts or ends, or null when none is left today. */
    fun next(plan: List<Plan.Item>, minute: Int): Int? =
        live(plan).flatMap { listOf(it.start, it.end) }.filter { it > minute }.minOrNull()

    /** The latest block start or end in (minute - [window], minute], or null. An alarm can come late in Doze. */
    fun rangAt(plan: List<Plan.Item>, minute: Int, window: Int = 30): Int? =
        live(plan).flatMap { listOf(it.start, it.end) }.filter { it in (minute - window + 1)..minute }.maxOrNull()

    /**
     * Do Not Disturb that ObsiTime turned on ([byUs]) should end now: no critical block covers [minute] any more.
     * A block ticked done or taken out counts as over, so its Do Not Disturb never outlives it. When the plan is
     * not today's ([isToday] false, after midnight) yesterday's blocks are over too.
     */
    fun dndOver(plan: List<Plan.Item>, minute: Int, byUs: Boolean, isToday: Boolean): Boolean =
        byUs && !(isToday && inCritical(plan, minute))

    /** A critical block covers [minute]. */
    fun inCritical(plan: List<Plan.Item>, minute: Int): Boolean =
        live(plan).any { it.critical && minute >= it.start && minute < it.end }

    /**
     * What to do with Do Not Disturb: true = turn it on, false = turn it off, null = leave it. It is turned on only
     * when it is off, and off only when ObsiTime turned it on ([byUs]) and it is still on, so a Do Not Disturb you
     * set yourself is never touched.
     */
    fun dnd(wantOn: Boolean, dndOn: Boolean, byUs: Boolean): Boolean? = when {
        wantOn && !dndOn -> true
        !wantOn && byUs && dndOn -> false
        else -> null
    }
}
