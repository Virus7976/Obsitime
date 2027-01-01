package app.obsitime

import app.obsi.core.time.TimeOffClock
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeShared
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Backup
import app.obsitime.data.Export
import app.obsitime.data.ExportOptions
import app.obsitime.data.Money
import app.obsitime.data.OffClock
import app.obsitime.data.Rounding
import app.obsitime.data.SettingChoices
import app.obsitime.data.TimeReport
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale

/** Round times where you choose, and rate per path: money only when a rate exists, never guessed. */
class MoneyTest {
    private fun rows(vararg r: PathRow) = r.associateBy { TimePaths.keyOf(it.path) }

    // ------------------------------------------------------------ Rounding

    @Test fun roundingAppliesOnlyWhereTheScopeSays() {
        val s = TimeShared.DEFAULT.copy(rounding = 15, roundingScope = "export")
        assertEquals(15, Rounding.step(s, Rounding.EXPORT))
        assertEquals(1, Rounding.step(s, Rounding.REVIEW))
        val all = s.copy(roundingScope = "all")
        assertEquals(15, Rounding.step(all, Rounding.REVIEW))
        assertEquals(15, Rounding.step(all, Rounding.TOTALS))
        // Rounding 1 is off, whatever the scope.
        assertEquals(1, Rounding.step(all.copy(rounding = 1), Rounding.EXPORT))
        assertEquals("8h 30m", Rounding.duration(hm(8, 23), 15))
        assertEquals("8h 23m", Rounding.duration(hm(8, 23), 1))
    }

    @Test fun roundTimesIsReadAndWrittenAsTheSharedKeys() {
        val s = TimeShared.readShared("---\nrounding: 15\nrounding-scope: review\n---\n")
        assertEquals(15, s.rounding)
        assertEquals("review", s.roundingScope)
        assertEquals(SettingChoices.ROUNDING_SCOPE.map { it.first }, listOf("totals", "review", "export", "all"))
        assertEquals("Review and path pages", SettingChoices.roundingScopeWords("review"))
        assertTrue(SettingChoices.ROUNDING.any { it.first == "1" })
    }

    // ------------------------------------------------------------ Rates

    @Test fun aRateIsPassedDownToThePathsUnderIt() {
        val r = rows(PathRow("Work", rate = 50.0), PathRow("Work/Acme", rate = 80.0))
        assertEquals(80.0, Money.rateOf("Work/Acme/Design", r)!!, 0.0)
        assertEquals(50.0, Money.rateOf("Work/Beta", r)!!, 0.0)
        assertEquals("Work", Money.rateFor("work/beta", r)!!.first)
        assertNull(Money.rateOf("School", r))
        assertTrue(Money.any(r))
        assertFalse(Money.any(rows(PathRow("School"))))
    }

    @Test fun amountRoundsEachPathThenMultiplies() {
        val r = rows(PathRow("Work", rate = 40.0))
        // 8h 23m at 40 an hour: exact 335.33; rounded to 15 min it is 8h 30m, 340.
        assertEquals(335.33, Money.amount(mapOf("Work/Acme" to hm(8, 23)), r), 0.001)
        assertEquals(340.0, Money.amount(mapOf("Work/Acme" to hm(8, 23)), r, 15), 0.001)
        // A path with no rate adds nothing.
        assertEquals(340.0, Money.amount(mapOf("Work/Acme" to hm(8, 23), "School" to 600), r, 15), 0.001)
        assertEquals(mapOf("Work/Acme" to 5), Money.under(mapOf("Work/Acme" to 5, "School" to 3), "work"))
    }

    @Test fun moneyUsesThePhonesCurrencySymbolOnly() {
        assertEquals("$340", Money.format(340.0, Locale.US))
        assertEquals("$12.50", Money.format(12.5, Locale.US))
        assertEquals("$1,204", Money.format(1204.0, Locale.US))
        assertEquals("$", Money.symbol(Locale.US))
        // A locale with no country has no currency: just the number, never a made-up symbol.
        assertEquals("", Money.symbol(Locale.ENGLISH))
        assertEquals("340", Money.format(340.0, Locale.ENGLISH))
        assertEquals("$50 an hour", Money.rateWords(50.0, Locale.US))
    }

    @Test fun aTypedRateIsReadLikeTheRateColumn() {
        assertEquals(true to 50.0, Money.parse("50"))
        assertEquals(true to 12.5, Money.parse("12,5"))
        assertEquals(true to 25.0, Money.parse("$25"))
        assertEquals(true to null, Money.parse("  "))
        assertFalse(Money.parse("lots").first)
        assertEquals("50", Money.cell(50.0))
        assertEquals("12.5", Money.cell(12.5))
    }

    @Test fun moneyIsNeverALearnedOffer() {
        assertFalse(Money.LEARNED_OFFER)
        assertFalse(Rounding.LEARNED_OFFER)
    }

