package app.obsitime.ui

import app.obsitime.data.Hm
import app.obsitime.data.DayStart
import androidx.compose.material.icons.rounded.Today
import app.obsi.core.ui.PickItem
import app.obsi.core.ui.QuickPickPanel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.CapsLabel
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.NoticeCard
import app.obsi.core.ui.PathDot
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SheetPages
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.pathColour
import app.obsitime.ObsiTimeApp
import app.obsitime.data.EntryMath
import app.obsitime.data.Tags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the entry sheet works on: an entry being edited ([source] set) or a new one (Add past entry, a gap).
 * Minutes are of [date]; an [end] at or past 1440 is the next day.
 */
data class EntryDraft(
    val date: String,
    val path: String,
    val start: Int,
    val end: Int?,
    val rating: Int? = null,
    val note: String = "",
    val source: DayEntry? = null,
)

/** The entries of [date] and the days beside it, from memory: what an edit on [date] could overlap. */
@Composable
fun rememberNear(date: String): List<DayEntry> =
    (listOf(TimeDates.addDays(date, -1), date, TimeDates.addDays(date, 1)).flatMap { rememberDay(it)?.entries.orEmpty() })
        .distinctBy { it.date + "|" + it.id }

/** The draft for an existing entry, with its counted end when it has none of its own. */
fun draftOf(e: DayEntry) = EntryDraft(e.date, e.path, e.start, if (e.running) null else e.end ?: e.until, e.rating, e.note, e)

/** Edit [e]. */
@Composable
fun EntrySheet(e: DayEntry, @Suppress("UNUSED_PARAMETER") day: Day?, say: Say, onClose: () -> Unit) = EntrySheet(draftOf(e), say, onClose)

/**
 * The entry sheet (brief "Entry sheet" and "Add past entry"): path, from and to on wheels (to may be the next
 * day), how it went, tags and the note. Editing also offers Continue, Split and Delete (with Undo). When the
 * new times overlap other entries, the sheet says exactly what saving will change, before you save.
 */
