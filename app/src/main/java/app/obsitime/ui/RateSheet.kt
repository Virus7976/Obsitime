package app.obsitime.ui

import app.obsitime.data.Hm
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.ObsiField
import app.obsi.core.ui.Radius
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.selectedFill
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DayNote
import app.obsitime.data.Plan
import kotlinx.coroutines.launch

/**
 * Rate the day, the phone's twin of Hours' Rate the day: how it went against the plan (plan kept, hours, critical
 * time, counts, each block), "How could I improve?" in up to three lines, then one tap for how the day felt. Saved
 * in the daily note's properties exactly as Hours saves them: day-rating, plan-kept, critical-minutes, improve.
 * Rating today goes straight on to planning tomorrow, as on the computer.
 *
 * Keys: 1 to 3 (faces) or 1 to 5 (stars) rate at once unless a line has the keyboard; Enter goes to the next line.
 */
@Composable
fun RateSheet(date: String, say: Say, onDismiss: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val tracker = app.tracker
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = s.today?.date ?: todayYmd()
    var note by remember { mutableStateOf<String?>(null) }
    var day by remember { mutableStateOf<Day?>(null) }
    var loaded by remember { mutableStateOf(false) }
    val lines = remember { mutableStateListOf<String>() }
    LaunchedEffect(date) {
        note = runCatching { tracker.noteText(date) }.getOrNull()
        day = runCatching { tracker.days(date, date).firstOrNull() }.getOrNull()
        lines.clear()
        lines.addAll(note?.let { DayNote.rating(it) }?.improve.orEmpty().take(3))
        if (lines.size < 3) lines.add("")
        loaded = true
    }
    val plan = remember(note) { note?.let { Plan.parse(it) }.orEmpty() }
    val was = remember(note) { note?.let { DayNote.rating(it) } }
    val counts = remember(note, s.rows) { DayNote.counts(s.rows.values, note, date) }
    val score = Plan.score(plan, day)
    val faces = s.shared.rating == "faces"
    var typing by remember { mutableStateOf(false) }
    // The keys work from the start: the sheet itself takes the keyboard once it has read the day.
    val keys = remember { FocusRequester() }
    LaunchedEffect(loaded) { if (loaded) { kotlinx.coroutines.delay(300); runCatching { keys.requestFocus() } } }

    // Lines typed and the sheet closed without a rating: they are kept all the same.
    var rated by remember { mutableStateOf(false) }
    val keepNow by androidx.compose.runtime.rememberUpdatedState {
        val now = DayNote.clean(lines)
        if (!rated && loaded && now != DayNote.clean(was?.improve.orEmpty())) {
            tracker.scope.launch { runCatching { tracker.saveImprove(date, now) }.onFailure { say.show("What to improve was not saved") } }
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { keepNow() } }

    fun save(r: Int) {
        rated = true
        val improve = DayNote.clean(lines)
        val before = note.orEmpty()
        onDismiss()
        tracker.scope.launch {
            runCatching { tracker.saveRating(date, r, improve, score.percent, if (score.critical > 0) score.criticalDone else null) }
                .onSuccess {
                    say.show("Rated ${ratingWords(r, s.shared.rating)}" + (score.percent?.let { " · $it% of the plan kept" } ?: ""), "Undo") {
                        tracker.scope.launch { runCatching { tracker.restoreRating(date, before) } }
                    }
                    // The end of the day is when tomorrow gets planned: straight on, so no button has to be reached.
                    if (date == today) PlanNav.plan(tomorrow = true)
                }
                .onFailure { e -> say.show(e.message?.takeIf { it.length < 120 } ?: "Rating not saved") }
        }
    }
    val choices: List<Pair<Int, String>> = if (faces) listOf(1 to "Bad", 3 to "OK", 5 to "Good") else (1..5).map { it to "$it" }

    SmoothSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown || typing || !loaded) return@onPreviewKeyEvent false
                    val n = when (e.key) { Key.One, Key.NumPad1 -> 1; Key.Two, Key.NumPad2 -> 2; Key.Three, Key.NumPad3 -> 3; Key.Four, Key.NumPad4 -> 4; Key.Five, Key.NumPad5 -> 5; else -> 0 }
                    val c = choices.getOrNull(n - 1) ?: return@onPreviewKeyEvent false
                    save(c.first)
                    true
                }
                .focusRequester(keys).focusable(),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            val name = if (date == today) "today" else if (date == TimeDates.addDays(today, -1)) "yesterday" else date
            SheetHeader("Rate $name")
            GroupCard {
                if (score.planned > 0) ListRow("Plan kept", value = "${score.percent}% · ${TimeDates.duration(score.done)} of ${TimeDates.duration(score.planned)}")
                else ListRow("Plan", value = "No plan for this day")
                ListRow("Hours", value = day?.takeIf { it.total > 0 }?.let { TimeDates.duration(it.total) } ?: "Nothing tracked")
                if (score.critical > 0) ListRow("Focus", value = "${TimeDates.duration(score.criticalDone)} of ${TimeDates.duration(score.critical)} critical")
                counts.forEach { c -> ListRow(TimePaths.leafOf(c.path).ifEmpty { c.path }, value = "${c.done} of ${c.target}") }
            }
            if (plan.isNotEmpty()) GroupCard {
                plan.forEach { p ->
                    val len = p.end - p.start
                    val kept = minOf(len, Plan.doneMinutes(p, day))
                    ListRow(
                        "${Hm.of(p.start)} ${TimePaths.leafOf(p.path).ifEmpty { p.path }}",
                        icon = if (kept * 2 >= len) Icons.Rounded.Check else Icons.Rounded.Remove,
                        value = "${TimeDates.duration(kept)} of ${TimeDates.duration(len)}" + if (p.critical) " · critical" else "",
                    )
                }
            }
            GroupLabel("How could I improve?")
            lines.forEachIndexed { i, v ->
                ObsiField(
                    v,
                    { t ->
                        lines[i] = t
                        // The next line shows once you write in the last one, up to three.
                        if (i == lines.lastIndex && t.isNotBlank() && lines.size < 3) lines.add("")
                    },
                    label = "Improve ${i + 1}",
                    placeholder = if (i == 0) "Optional" else null,
                    modifier = Modifier.onFocusChanged { if (it.isFocused) typing = true else if (typing) typing = false },
                    keyboardOptions = KeyboardOptions(imeAction = if (i < lines.lastIndex) ImeAction.Next else ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { typing = false }),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                choices.forEachIndexed { i, (value, label) ->
                    val picked = was?.rating?.let { if (faces) faceOf(it) == value else it == value } == true
                    Box(
                        Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(Radius.tile))
                            .background(if (picked) selectedFill() else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(enabled = loaded, onClickLabel = "Rate $label") { save(value) }
                            .semantics { contentDescription = (if (faces) label else "$value of 5") + if (picked) ", picked" else "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (faces) label else "★$value", style = MaterialTheme.typography.titleMedium, color = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

