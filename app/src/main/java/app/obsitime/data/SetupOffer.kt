package app.obsitime.data

/**
 * One learned-setup offer, as an evidence function yields it for the offer engine (Learned setup, Review the day):
 * [kind] groups offers ("awake-day", "break-after", "min-entry"), [id] is what `declined-offers` stores (core
 * TimeShared.offerId cleans it), [text] is the one line shown ("[evidence with a number]. [question]?"), and
 * [key]/[value] is the shared setting one tap on Yes writes, as the ObsiTime.md key and its value ("min-entry",
 * "2"; "awake-fri", "06:30-01:30"). [days] is how many days the evidence rests on. [accept] turns it into the
 * field and settings Tracker.setShared takes.
 */
data class SetupOffer(
    val kind: String,
    val id: String,
    val text: String,
    val key: String,
    val value: String,
    val days: Int,
) {
    /** (TimeSettings field for Tracker.setShared, the settings with this offer taken), or null for an unknown key. */
    fun accept(s: app.obsi.core.time.TimeSettings): Pair<String, app.obsi.core.time.TimeSettings>? {
        app.obsi.core.time.TimeShared.AWAKE_KEY_OF.entries.firstOrNull { it.value == key }?.let { (day, _) ->
            return "awakeDays" to s.copy(awakeDays = AwakeDays.with(s.awakeDays, day, value))
        }
        return when (key) {
            "min-entry" -> value.toIntOrNull()?.takeIf { it in MinEntry.CHOICES }?.let { "minEntry" to s.copy(minEntry = it) }
            "break-after" -> value.toIntOrNull()?.takeIf { it in BreakNudge.CHOICES }?.let { "breakAfter" to s.copy(breakAfter = it) }
            else -> null
        }
    }
}
