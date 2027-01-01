package app.obsitime.data

import app.obsi.core.time.TimeOffClock
import app.obsi.core.time.Day
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * Round times where you choose (shared `rounding` + `rounding-scope`). Only what is shown or sent rounds: an
 * entry always keeps its exact minute in the notes. Review and a path's page round as "review"; the report and
 * every export round as "export"; the daily note totals round as "totals" (written by core).
 */
object Rounding {
    const val REVIEW = "review"
    const val EXPORT = "export"
    const val TOTALS = "totals"

    /** The step for [place]: [TimeSettings.rounding] when the scope covers it, else 1 (exact). */
    fun step(s: TimeSettings, place: String): Int = if (s.rounding > 1 && s.roundsIn(place)) s.rounding else 1

    /** [min] rounded to the nearest [step] (core's rule, halves up). */
    fun round(min: Int, step: Int): Int = TimeDates.roundTo(min, step)

    /** A duration as Review shows it, rounded to [step]. */
    fun duration(min: Int, step: Int): String = TimeDates.duration(round(min, step))

    /**
     * No learned offer for rounding: how someone bills is not something their days can show. Kept as a named
     * hook so the learned setup engine lists it and skips it on purpose.
     */
    const val LEARNED_OFFER = false
}

/**
 * Rate per path, for freelancers: money per hour in a path's "Rate" column, passed down to the paths under it
 * (Work at 50 makes Work/Acme 50 unless Acme has its own). Money shows only when some path has a rate, and
 * it is never guessed: no learned offer sets one.
 */
object Money {
    /** Never: money is only what you type. The learned setup engine reads this and makes no Rate offer. */
    const val LEARNED_OFFER = false

    /** True when any path has a rate: the only time money shows anywhere. */
    fun any(rows: Map<String, PathRow>): Boolean = rows.values.any { it.rate != null }

    fun any(rows: Collection<PathRow>): Boolean = rows.any { it.rate != null }

    /** The path's own rate or the nearest one above it, with the path that set it. Null when none. */
    fun rateFor(path: String, rows: Map<String, PathRow>): Pair<String, Double>? {
        for (a in TimePaths.ancestors(path).reversed()) rows[TimePaths.keyOf(a)]?.rate?.let { return (rows[TimePaths.keyOf(a)]?.path ?: a) to it }
        return null
    }

    fun rateOf(path: String, rows: Map<String, PathRow>): Double? = rateFor(path, rows)?.second

    /**
     * The money for minutes per full path ([byPath], any case): each path's minutes rounded to [step], times its
     * rate. Paths with no rate add nothing. Rounded to cents.
     */
    fun amount(byPath: Map<String, Int>, rows: Map<String, PathRow>, step: Int = 1): Double {
        var cents = 0L
        for ((p, m) in byPath) {
            val r = rateOf(p, rows) ?: continue
            cents += Math.round(Rounding.round(m, step) / 60.0 * r * 100)
        }
        return cents / 100.0
    }

    /** Only the paths at or under [parent] ("" = all). */
    fun under(byPath: Map<String, Int>, parent: String): Map<String, Int> {
        if (parent.isEmpty()) return byPath
        return byPath.filterKeys { TimePaths.isUnder(it, parent) }
    }

    /**
     * Minutes per full path (as shown, old names resolved) over [days], leaving out off-the-clock time, as
     * Review counts it. Keys keep the first way a path was written.
     */
    fun byPath(days: List<Day>, clock: TimeOffClock.Clock = OffClock.current): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        val names = HashMap<String, String>()
        for (d in days) for (e in d.entries) {
            if (clock.isOff(e.shown, e.note)) continue
            val k = TimePaths.keyOf(e.shown)
            val name = names.getOrPut(k) { e.shown }
            out[name] = (out[name] ?: 0) + e.min
        }
        return out
    }

    /** "$" for the phone's country, or "" when the phone has none (a language with no country). */
    fun symbol(locale: Locale = Locale.getDefault()): String =
        runCatching { Currency.getInstance(locale).getSymbol(locale) }.getOrNull().orEmpty()

    /**
     * "$340", "$12.50", "€1,204": the phone's currency symbol, no cents when there are none. With no currency for
     * the phone's locale, just the number.
     */
    fun format(amount: Double, locale: Locale = Locale.getDefault()): String {
        val whole = Math.abs(amount - Math.rint(amount)) < 0.005
        val f = runCatching {
            NumberFormat.getCurrencyInstance(locale).also {
                it.currency = Currency.getInstance(locale)
                it.minimumFractionDigits = if (whole) 0 else 2
                it.maximumFractionDigits = if (whole) 0 else 2
            }
        }.getOrNull() ?: NumberFormat.getNumberInstance(locale).also {
            it.minimumFractionDigits = if (whole) 0 else 2
            it.maximumFractionDigits = if (whole) 0 else 2
        }
        return f.format(amount)
    }

    /** A rate as the path page shows it: "$50 an hour". */
    fun rateWords(rate: Double, locale: Locale = Locale.getDefault()): String = format(rate, locale) + " an hour"

    /** Plain number for sheets and CSV: "340.00". */
    fun plain(amount: Double): String = "%.2f".format(Locale.ROOT, amount)

    /**
     * A rate typed on the path page: "50", "12.5", "12,5", "$25", "25 €". Blank is no rate (null, with ok true);
     * anything else unreadable or below zero is refused (ok false). Same cells core's Rate column reads.
     */
    fun parse(text: String): Pair<Boolean, Double?> {
        val t = text.trim()
        if (t.isEmpty()) return true to null
        val n = t.filter { it.isDigit() || it == '.' || it == ',' || it == '-' }.replace(',', '.').toDoubleOrNull()
            ?: return false to null
        if (!n.isFinite() || n < 0) return false to null
        return true to n
    }

    /** What the Rate column writes for [r]: "50" or "12.5". */
    fun cell(r: Double): String = if (r == Math.floor(r)) r.toLong().toString() else r.toString()
}
