package app.obsitime.data

import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeShared

/** The answers the settings screens offer, as (value written to ObsiTime.md, words on screen). Pure, so tested. */
object SettingChoices {
    val STORAGE = listOf(StorageMode.DailyNote.id to "Daily notes", StorageMode.Month.id to "A file a month", StorageMode.Year.id to "A file a year")

    val ASK = listOf(
        "every-stop" to "Every time", "over-10-min" to "Over 10 min", "over-30-min" to "Over 30 min",
        "end-of-day" to "Evening only", "never" to "Never",
    )

    val RATING = listOf("faces" to "Bad · OK · Good", "stars" to "1–5 stars", "off" to "No rating")

    /** Settings › Storage › Make the daily note. "track" and "morning" turn create-daily on; "morning" is this phone's alarm. */
    val MAKE_DAILY = listOf("track" to "When I track", "morning" to "Every morning", "never" to "Never")

    val MODE = listOf("every-minute" to "Every minute of the day", "normal" to "Only what I start")

    /** Minutes after which "How was it?" comes for an ask value; null = never at the stop. */
    fun askMinutes(ask: String): Int? = TimeShared.askAfter(ask).takeIf { it != Int.MAX_VALUE }

    /** Typed awake hours ("6:30-22:30" or "6:30 AM – 10:30 PM", [Hm.parse]) as the stored 24-hour "HH:mm-HH:mm", or null. */
    fun awakeOrNull(v: String): String? {
        val p = v.split('-', '–', '—')
        if (p.size != 2) return null
        val a = Hm.parse(p[0]) ?: return null
        val b = Hm.parse(p[1]) ?: return null
        return TimeDates.hhmm(a) + "-" + TimeDates.hhmm(b)
    }

    /** A typed time ("9:05" or "9:05 AM", [Hm.parse]) as the stored 24-hour "HH:mm", or null. */
    fun clockOrNull(v: String): String? = Hm.parse(v)?.let { TimeDates.hhmm(it) }

    /** A device name safe for a region heading: lower case, letters, digits and dashes. */
    fun deviceName(v: String): String = v.trim().lowercase().replace(Regex("""[^a-z0-9-]+"""), "-").trim('-').ifEmpty { "phone" }

    /** Settings › Storage › Round times (shared `rounding`). */
    val ROUNDING = listOf("1" to "Off", "5" to "5 min", "15" to "15 min")

    /** Settings › Storage › Round in (shared `rounding-scope`), shown when rounding is on. */
    val ROUNDING_SCOPE = listOf("totals" to "Note totals", "review" to "Review", "export" to "Exports", "all" to "Everywhere")

    /** The one line under Round in: what that choice rounds. */
    fun roundingScopeWords(scope: String): String = when (scope) {
        "review" -> "Review and path pages"
        "export" -> "Reports, spreadsheets and money"
        "all" -> "Note totals, Review, reports and money"
        else -> "The totals in your daily notes"
    }
}
