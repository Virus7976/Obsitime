package app.obsitime.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.obsi.core.ui.ObsiField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Route
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PathDot
import app.obsi.core.ui.pathColour
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.Caption
import app.obsi.core.ui.CapsLabel
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.Radius
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SheetPages
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Tags

/** "School › Math": a path as a breadcrumb, for headers. */
fun breadcrumb(path: String): String = TimePaths.segments(path).joinToString(" › ")

/** The one-line note. The keyboard's own mic dictates into it. Tags typed as #words stay in it. */
@Composable
fun NoteField(note: String, onNote: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "What did you do?") {
    // Core's one text box, the same as every Obsi sheet's.
    ObsiField(
        note, { onNote(it.replace('\n', ' ')) }, label = "Note",
        modifier = modifier,
        placeholder = placeholder,
        singleLine = false, maxLines = 3,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
    )
}

/**
 * The Stop sheet (brief "Stop"): opens after Stop in the app. The entry is already saved; this only adds how it
 * went, tags and a note. Save, a swipe down or Back keep what you chose; Skip keeps the entry as it was.
 */
@Composable
fun StopSheet(e: DayEntry, say: Say, onClose: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var rating by remember { mutableStateOf(e.rating) }
    var note by remember { mutableStateOf(e.note) }
    // Stopped the wrong one ("school" when it was Math): change it right here.
    var path by remember { mutableStateOf(e.shown) }
    var step by remember { mutableStateOf<String?>(null) }
    val rates = s.shared.rating != "off"
    fun save() {
        val moved = TimePaths.keyOf(path) != TimePaths.keyOf(e.shown)
        app.tracker.saveStop(e.date, e.id, rating, note, e.note, path.takeIf { moved })
        onClose()
        if (rating != null || moved || note.trim() != e.note.trim()) say.show("Saved")
    }
    fun dismiss() {
        // The sheet is already hiding here, so never keep it open: keep what was chosen, then close.
        if (rating != e.rating || note.trim() != e.note.trim() || path != e.shown) save() else onClose()
    }
    SmoothSheet(onDismissRequest = ::dismiss, sheetState = sheet) {
        SheetPages(step, onBack = { step = null }) { page ->
            when (page) {
                "path" -> TimePathPicker(
                    known = s.known, recents = s.recents, rows = s.rows, title = "Path",
                    today = s.today?.rolled.orEmpty(), onBack = { step = null },
                    onPick = { p, _ -> path = TimePaths.cleanPath(p).ifBlank { path }; step = null },
                )
                "tag" -> TagPickPanel(s.tagsFor(path), onPick = { t -> note = Tags.add(note, t); step = null }, onBack = { step = null })
                else -> Column(
                    Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    SheetHeader(
                        if (rates) "How did it go?" else "What did you do?",
                        subtitle = TimeDates.duration(e.min),
                        trailing = { TextButton(onClick = onClose) { Text("Skip") } },
                    )
                    GroupCard {
                        ListRow(
                            "Path", value = breadcrumb(path), icon = Icons.Rounded.Route, onClick = { step = "path" },
                            trailing = { PathDot(pathColour(path, s.rows), Modifier.padding(end = Space.s), size = 12) },
                        )
                    }
                    if (rates) RatingRow(rating, { rating = it })
                    CapsLabel("Tags")
                    TagChips(note, s.tagsFor(path), { note = it }, onAddTag = { step = "tag" }, known = s.tags)
                    NoteField(note, { note = it })
                    PillButton("Save", ::save, Modifier.padding(top = Space.s))
                    Caption("The time is already saved.")
                }
            }
        }
    }
}