    // ------------------------------------------------------------ The report

    private val week = listOf(
        e("2026-12-14", "a", hm(9), hm(13, 8), "Work/Acme"),
        e("2026-12-15", "b", hm(9), hm(13, 15), "Work/Acme"),
        e("2026-12-15", "c", hm(14), hm(15, 7), "School/Math"),
    )

    @Test fun aReportWithNoRateShowsNoMoney() {
        val s = TimeReport.summarize(week, "2026-12-14", "2026-12-20", clock = TimeOffClock.Clock())
        assertNull(s.amount)
        assertFalse(TimeReport.markdown(s, Locale.US).contains("Money"))
        assertFalse(TimeReport.lead(s).contains("billable"))
    }

    @Test fun anAreaAndAPathWithTheSameNameEachShowTheirOwnMoney() {
        // "Work" is both an area (Work + Work/Acme) and a path of its own: the area row must add both.
        val r = rows(PathRow("Work", rate = 50.0), PathRow("Work/Acme", rate = 80.0))
        val list = listOf(e("2026-12-14", "a", hm(9), hm(10), "Work"), e("2026-12-14", "b", hm(10), hm(11), "Work/Acme"))
        val s = TimeReport.summarize(list, "2026-12-14", "2026-12-14", clock = TimeOffClock.Clock(), rows = r)
        assertEquals(130.0, s.amount!!, 0.001)
        assertEquals(130.0, TimeReport.amountOf(s, "Work", area = true)!!, 0.001)
        assertEquals(50.0, TimeReport.amountOf(s, "Work")!!, 0.001)
        assertEquals(80.0, TimeReport.amountOf(s, "Work/Acme")!!, 0.001)
        TimeReport.markdown(s, Locale.US).let { md -> assertTrue(md, md.contains("| Work | 2h | 2.00 | 100% | $130 |")) }
    }

    @Test fun aReportRoundsByPathAndAddsUp() {
        val r = rows(PathRow("Work", rate = 40.0))
        val s = TimeReport.summarize(week, "2026-12-14", "2026-12-20", clock = TimeOffClock.Clock(), rows = r, step = 15)
        // Work/Acme 8h 23m rounds to 8h 30m; School/Math 1h 7m to 1h 0m; the total adds those.
        assertEquals(hm(8, 30), s.byPath.first { it.name == "Work/Acme" }.minutes)
        assertEquals(hm(9, 30), s.total)
        assertEquals(hm(8, 30), s.byArea.first { it.name == "Work" }.minutes)
        assertEquals(340.0, s.amount!!, 0.001)
        assertEquals(340.0, TimeReport.amountOf(s, "Work", area = true)!!, 0.001)
        assertNull(TimeReport.amountOf(s, "School"))
        val md = TimeReport.markdown(s, Locale.US)
        assertTrue(md.contains("| Area | Time | Hours | Share | Money |"))
        assertTrue(md.contains("amount: 340.00"))
        assertTrue(TimeReport.lead(s).contains("billable"))
        assertTrue(TimeReport.lead(s).contains("Rounded to 15 min."))
        // Entries keep the exact minute.
        assertEquals(hm(13, 8), s.entries.first().end)
    }

    // ------------------------------------------------------------ Export

    @Test fun csvAddsRoundedAndMoneyColumnsOnlyWhenInUse() {
        val plain = Export.csv(week, ExportOptions(ZoneOffset.UTC))
        assertEquals(Export.CSV_HEADER, plain.lineSequence().first())
        val r = rows(PathRow("Work", rate = 40.0))
        val csv = Export.csv(week, ExportOptions(ZoneOffset.UTC, step = 15, rows = r))
        val lines = csv.split("\r\n")
        assertEquals(Export.CSV_HEADER + ",rounded_minutes,rate,amount", lines[0])
        // 4h 8m: minutes stay 248, rounded 255, at 40 an hour 170.00.
        assertTrue(lines[1], lines[1].contains(",248,"))
        assertTrue(lines[1], lines[1].endsWith(",255,40,170.00"))
        // No rate on School: the money cells stay empty.
        assertTrue(lines[3], lines[3].endsWith(",60,,"))
    }

    @Test fun backupsKeepTheRate() {
        val row = PathRow("Work", colour = "#4c7bd9", rate = 12.5, countsFor = listOf("Daily tasks"))
        val o = Json.parseToJsonElement(Export.rowJson(row).toString()).jsonObject
        assertEquals(row, Backup.rowOf(o))
        // A row here with no rate takes the backup's; one with a rate keeps its own.
        assertEquals(12.5, Backup.mergeRow(PathRow("Work"), row)!!.rate!!, 0.0)
        assertEquals(30.0, Backup.mergeRow(PathRow("Work", rate = 30.0, colour = "#4c7bd9", countsFor = listOf("Daily tasks")), row)?.rate ?: 30.0, 0.0)
    }
}