@Composable
fun EntrySheet(draft: EntryDraft, say: Say, onClose: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val src = draft.source
    val running = src?.running == true
    var path by remember { mutableStateOf(draft.path) }
    var start by remember { mutableIntStateOf(draft.start) }
    var end by remember { mutableStateOf(draft.end) }
    var rating by remember { mutableStateOf(draft.rating) }
    var note by remember { mutableStateOf(draft.note) }
    var step by remember { mutableStateOf<String?>(null) }
    var typing by remember { mutableStateOf<String?>(null) }
    // A new entry can go on another day (yesterday's forgotten hour): the Day row picks it.
    var date by remember { mutableStateOf(draft.date) }

    // The other entries near the day, to say what saving would trim. From memory, so the sheet opens with them;
    // today is the live one. Each is compared in its own note's minutes ([DayStart.overlaps]): with Day starts at,
    // a day holds entries of two dates, and one that only shares the clock time must never be trimmed.
    val others = rememberNear(date)
    val trims = end?.let { DayStart.overlaps(others, src?.id, date, start, it) }.orEmpty()
    // A new entry on a day that starts at 04:00 may sit in its small hours (past 1440): times are read from there.
    val base = DayStart.base(start)
    val valid = TimePaths.cleanPath(path).isNotEmpty() && (if (running) true else (end ?: 0) > start)
    val minutes = (end ?: src?.until ?: start) - start

    fun save() {
        // An end you did not touch, on an entry closed by the next start, stays unwritten.
        val endToSave = if (src != null && src.end == null && end == draft.end) null else end
        // Close at once: the write can wait a few seconds for GitSync to pull first, and a sheet that stays
        // open looks like Save did nothing. The write goes on in the tracker's own scope after the sheet is gone.
        onClose()
        app.tracker.scope.launch {
            val gone = app.tracker.saveEntry(date, src?.id.orEmpty(), path, start, endToSave, rating, note, trims)
            withContext(Dispatchers.Main) { when {
                gone.isNotEmpty() -> say.show(if (gone.size == 1) "Saved. 1 entry removed" else "Saved. ${gone.size} entries removed", "Undo") { app.tracker.restoreMany(gone) }
                trims.isNotEmpty() -> say.show("Saved. Overlaps trimmed")
                src == null -> say.show("Added ${TimePaths.leafOf(path)}")
                else -> {} // the list shows the change: no "Saved" on top of it
            } }
        }
    }

    // Swiping the sheet away keeps your changes, as on the Stop sheet. A new entry with no path picked yet is dropped.
    fun dismiss() {
        val changed = src != null && (path != draft.path || start != draft.start || end != draft.end || rating != draft.rating || note != draft.note)
        // A new entry you picked a path for is kept too: a swipe is not a way to lose it.
        val pickedNew = src == null && path.isNotBlank() && path != draft.path
        if ((changed || pickedNew) && valid) save() else onClose()
    }

    SmoothSheet(onDismissRequest = ::dismiss, sheetState = sheet) {
        // Every step keeps the sheet at one height. A sheet that grows back after the clock step is still moving
        // when you tap, and a tap on a moving sheet stops it instead of pressing the row under your finger.
        SheetPages(step, onBack = { step = null }, modifier = Modifier.fillMaxHeight()) { page ->
            when (page) {
                "path" -> TimePathPicker(
                    known = s.known, recents = s.recents, rows = s.rows, title = "Path",
                    today = s.today?.rolled.orEmpty(), onBack = { step = null },
                    onPick = { p, _ -> path = TimePaths.cleanPath(p); step = null },
                )
                "start" -> ClockStep("From", start, onBack = { step = null }) { picked, _ ->
                    // A new entry's time before the day start (Day starts at) is the small hours after it.
                    val m = if (src == null) DayStart.lift(picked) else picked
                    // A start moved past the end keeps the entry's length.
                    val len = (end ?: start) - start
                    start = m
                    end = end?.let { if (it <= m) m + maxOf(1, len) else it }
                    step = null
                }
                "end" -> ClockStep("To", end ?: start, onBack = { step = null }, nextDay = EntryMath.isNextDay((end ?: start) - base)) { m, next ->
                    end = DayStart.endFrom(start, m, next); step = null
                }
                "split" -> ClockStep(
                    "Split at", EntryMath.middle(start, end ?: start), onBack = { step = null }, saveLabel = "Split",
                    caption = "${Hm.of(start)}–${Hm.of(end ?: start)}",
                ) { m, _ ->
                    val e = src
                    val at = e?.let { EntryMath.splitAt(start, end ?: it.until, m) }
                    if (e == null || at == null) say.show("Pick a time inside the entry") else {
                        app.tracker.split(draft.date, e, at); onClose(); say.show("Split at ${Hm.of(m)}")
                    }
                }
                "day" -> {
                    val today = s.today?.date ?: todayYmd()
                    val recent = rememberDays(TimeDates.addDays(today, -59), today).orEmpty().associateBy { it.date }
                    QuickPickPanel(
                        title = "Day",
                        items = (0..59).map { TimeDates.addDays(today, -it) }.map { d ->
                            val got = recent[d]?.total ?: 0
                            PickItem(d, dayTitle(d, today), subtitle = if (got > 0) "${TimeDates.duration(got)} tracked" else "Nothing tracked")
                        },
                        selected = date,
                        onPick = { date = it.id; step = null },
                        placeholder = "Find a day",
                        onBack = { step = null },
                    )
                }
                "tag" -> TagPickPanel(s.allTagsFor(path), onPick = { t -> note = Tags.add(note, t); step = null }, onBack = { step = null })
                else -> Column(
                    Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    SheetHeader(
                        if (src == null) "Add past entry" else "Edit entry",
                        subtitle = listOfNotNull(dayTitle(date, s.today?.date ?: todayYmd()), if (minutes > 0 && !running) TimeDates.duration(minutes) else null).joinToString(" · "),
                    )
                    // An entry you tapped (on the Plan page, the strip or the list) opens on its details: the note, then
                    // your tags for this path, one tap each. The times are below.
                    if (src != null) {
                        NoteField(note, { note = it }, tags = s.allTagsFor(path), onDone = { if (valid) save() }, onTyping = { typing = it })
                        TagChips(note, s.tagsFor(path), { note = it }, onAddTag = { step = "tag" }, known = s.tags, usual = s.usualTag(path), typing = typing)
                    }
                    GroupCard {
                        if (src == null) ListRow("Day", value = dayTitle(date, s.today?.date ?: todayYmd()), icon = Icons.Rounded.Today, onClick = { step = "day" })
                        ListRow(
                            "Path", value = path.ifBlank { "Pick one" }, icon = Icons.Rounded.Route, onClick = { step = "path" },
                            trailing = if (path.isNotBlank()) ({ PathDot(pathColour(path, s.rows), Modifier.padding(end = Space.s), size = 12) }) else null,
                        )
                        // One tap meets the entry before (From) or after (To), so no gap or overlap is left.
                        val snap = remember(others, src?.id, start, end) { EntryMath.snaps(others, src?.id, start, end) }
                        val snapFrom = snap.from
                        val snapTo = snap.to
                        ListRow(
                            "From", value = Hm.of(start), icon = Icons.Rounded.Schedule, onClick = { step = "start" },
                            subtitle = snapFrom?.let { "Previous ended ${Hm.of(it)}" },
                            trailing = if (snapFrom != null) ({ RowAction("Use ${Hm.of(snapFrom)}", { start = snapFrom }) }) else null,
                        )
                        if (running) ListRow("To", value = "Running", icon = Icons.Rounded.Timer)
                        else ListRow(
                            "To", value = end?.let { Hm.of(it) + if (EntryMath.isNextDay(it - base)) " +1 day" else "" } ?: "Pick a time",
                            icon = Icons.Rounded.Schedule, onClick = { step = "end" },
                            subtitle = snapTo?.let { "Next starts ${Hm.of(it)}" },
                            trailing = if (snapTo != null) ({ RowAction("Use ${Hm.of(snapTo)}", { end = snapTo }) }) else null,
                        )
                    }
                    if (trims.isNotEmpty()) NoticeCard("Saving changes other entries: " + trims.joinToString("; ") { EntryMath.words(it) } + ".")
                    if (s.shared.rating != "off") { CapsLabel("How was it"); RatingRow(rating, { rating = it }) }
                    if (src == null) {
                        CapsLabel("Details")
                        NoteField(note, { note = it }, tags = s.allTagsFor(path), onTyping = { typing = it })
                        TagChips(note, s.tagsFor(path), { note = it }, onAddTag = { step = "tag" }, known = s.tags, usual = s.usualTag(path), typing = typing)
                    }
                    PillButton(if (src == null) "Add" else "Save", ::save, Modifier.padding(top = Space.s), enabled = valid)
                    if (src != null) GroupCard(Modifier.padding(top = Space.s)) {
                        // Continue starts it again: nothing to do for the one that runs now.
                        if (!running) ListRow("Continue", subtitle = "Start ${TimePaths.leafOf(src.shown)} again now", icon = Icons.Rounded.PlayArrow, onClick = {
                            app.tracker.start(src.shown); onClose(); say.show("Started ${TimePaths.leafOf(src.shown)}")
                        })
                        if (!running && minutes >= 2) ListRow("Split", icon = Icons.Rounded.ContentCut, onClick = { step = "split" })
                        ListRow(Icons.Rounded.Delete, "Delete", tint = MaterialTheme.colorScheme.error) {
                            onClose()
                            scope.launch {
                                val gone = app.tracker.removeNow(src.date, src.id) ?: return@launch
                                say.show("Deleted ${TimePaths.leafOf(src.shown)}", "Undo") { app.tracker.restore(src.date, gone) }
                            }
                        }
                    }
                    // Learned setup: a saved entry's sheet may carry one offer about its path ("8 of 10 Reading
                    // entries had notes. Always ask?"), never while it runs.
                    if (src != null && !running) LearnedOfferRow(OfferSurface.ENTRY, say, path = src.shown, modifier = Modifier.padding(top = Space.s))
                }
            }
        }
    }
}
