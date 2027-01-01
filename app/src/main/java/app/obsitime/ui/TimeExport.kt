package app.obsitime.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.obsi.core.export.ExportOption
import app.obsi.core.export.ExportPdf
import app.obsi.core.export.ExportSheet
import app.obsi.core.export.ExportZip
import app.obsi.core.time.Entry
import app.obsi.core.ui.SheetOrigin
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DataTools
import app.obsitime.data.DateSpan
import app.obsitime.data.Export
import app.obsitime.data.ExportFormat
import app.obsitime.data.TimeReport
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Every way time leaves the app, for one range (a day, a Review range, or dates picked in Settings), as rows of
 * core's one Save and share sheet: a report (PDF, Markdown, or a note in the vault), the data (CSV, calendar,
 * JSON, the vault's own lines) and the time files as they are. Nothing is read until a row runs, and then the
 * entries are read once for every row of the sheet.
 */
object TimeExports {
    /** Reads the entries the first time a row asks, then hands every later row the same list. */
    private class Once(private val tools: DataTools) {
        private val lock = Mutex()
        private var list: List<Entry>? = null
        suspend fun get(): List<Entry> = lock.withLock { list ?: tools.entries().also { list = it } }
    }

    fun options(tools: DataTools, span: DateSpan): List<ExportOption> {
        val once = Once(tools)
        val from = span.from
        val to = span.to
        // The report carries each goal's progress and how many days made it (a month's report is "Hit 18 of 30 days").
        // Rounded and with money when Settings › Storage › Round times covers exports and a path has a rate.
        suspend fun summary() = tools.options().let { o -> TimeReport.summarize(once.get(), from, to, o.resolve, rows = o.rows, step = o.step) }
            .let { s -> s.copy(goals = runCatching { tools.goalLines(s.from, s.to) }.getOrDefault(emptyList())) }
        fun report(s: TimeReport.Summary) = Export.baseName(s.from, s.to, "report")
        val reportName = Export.baseName(from, to, "report")
        suspend fun data(f: ExportFormat) = tools.make(once.get(), f, span).text
        val dataName = Export.baseName(from, to)

        val rows = arrayListOf(
            ExportOption("report-pdf", "Report (PDF)", "Totals per path, ready to print or send", Icons.Rounded.PictureAsPdf, "pdf", name = reportName, group = "Report") { _, out, progress ->
                progress(0.1f)
                val doc = TimeReport.doc(summary())
                progress(0.4f)
                ExportPdf.write(doc, out) { progress(0.4f + it * 0.6f) }
            },
            ExportOption.text("report-md", "Report (Markdown)", "For Obsidian, with tables of totals", Icons.Rounded.Description, "md", reportName, "Report") {
                TimeReport.markdown(summary())
            },
        )
        if (tools.canSaveToVault) rows += ExportOption.action(
            "report-vault", "Report in your vault", "Saves the note to Obsi/ObsiTime/Reports", Icons.Rounded.Diamond, group = "Report",
        ) { _ ->
            val s = summary()
            tools.saveReport(report(s), TimeReport.markdown(s))
            "Saved to Obsi/ObsiTime/Reports"
        }
        rows += listOf(
            ExportOption.text("csv", "Spreadsheet (CSV)", "A row per entry, for Excel, Sheets and other trackers", Icons.Rounded.TableChart, "csv", dataName, "Data") { data(ExportFormat.Csv) },
            ExportOption.text("ics", "Calendar (ICS)", "An event per entry, for any calendar", Icons.Rounded.Event, "ics", dataName, "Data") { data(ExportFormat.Ics) },
            ExportOption.text("json", "JSON", "Every entry, with your settings and paths", Icons.Rounded.Code, "json", dataName, "Data") { data(ExportFormat.Json) },
            ExportOption.text("lines", "Time lines (Markdown)", "The same lines as your vault, a heading per day", Icons.AutoMirrored.Rounded.Notes, "md", Export.baseName(from, to, "lines"), "Data") { data(ExportFormat.Markdown) },
            ExportOption.zip("files", "Time files (zip)", "Your month notes as they are, untouched", name = Export.baseName(from, to, "files"), group = "Files", icon = Icons.Rounded.FolderZip) { _ ->
                val files = tools.rawFiles(span)
                if (files.isEmpty()) throw IllegalStateException("No time files hold these dates.")
                files.map { (path, text) -> ExportZip.Entry.text(path, text) }
            },
        )
        return rows
    }
}

/**
 * The Save and share sheet for [span], titled [title] ("15–21 Dec"), growing from [origin]. Used by a day and by
 * Review; Settings' Export and import adds a step to pick the dates first.
 */
@Composable
fun TimeExportSheet(span: DateSpan, title: String, onDismiss: () -> Unit, origin: SheetOrigin? = null) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val tools = remember { DataTools(app) }
    val options = remember(span) { TimeExports.options(tools, span) }
    ExportSheet(title = title, options = options, onDismiss = onDismiss, origin = origin)
}
