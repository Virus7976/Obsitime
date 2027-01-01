package app.obsitime.data

/**
 * One learned-setup offer: a change the app could make for you, with the evidence already checked. Each kind's
 * evidence function ([CountsFor.evidence], [WeekRules.evidence], [OffClock.evidence], ...) returns one or null;
 * [LearnedSetup] picks at most one a day from them and decides when it may show. [id] is what `declined-offers` stores (core TimeShared.offerId cleans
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
    /** The blocks a day-template offer saves ([DayTemplates.evidence]); empty for every other kind. */
    val plan: List<Plan.Item> = emptyList(),
) {
    /** (TimeSettings field for Tracker.setShared, the settings with this offer taken), or null for an unknown key. */
    fun accept(s: app.obsi.core.time.TimeSettings): Pair<String, app.obsi.core.time.TimeSettings>? {
        app.obsi.core.time.TimeShared.AWAKE_KEY_OF.entries.firstOrNull { it.value == key }?.let { (day, _) ->
            return "awakeDays" to s.copy(awakeDays = AwakeDays.with(s.awakeDays, day, value))
        }
        return when (key) {
            "awake" -> value.takeIf { app.obsi.core.time.TimeShared.awakeMinutes(it) != (0 to app.obsi.core.time.TimeDates.DAY) }?.let { "awake" to s.copy(awake = it) }
            "min-entry" -> value.toIntOrNull()?.takeIf { it in MinEntry.CHOICES }?.let { "minEntry" to s.copy(minEntry = it) }
            "break-after" -> value.toIntOrNull()?.takeIf { it in BreakNudge.CHOICES }?.let { "breakAfter" to s.copy(breakAfter = it) }
            DayStart.KIND -> DayStart.clean(value)?.let { "dayStarts" to s.copy(dayStarts = it) }
            "ask-details" -> value.takeIf { it == Details.Mode.STOP.id }?.let { "askDetails" to s.copy(askDetails = it) }
            "learn-from" -> app.obsi.core.time.TimeDates.parseYmd(value)?.let { "learnFrom" to s.copy(learnFrom = it) }
            else -> null
        }
    }

    companion object {
        const val COUNTS_FOR = "counts-for"
        const val DAYS_OFF = "days-off"
        const val FRESH_START = "fresh-start"
    }
}
