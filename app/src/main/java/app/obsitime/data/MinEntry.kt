package app.obsitime.data

import app.obsi.core.time.TimeSettings
import java.time.LocalDate

/**
 * Shortest entry to keep (Settings › Storage, core `min-entry`: 1, 2 or 5 minutes). A stop shorter than that is a
 * mis-tap or a quick switch, so it is not kept, with Keep on the screen that stopped it. Core's store already
 * drops a run of under a minute; longer ones up to the setting are dropped here, right after the stop. Pure, so tested.
 */
object MinEntry {
    val CHOICES = listOf(1, 2, 5)

    /** (value, words) for the choice row. */
    val ROWS: List<Pair<String, String>> = listOf("1" to "1 min", "2" to "2 min", "5" to "5 min")

    /** The setting, read safely: anything but 2 or 5 is 1. */
    fun of(s: TimeSettings): Int = s.minEntry.takeIf { it in CHOICES } ?: 1

    /** True when a stopped entry of [minutes] is too short to keep under [min]. Core drops 0 itself. */
    fun drops(minutes: Int, min: Int): Boolean = minutes in 1 until min

    /** "Under a minute, not kept" or "Under 5 min, not kept". */
    fun words(min: Int): String = (if (min <= 1) "Under a minute" else "Under $min min") + ", not kept"

    /** The end Keep gives a dropped run: its real length, at least one minute. */
    fun keptEnd(start: Int, minutes: Int): Int = start + minutes.coerceAtLeast(1)

    /** [dates] with [today] added, the last [KEEP] kept: the short entries you did not want. */
    fun remember(dates: List<String>, today: String): List<String> = (dates + today).takeLast(KEEP)

    /** An entry this short, deleted by hand, counts as a mis-tap for [evidence]. */
    const val SHORT = 2
    const val KEEP = 60

    // ------------------------------------------------------------ Learned setup

    const val KIND = "min-entry"
    const val WINDOW_DAYS = 21
    /** At least this many short entries thrown away… */
    const val MIN_COUNT = 5
    /** …on at least this many separate days in the window. */
    const val MIN_DAYS = 3

    /**
     * "You deleted 6 very short entries lately. Keep only 2 min and up?" when you keep throwing away one- and
     * two-minute entries ([gone]: their dates). Null with too few, when the setting is already over 1, or declined.
     */
    fun evidence(gone: List<String>, s: TimeSettings, today: LocalDate): SetupOffer? {
        val id = "$KIND:2"
        if (of(s) > 1 || s.hasDeclined(id)) return null
        val from = today.minusDays(WINDOW_DAYS.toLong())
        val recent = gone.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .filter { it.isAfter(from) && !it.isAfter(today) && s.learnsFrom(it) }
        val days = recent.toSet().size
        if (recent.size < MIN_COUNT || days < MIN_DAYS) return null
        return SetupOffer(id, KIND, "You deleted ${recent.size} very short entries lately. Keep only 2 min and up?", key = "min-entry", value = "2", days = days)
    }
}
