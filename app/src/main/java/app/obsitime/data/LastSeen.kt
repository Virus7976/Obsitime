package app.obsitime.data

import app.obsi.core.time.Aliases
import app.obsi.core.time.BuildInput
import app.obsi.core.time.Day
import app.obsi.core.time.DayBuild
import app.obsi.core.time.Entry
import app.obsi.core.time.Now
import app.obsi.core.time.TimeDates
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The time log as last read, kept in the app's own storage, so a cold start draws the last known days and the
 * running timer in its first frame, instead of a blank page that says nothing runs while the vault is read.
 * The vault read that follows replaces it. Only the entry lines are kept; the days are built again with core's
 * DayBuild, so the running entry counts up to now. No Android in it.
 */
object LastSeen {
    /** The file in the app's storage. */
    const val FILE = "time-last-seen.json"

    /** How many days back are kept: enough to fill the first screen and more. */
    const val DAYS = 21

    /** Older than this and the copy is not shown: what ran then says little about now. */
    const val MAX_AGE_DAYS = 3

    @Serializable
    data class Line(
        val id: String,
        val start: Int,
        val end: Int? = null,
        val path: String,
        val rating: Int? = null,
        val note: String = "",
        val device: String = "",
        val date: String,
    )

    @Serializable
    data class Snap(val today: String, val from: String, val lines: List<Line>)

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The newest days of [days] that follow one another up to [today] (days with nothing logged are skipped), at most [DAYS], as text.
     * Null when there is nothing to keep.
     */
    fun encode(days: Map<String, Day>, today: String): String? {
        val kept = ArrayList<Day>()
        // A day with nothing logged is skipped, not the end: a timer left running since Tuesday, or a quiet
        // morning, must still leave the days before it to draw.
        for (i in 0 until DAYS) days[TimeDates.addDays(today, -i)]?.let { kept += it }
        if (kept.isEmpty()) return null
        kept.reverse()
        val lines = kept.flatMap { d ->
            d.entries.map { e ->
                val x = e.entry
                Line(x.id, x.start, x.end, x.path, x.rating, x.note, x.device, x.date.ifEmpty { d.date })
            }
        }
        return json.encodeToString(Snap.serializer(), Snap(today, kept.first().date, lines))
    }

    /**
     * The days from the copy's first day to [today], built again with "now" at [nowMinute] of [today], so an entry
     * left running counts up to now. Null when the text cannot be read or the copy is older than [MAX_AGE_DAYS].
     */
    fun decode(text: String, today: String, nowMinute: Int, aliases: Aliases = Aliases()): List<Day>? {
        val snap = runCatching { json.decodeFromString(Snap.serializer(), text) }.getOrNull() ?: return null
        if (snap.from.isEmpty() || snap.from > today) return null
        if (TimeDates.daysBetween(snap.today, today) !in 0..MAX_AGE_DAYS) return null
        val n = TimeDates.daysBetween(snap.from, today)
        if (n > DAYS + MAX_AGE_DAYS) return null
        val dates = (0..n).map { TimeDates.addDays(snap.from, it) }
        val entries = snap.lines.map { Entry(it.id, it.start, it.end, it.path, it.rating, it.note, true, it.device, it.date) }
        return DayBuild.buildDays(dates, BuildInput(entries, aliases, Now(today, nowMinute)))
    }
}
