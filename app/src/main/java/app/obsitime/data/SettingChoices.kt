package app.obsitime.data

import app.obsi.core.time.StorageMode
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

    /** A valid "HH:mm-HH:mm", or null. */
    fun awakeOrNull(v: String): String? {
        val t = v.replace(" ", "")
        val m = Regex("""^(\d{1,2}):(\d{2})-(\d{1,2}):(\d{2})$""").find(t) ?: return null
        val (a, b, c, d) = m.destructured.toList().map { it.toInt() }
        if (a > 23 || c > 23 || b > 59 || d > 59) return null
        return "%02d:%02d-%02d:%02d".format(a, b, c, d)
    }

    /** A valid "HH:mm", or null. */
    fun clockOrNull(v: String): String? {
        val m = Regex("""^(\d{1,2}):(\d{2})$""").find(v.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val mi = m.groupValues[2].toInt()
        return if (h > 23 || mi > 59) null else "%02d:%02d".format(h, mi)
    }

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
