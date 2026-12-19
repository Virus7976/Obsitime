package app.obsitime.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.Edit
import app.obsi.core.time.TimeDates
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PathPicker
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.TextStep
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.launch

private enum class EPage { Main, Path, Start, End, Note, Split }

/**
 * One entry (design §8): path, times, rating and note; split it, join it with the next one, or delete it with
 * Undo. Any device's entry can be edited here: it is an edit you asked for.
 */
@Composable
fun EntrySheet(e: DayEntry, day: Day?, say: Say, onClose: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var page by remember { mutableStateOf(EPage.Main) }
    val next = day?.entries?.let { list -> list.getOrNull(list.indexOfFirst { it.id == e.id && it.device == e.device } + 1) }
    fun edit(c: Edit) = app.tracker.edit(e.date, e.id, c)

    SmoothSheet(onDismissRequest = onClose, sheetState = sheet) {
        AnimatedContent(page, label = "entry") { p ->
            when (p) {
                EPage.Main -> Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = Space.l)) {
                    SheetHeader(e.shown, subtitle = listOfNotNull(e.date.takeIf { it != day?.date }, "${TimeDates.hhmm(e.start)}–${if (e.running) "now" else TimeDates.hhmm(e.until)}", TimeDates.duration(e.min)).joinToString(" · "))
                    RatingPills(e.rating, { r -> app.tracker.rate(e.date, e.id, r) }, Modifier.padding(horizontal = Space.gutter, vertical = Space.s))
                    Column(Modifier.padding(horizontal = Space.gutter, vertical = Space.s)) {
                        GroupCard {
                            ListRow("Path", value = e.path, icon = Icons.Rounded.Route, onClick = { page = EPage.Path })
                            ListRow("Start", value = TimeDates.hhmm(e.start), icon = Icons.Rounded.Schedule, onClick = { page = EPage.Start })
                            if (!e.running) ListRow("End", value = TimeDates.hhmm(e.until), icon = Icons.Rounded.Schedule, onClick = { page = EPage.End })
                            ListRow("Note", subtitle = e.note.ifBlank { "What did you do?" }, icon = Icons.AutoMirrored.Rounded.Notes, onClick = { page = EPage.Note })
                        }
                    }
                    Column(Modifier.padding(horizontal = Space.gutter, vertical = Space.s)) {
                        GroupCard {
                            if (!e.running && e.min >= 2) ListRow("Split", icon = Icons.Rounded.ContentCut, onClick = { page = EPage.Split })
                            if (next != null) ListRow("Join with ${next.shown}", icon = Icons.AutoMirrored.Rounded.CallMerge, onClick = {
                                app.tracker.mergeNext(e.date, e, next); onClose(); say.show("Joined")
                            })
                            ListRow("Delete", icon = Icons.Rounded.Delete, titleColor = Color(0xFFD9534F), onClick = {
                                onClose()
                                scope.launch {
                                    val gone = app.tracker.removeNow(e.date, e.id) ?: return@launch
                                    say.show("Deleted ${e.shown}", "Undo") { app.tracker.restore(e.date, gone) }
                                }
                            })
                        }
                    }
                }
                EPage.Path -> PathPicker(
                    known = s.known, recents = s.recents, rows = s.rows, title = "Path", onBack = { page = EPage.Main },
                    onPick = { path, _ -> edit(Edit(path = path)); page = EPage.Main },
                )
                EPage.Start -> ClockStep("Start", e.start, onBack = { page = EPage.Main }) { m -> edit(Edit(start = m)); page = EPage.Main }
                EPage.End -> ClockStep("End", e.until % TimeDates.DAY, onBack = { page = EPage.Main }) { m ->
                    // An end before the start is the next day ("+1").
                    edit(Edit(end = if (m <= e.start) m + TimeDates.DAY else m)); page = EPage.Main
                }
                EPage.Split -> ClockStep("Split at", (e.start + e.min / 2) % TimeDates.DAY, onBack = { page = EPage.Main }) { m ->
                    val at = if (m < e.start) m + TimeDates.DAY else m
                    app.tracker.split(e.date, e, at); onClose(); say.show("Split at ${TimeDates.hhmm(m)}")
                }
                EPage.Note -> TextStep("Note", initial = e.note, placeholder = "What did you do?", onBack = { page = EPage.Main }) { t ->
                    edit(Edit(note = t.trim())); page = EPage.Main
                }
            }
        }
    }
}

/** A time of day with the phone's own clock picker. */
@Composable
private fun ClockStep(title: String, minute: Int, onBack: () -> Unit, onSave: (Int) -> Unit) {
    val ctx = LocalContext.current
    val t = rememberTimePickerState(minute / 60 % 24, minute % 60, android.text.format.DateFormat.is24HourFormat(ctx))
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = Space.l), horizontalAlignment = Alignment.CenterHorizontally) {
        SheetHeader(title, onBack = onBack)
        TimePicker(t, Modifier.padding(Space.l))
        Row(Modifier.padding(horizontal = Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            PillButton("Save", { onSave(t.hour * 60 + t.minute) })
        }
    }
}
