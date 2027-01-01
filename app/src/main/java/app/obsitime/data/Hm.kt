package app.obsitime.data

import java.text.DateFormatSymbols
import java.util.Locale

/**
 * Times of day as the phone shows them: "14:05" with the phone's 24-hour setting on, "2:05 PM" with it off
 * (Settings › System › Date and time › Use 24-hour format). Everything ObsiTime shows goes through here: the time
 * log, the plan grid, notices, widgets, the wallpaper, the screen saver and the alarm screen. What is written in
 * the notes stays 24-hour (core's TimeDates.hhmm), so a note reads the same on every device.
 *
 * [h24] is read from the phone by [sync] (at start, on resume, and when the phone's time settings change); the
 * functions are pure for tests.
 */
object Hm {
    /** The phone's 24-hour setting, as last read by [sync]. */
    @Volatile var h24: Boolean = true

    /** Reads the phone's setting. Safe to call often: it is one settings read. */
    fun sync(context: android.content.Context): Boolean {
        h24 = runCatching { android.text.format.DateFormat.is24HourFormat(context) }.getOrDefault(h24)
        return h24
    }

    private fun wrap(minute: Int) = Math.floorMod(minute, 24 * 60)

    /** The AM and PM words of [locale] ("AM", "PM"; "vorm.", "nachm."). */
    fun amPm(locale: Locale = Locale.getDefault()): Pair<String, String> = runCatching {
        val s = DateFormatSymbols.getInstance(locale).amPmStrings
        (s.getOrNull(0) ?: "AM") to (s.getOrNull(1) ?: "PM")
    }.getOrDefault("AM" to "PM")

    /** A minute of the day: "14:05" or "2:05 PM". A minute past midnight of the next day wraps (1500 is 01:00). */
    fun of(minute: Int, h24: Boolean = this.h24, locale: Locale = Locale.getDefault()): String {
        val m = wrap(minute)
        val hh = m / 60
        val mm = (m % 60).toString().padStart(2, '0')
        if (h24) return hh.toString().padStart(2, '0') + ":" + mm
        val (am, pm) = amPm(locale)
        return "${twelve(hh)}:$mm ${if (hh < 12) am else pm}"
    }

    /** Tight spots (grid labels, blocks on the wallpaper): "14:05" or "2:05p"; on the hour "14:00" or "2p". */
    fun short(minute: Int, h24: Boolean = this.h24): String {
        val m = wrap(minute)
        val hh = m / 60
        if (h24) return of(m, true)
        val mark = if (hh < 12) "a" else "p"
        return if (m % 60 == 0) "${twelve(hh)}$mark" else "${twelve(hh)}:${(m % 60).toString().padStart(2, '0')}$mark"
    }

    /** "14:00–15:30" or "2:00–3:30 PM": the mark once when both ends share it. */
    fun range(from: Int, to: Int, h24: Boolean = this.h24, locale: Locale = Locale.getDefault()): String {
        if (h24) return of(from, true) + "–" + of(to, true)
        val sameHalf = (wrap(from) < 720) == (wrap(to) < 720)
        val a = of(from, false, locale)
        return (if (sameHalf) a.substringBeforeLast(' ') else a) + "–" + of(to, false, locale)
    }

    /** An awake-hours value ("06:30-22:30") as the phone shows it: "06:30–22:30" or "6:30 AM–10:30 PM". */
    fun span(text: String, h24: Boolean = this.h24, locale: Locale = Locale.getDefault()): String {
        val p = text.split("-").map { it.trim() }
        val a = p.getOrNull(0)?.let { app.obsi.core.time.TimeDates.parseHhmm(it) }
        val b = p.getOrNull(1)?.let { app.obsi.core.time.TimeDates.parseHhmm(it) }
        return if (a == null || b == null) text else range(a, b, h24, locale)
    }

    /** A stored "HH:mm" as the phone shows it ("19:00" or "7:00 PM"); anything else as it is, "" stays "". */
    fun ofText(text: String, h24: Boolean = this.h24, locale: Locale = Locale.getDefault()): String =
        app.obsi.core.time.TimeDates.parseHhmm(text.trim())?.let { of(it, h24, locale) } ?: text

    /**
     * A typed time of day as its minute, either way on every phone: "14:05", "2:05 PM", "2pm", "2:05p", "9" (an hour,
     * 24-hour), "4.30" or "4h30". 12 AM is midnight and 12 PM noon. Null when it is not a time.
     */
    fun parse(text: String, locale: Locale = Locale.getDefault()): Int? {
        var t = text.trim().lowercase(locale)
        val (am, pm) = amPm(locale).let { (a, p) -> a.lowercase(locale) to p.lowercase(locale) }
        var pmHalf: Boolean? = null
        fun strip(marks: List<String>, isPm: Boolean) {
            if (pmHalf != null) return
            val mark = marks.filter { it.isNotEmpty() }.sortedByDescending { it.length }.firstOrNull { t.endsWith(it) } ?: return
            t = t.removeSuffix(mark).trim()
            pmHalf = isPm
        }
        strip(listOf(am, "am", "a.m.", "a"), false)
        strip(listOf(pm, "pm", "p.m.", "p"), true)
        val m = Regex("""^(\d{1,2})(?:[:.h](\d{2}))?$""").find(t) ?: return null
        var h = m.groupValues[1].toInt()
        val mm = m.groupValues[2].ifEmpty { "0" }.toInt()
        if (mm > 59) return null
        when (pmHalf) {
            null -> if (h > 23) return null
            else -> { if (h !in 1..12) return null; h = h % 12 + if (pmHalf == true) 12 else 0 }
        }
        return h * 60 + mm
    }

    private fun twelve(h: Int) = if (h % 12 == 0) 12 else h % 12
}
