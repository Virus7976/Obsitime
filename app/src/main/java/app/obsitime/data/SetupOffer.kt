package app.obsitime.data

/**
 * One learned-setup offer: a change the app could make for you, with the evidence already checked. Each kind's
 * evidence function ([CountsFor.evidence], [WeekRules.evidence]) returns one or null; the offer engine (learned
 * setup) picks at most one a day from them. [id] is what `declined-offers` stores (core TimeShared.offerId cleans
 * it), so a "Not now" is never asked again, on this phone or in Hours. [target] is what Yes changes; a setting
 * offer ([AwakeDays.evidence], [BreakNudge.evidence], [MinEntry.evidence]) says it with [key]/[value] and [accept].
 */
data class SetupOffer(
    val id: String,
    val kind: String,
    val text: String,
    val path: String = "",
    val target: String = "",
    /** The shared setting one tap on Yes writes, as the ObsiTime.md key and its value ("min-entry", "2"), when the offer is a setting. */
    val key: String = "",
    val value: String = "",
    /** How many days the evidence rests on. */
    val days: Int = 0,
) {
    /** (TimeSettings field for Tracker.setShared, the settings with this offer taken), or null for an unknown key. */
    fun accept(s: app.obsi.core.time.TimeSettings): Pair<String, app.obsi.core.time.TimeSettings>? {
        app.obsi.core.time.TimeShared.AWAKE_KEY_OF.entries.firstOrNull { it.value == key }?.let { (day, _) ->
            return "awakeDays" to s.copy(awakeDays = AwakeDays.with(s.awakeDays, day, value))
        }
        return when (key) {
            "min-entry" -> value.toIntOrNull()?.takeIf { it in MinEntry.CHOICES }?.let { "minEntry" to s.copy(minEntry = it) }
            "break-after" -> value.toIntOrNull()?.takeIf { it in BreakNudge.CHOICES }?.let { "breakAfter" to s.copy(breakAfter = it) }
            DayStart.KIND -> DayStart.clean(value)?.let { "dayStarts" to s.copy(dayStarts = it) }
            else -> null
        }
    }

    companion object {
        const val COUNTS_FOR = "counts-for"
        const val DAYS_OFF = "days-off"
    }
}

/**
 * When a learned-setup offer may show, so it never gets annoying (the plan's never-annoying rules, for the offers
 * that exist so far): not before [QUIET_TRACKED_DAYS] tracked days, not on a day rated low, at most one offer a
 * day (the one that showed may stay all day), and one left unanswered on [UNANSWERED_DAYS] days counts as No. The
 * learned-setup engine takes these over later. No Android in it.
 */
object OfferDay {
    /** Tracked days (in the last three weeks) before any offer shows. */
    const val QUIET_TRACKED_DAYS = 10

    /** Days an offer may show without an answer; the next time it is declined instead. */
    const val UNANSWERED_DAYS = 3

    /** The last offer shown: its day, its id and on how many days it showed unanswered. */
    data class Seen(val date: String = "", val id: String = "", val shows: Int = 0)

    enum class Decision { SHOW, HIDE, DECLINE }

    /** Whether offer [id] shows today, and what to remember when it does (unchanged otherwise). */
    fun decide(seen: Seen, today: String, id: String, trackedDays: Int, lowDay: Boolean): Pair<Decision, Seen> = when {
        trackedDays < QUIET_TRACKED_DAYS || lowDay -> Decision.HIDE to seen
        seen.date == today -> (if (seen.id == id) Decision.SHOW else Decision.HIDE) to seen
        seen.id == id && seen.shows >= UNANSWERED_DAYS -> Decision.DECLINE to seen
        else -> Decision.SHOW to Seen(today, id, if (seen.id == id) seen.shows + 1 else 1)
    }
}
