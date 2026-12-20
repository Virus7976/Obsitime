package app.obsitime

import app.obsi.core.time.BuildInput
import app.obsi.core.time.Day
import app.obsi.core.time.DayBuild
import app.obsi.core.time.Entry
import app.obsi.core.time.Now

/** Small builders for days in tests: entries go through core's real DayBuild, as the app reads them. */
object TimeFixtures {
    fun e(date: String, id: String, start: Int, end: Int?, path: String, rating: Int? = null, note: String = "", device: String = "phone") =
        Entry(id, start, end, path, rating, note, true, device, date)

    fun hm(h: Int, m: Int = 0) = h * 60 + m

    /** The days [dates], built from [entries], with "now" at [now] when given. */
    fun days(dates: List<String>, entries: List<Entry>, now: Now? = null): List<Day> =
        DayBuild.buildDays(dates, BuildInput(entries, now = now))

    fun day(date: String, entries: List<Entry>, now: Now? = null): Day = days(listOf(date), entries, now).first()
}
