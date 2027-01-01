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
import app.obsitime.data.Details
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.SuggestionChip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** "School › Math": a path as a breadcrumb, for headers. */
fun breadcrumb(path: String): String = TimePaths.segments(path).joinToString(" › ")

/**
 * The one-line note. The keyboard's own mic dictates into it. Tags typed as #words stay in it. Typing `#` offers
 * your tags under the box, Omni-style (a few letters in order find one); a tap finishes the tag. Enter is Done:
 * [onDone] saves when given.
 */
@Composable
fun NoteField(
    note: String,
    onNote: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "What did you do?",
    tags: List<String> = emptyList(),
    onDone: (() -> Unit)? = null,
    focus: FocusRequester? = null,
    onTyping: (String?) -> Unit = {},
) {
    // A value with a cursor, so a finished tag puts the cursor after it. Text from outside (a chip) moves it to the end.
    var value by remember { mutableStateOf(TextFieldValue(note, TextRange(note.length))) }
    if (value.text != note) value = TextFieldValue(note, TextRange(note.length))
    val typing = remember(value) { if (value.selection.collapsed) Details.tagAt(value.text, value.selection.start) else null }
    val matches = remember(typing, tags) { typing?.let { (_, t) -> Details.matchTags(t, tags) }.orEmpty() }
    val typed = typing?.second?.takeIf { it.isNotEmpty() }
    androidx.compose.runtime.LaunchedEffect(typed) { onTyping(typed) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        // Core's one text box, the same as every Obsi sheet's.
        ObsiField(
            value, { v -> val t = v.text.replace('\n', ' '); value = v.copy(text = t); if (t != note) onNote(t) }, label = "Note",
            modifier = if (focus != null) Modifier.focusRequester(focus) else Modifier,
            placeholder = placeholder,
            singleLine = false, maxLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (onDone != null) onDone() else defaultKeyboardAction(ImeAction.Done) }),
        )
        val tag = typing
        if (tag != null && matches.isNotEmpty()) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).semantics { contentDescription = "Tags matching ${tag.second.ifEmpty { "what you type" }}" },
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            matches.forEach { m ->
                SuggestionChip(onClick = {
                    val (t, at) = Details.complete(value.text, tag.first, value.selection.start, m)
                    value = TextFieldValue(t, TextRange(at))
                    onNote(t)
                }, label = { Text("#$m") })
            }
        }
    }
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
    var typing by remember { mutableStateOf<String?>(null) }
    val rates = s.shared.rating != "off"
    fun save() {
        val moved = TimePaths.keyOf(path) != TimePaths.keyOf(e.shown)
        app.tracker.saveStop(e.date, e.id, rating, note, e.note, path.takeIf { moved })
        onClose()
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
                "tag" -> TagPickPanel(s.allTagsFor(path), onPick = { t -> note = Tags.add(note, t); step = null }, onBack = { step = null })
                else -> Column(
                    Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    SheetHeader(
                        if (rates) "How was it?" else "What did you do?",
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
                    NoteField(note, { note = it }, tags = s.allTagsFor(path), onDone = ::save, onTyping = { typing = it })
                    TagChips(note, s.tagsFor(path), { note = it }, onAddTag = { step = "tag" }, known = s.tags, usual = s.usualTag(path), typing = typing)
                    PillButton("Save", ::save, Modifier.padding(top = Space.s))
                    Caption("The time is already saved.")
                }
            }
        }
    }
}
