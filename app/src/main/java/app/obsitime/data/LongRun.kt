package app.obsitime.data

import app.obsi.core.time.TimeDates

/**
 * When the running card asks "Still on School?": the run has gone past what that path usually takes (the same
 * point Left running asks, see [UsualLength.askAfter]), or it ran through a night and well past its long runs.
 * The card then offers Keep going, Stop at the usual end, and Stop now. No Android in it.
 */
object LongRun {
    /** From this minute of the day, a run that started on an earlier day has crossed a night. */
    const val MORNING = 5 * 60

    /** A run through a night is asked about once it is this long, even when its path usually runs longer. */
    const val NIGHT_MINUTES = 6 * 60

    /** True when a run that started on [startDate] has run through a night by [nowDate] at [nowMinute]. */
    fun crossedNight(startDate: String, nowDate: String, nowMinute: Int): Boolean {
        if (startDate.isEmpty() || startDate >= nowDate) return false
        return TimeDates.daysBetween(startDate, nowDate) > 1 || nowMinute >= MORNING
    }

    /**
     * True when a run of [ran] minutes should ask. [u] is the path's usual length (null with little history: then
     * [hours] as set in Notifications); [crossed] is [crossedNight].
     */
    fun isLong(u: UsualLength.Usual?, hours: Int, ran: Int, crossed: Boolean): Boolean {
        if (ran < UsualLength.FLOOR) return false
        if (ran >= UsualLength.askAfter(u, hours)) return true
        // Through a night: an hour past nearly every past run, and at least six hours in.
        return crossed && ran >= maxOf(NIGHT_MINUTES, (u?.long ?: 0) + 60)
    }

    /** "Longer than usual. Still on School?", plain about why it asks. */
    fun question(name: String, u: UsualLength.Usual?, ran: Int, crossed: Boolean): String = when {
        u != null -> "Longer than usual. Still on $name?"
        crossed -> "Ran through the night. Still on $name?"
        else -> "Over ${TimeDates.duration(ran / 60 * 60)}. Still on $name?"
    }
}
