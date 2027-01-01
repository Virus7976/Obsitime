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
import app.obsitime.data.AfterStop
import app.obsi.core.ui.SheetOrigin
import app.obsi.core.ui.reduceMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
 * Where the after-stop sheet grows from: Today's running card and Start, where Stop, Switch task and Then are.
 * Null bounds (another page) open it plain.
 */
val AskOrigin = SheetOrigin()

/**
 * Shows the after-stop sheet whenever a Stop or a switch in the app asks ([app.obsitime.data.Tracker.asking]).
 * One host per window: the app's shell and the stop-from-a-widget screen. [onClose] runs after it closes.
 */
@Composable
fun AfterStopHost(say: Say, onClose: () -> Unit = {}) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val ask by app.tracker.asking.collectAsState()
    ask?.let { a ->
        key(a.entry.date, a.entry.id) {
            StopSheet(a.entry, a.steps, say, origin = AskOrigin.takeIf { it.bounds != null }, onClose = { app.tracker.doneAsking(a.entry.id); onClose() })
        }
    }
}

/** Material's emphasized easing: quick out of the gate, a long soft landing. */
private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * The after-stop sheet: opens after Stop or a switch in the app, about the entry that just ended (the new one
 * already runs). One question at a time, each sliding in from the right: [AfterStop.Step.RATE] "How was Math?"
 * (a tap answers and moves on), then [AfterStop.Step.DETAILS] the note and tags. Only the [steps] given are
 * asked. Skip leaves that step as it was; Save, a swipe down or Back keep what was chosen. The time is saved already.
 */
@Composable
fun StopSheet(e: DayEntry, steps: List<AfterStop.Step>, say: Say, onClose: () -> Unit, origin: SheetOrigin? = null) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val still = reduceMotion()
    var rating by remember { mutableStateOf(e.rating) }
    var note by remember { mutableStateOf(e.note) }
    // Stopped the wrong one ("school" when it was Math): change it right here.
    var path by remember { mutableStateOf(e.shown) }
    var page by remember { mutableStateOf<String?>(null) }
    var at by remember { mutableIntStateOf(0) }
    var typing by remember { mutableStateOf<String?>(null) }
    var closing by remember { mutableStateOf(false) }
    val leaf = TimePaths.leafOf(path).ifEmpty { path }
    fun changed() = rating != e.rating || note.trim() != e.note.trim() || path != e.shown
    fun save() {
        val moved = TimePaths.keyOf(path) != TimePaths.keyOf(e.shown)
        if (changed()) app.tracker.saveStop(e.date, e.id, rating, note, e.note, path.takeIf { moved })
    }
    // Save and Skip close it themselves: it slides away, then goes.
    fun finish() {
        if (closing) return
        closing = true
        save()
        scope.launch { runCatching { sheet.hide() }; onClose() }
    }
    fun next() { if (at < steps.lastIndex) at++ else finish() }
    fun dismiss() {
        // The sheet is already hiding here, so never keep it open: keep what was chosen, then close.
        if (closing) return
        closing = true
        save()
        onClose()
    }
    fun counted(words: String) = if (steps.size > 1) "$words · ${at + 1} of ${steps.size}" else words
    SmoothSheet(onDismissRequest = ::dismiss, sheetState = sheet, origin = origin) {
        SheetPages(page, onBack = { page = null }) { sub ->
            when (sub) {
                "path" -> TimePathPicker(
                    known = s.known, recents = s.recents, rows = s.rows, title = "Path",
                    today = s.today?.rolled.orEmpty(), onBack = { page = null },
                    onPick = { p, _ -> path = TimePaths.cleanPath(p).ifBlank { path }; page = null },
                )
                "tag" -> TagPickPanel(s.allTagsFor(path), onPick = { t -> note = Tags.add(note, t); page = null }, onBack = { page = null })
                // One step after the other on a shared axis: the next comes in from the right as this one leaves left.
                else -> AnimatedContent(
                    at,
                    transitionSpec = {
                        if (still) (EnterTransition.None togetherWith ExitTransition.None).using(SizeTransform { _, _ -> snap() })
                        else {
                            val on = targetState > initialState
                            (slideInHorizontally(tween(300, easing = Emphasized)) { w -> if (on) w / 5 else -w / 5 } + fadeIn(tween(210, delayMillis = 90))) togetherWith
                                (slideOutHorizontally(tween(300, easing = Emphasized)) { w -> if (on) -w / 5 else w / 5 } + fadeOut(tween(90))) using
                                SizeTransform(clip = false) { _, _ -> tween(300, easing = Emphasized) }
                        }
                    },
                    label = "askStep",
                ) { i ->
                    Column(
                        Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
                        verticalArrangement = Arrangement.spacedBy(Space.s),
                    ) {
                        when (steps.getOrNull(i)) {
                            AfterStop.Step.RATE -> {
                                var moving by remember { mutableStateOf(false) }
                                SheetHeader(
                                    "How was $leaf?", subtitle = counted(TimeDates.duration(e.min)),
                                    trailing = { TextButton(onClick = { rating = e.rating; next() }) { Text("Skip") } },
                                )
                                // A tap answers: the pick shows for a beat, then the next question (or it closes).
                                RatingRow(rating, { r ->
                                    rating = r
                                    if (r != null && !moving) { moving = true; scope.launch { if (!still) delay(160); next() } }
                                })
                            }
                            AfterStop.Step.DETAILS -> {
                                SheetHeader(
                                    "Add details", subtitle = counted("$leaf · ${TimeDates.duration(e.min)}"),
                                    trailing = { TextButton(onClick = { note = e.note; path = e.shown; finish() }) { Text("Skip") } },
                                )
                                GroupCard {
                                    ListRow(
                                        "Path", value = breadcrumb(path), icon = Icons.Rounded.Route, onClick = { page = "path" },
                                        trailing = { PathDot(pathColour(path, s.rows), Modifier.padding(end = Space.s), size = 12) },
                                    )
                                }
                                NoteField(note, { note = it }, tags = s.allTagsFor(path), onDone = ::finish, onTyping = { typing = it })
                                TagChips(note, s.tagsFor(path), { note = it }, onAddTag = { page = "tag" }, known = s.tags, usual = s.usualTag(path), typing = typing)
                                PillButton("Save", ::finish, Modifier.padding(top = Space.s))
                                Caption("The time is already saved.")
                            }
                            null -> {}
                        }
                    }
                }
            }
        }
    }
}
