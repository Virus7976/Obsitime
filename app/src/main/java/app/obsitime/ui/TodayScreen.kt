package app.obsitime.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.Gap
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.PathDot
import app.obsi.core.ui.PathPicker
import app.obsi.core.ui.PathText
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.SwipeAction
import app.obsi.core.ui.SwipeRow
import app.obsi.core.ui.TextStep
import app.obsi.core.ui.pathColour
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the in-app picker sheet is for. */
private sealed class PickFor {
    object Start : PickFor()
    data class Fill(val gap: Gap) : PickFor()
}

/**
 * Today (design §8): what runs, one tap to switch to a recent path, the day as a bar with its gaps, what the
 * background changed (with Undo), and today's entries with their rating and note.
 */
@Composable
fun TodayScreen(
    say: Say,
    focus: Pair<String, String>?,
    onFocused: () -> Unit,
    showGaps: Boolean,
    onGapsShown: () -> Unit,
    openSettings: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val scope = rememberCoroutineScope()
    var pick by remember { mutableStateOf<PickFor?>(null) }
    var editing by remember { mutableStateOf<DayEntry?>(null) }
    var noting by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val day = s.today

    LaunchedEffect(focus, day) {
        val f = focus ?: return@LaunchedEffect
        val d = day ?: return@LaunchedEffect
        // An entry from another day (a late reflection tap) opens in its own sheet all the same.
        val e = d.entries.firstOrNull { it.id == f.second && it.date == f.first }
            ?: app.tracker.days(f.first, f.first).firstOrNull()?.entries?.firstOrNull { it.id == f.second }
        editing = e
        onFocused()
    }
    LaunchedEffect(showGaps, day) {
        if (showGaps && day != null) { list.animateScrollToItem(3.coerceAtMost(list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)); onGapsShown() }
    }

    val phone by app.phone.state.collectAsState()
    val link = rememberVaultLink()

    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, top = Space.s, bottom = 120.dp)) {
        item("running") {
            RunningCard(
                s.running, s.runningStartMs,
                onStop = { app.tracker.stop() },
                onSwitch = { pick = PickFor.Start },
                onNote = { noting = true },
                onOpen = { editing = s.running },
            )
        }
        item("recents") {
            // Nothing tracked yet: your favourites, else a few common ones, so the very first start is one tap too.
            val chips = s.recents.ifEmpty { phone.favourites.ifEmpty { STARTERS.take(6) } }
            Recents(chips, s.rows, s.running?.shown, onStart = { app.tracker.start(it) }, onMore = { pick = PickFor.Start })
        }
        // No vault: tracking works the same, kept on the phone. One calm line, never a blocking screen.
        if (s.loaded && (!s.vault || s.onPhone > 0)) item("phone") {
            NotInVault(
                text = if (!s.vault) "Not saved to Obsidian yet" else "${s.onPhone} not in Obsidian yet",
                action = if (!s.vault) "Link vault" else "Try again",
                onAction = { if (!s.vault) link.launch(link.other != null) else scope.launch { runCatching { app.tracker.load() } } },
            )
        }
        if (day != null && day.entries.isNotEmpty()) item("bar") { DayBar(day, s.rows) }
        if (s.changes.isNotEmpty()) {
            item("changes-label") { GroupLabel("Changed for you", Modifier.padding(top = Space.l)) }
            items(s.changes, key = { "c:" + it.date + it.id + it.text }) { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(c.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Tag("Undo", onClick = { app.tracker.undo(c) })
                    Spacer(Modifier.width(6.dp))
                    Tag("OK", onClick = { app.tracker.dismissChange(c) })
                }
            }
        }
        if (day != null && day.gaps.isNotEmpty() && day.entries.isNotEmpty()) {
            item("gaps-label") { GroupLabel("Not tracked", Modifier.padding(top = Space.l), trailing = TimeDates.duration(day.untracked)) }
            items(day.gaps.filter { it.end - it.start >= 5 }, key = { "g:${it.start}" }) { g ->
                val guess = s.guesses[g.start]
                Row(
                    Modifier.fillMaxWidth().clip24().clickable { pick = PickFor.Fill(g) }.heightIn(min = 48.dp).padding(horizontal = Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${TimeDates.hhmm(g.start)}–${TimeDates.hhmm(g.end)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (guess != null) Tag("${TimePaths.leafOf(guess.path)}?", onClick = { app.tracker.add(day.date, guess.path, g.start, g.end); say.show("Filled with ${guess.path}") })
                    else Icon(Icons.Rounded.Add, "Fill in", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (day != null) {
            item("entries-label") {
                GroupLabel(if (day.entries.isEmpty()) "Nothing tracked yet" else "Today", Modifier.padding(top = Space.l), trailing = if (day.total > 0) TimeDates.duration(day.total) else null)
            }
            items(day.entries.reversed(), key = { "e:" + it.device + it.id }) { e ->
                SwipeRow(
                    start = SwipeAction("Edit", Icons.Rounded.Edit) { editing = e },
                    end = SwipeAction("Delete", Icons.Rounded.Delete) {
                        scope.launch {
                            val gone = app.tracker.removeNow(e.date, e.id) ?: return@launch
                            say.show("Deleted ${e.shown}", "Undo") { app.tracker.restore(e.date, gone) }
                        }
                    },
                ) {
                    EntryLine(e, s.rows, s.ideas["${e.date}|${e.id}"], onClick = { editing = e },
                        onIdea = { app.tracker.takeIdea(e.date, e.id) }, onDropIdea = { app.tracker.dropIdea(e.date, e.id) })
                }
            }
        }
        if (s.waiting > 0) item("waiting") {
            Text(
                "${s.waiting} waiting for their daily note. They move in by themselves when it exists.",
                Modifier.padding(top = Space.l), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    pick?.let { p ->
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        SmoothSheet(onDismissRequest = { pick = null }, sheetState = sheet) {
            PathPicker(
                known = s.known, recents = s.recents, rows = s.rows,
                title = when (p) { is PickFor.Fill -> "${TimeDates.hhmm(p.gap.start)}–${TimeDates.hhmm(p.gap.end)}"; else -> if (s.running != null) "Switch" else "Start" },
                today = day?.rolled.orEmpty(),
                running = s.running?.shown,
                onPick = { path, ago ->
                    when (p) {
                        is PickFor.Fill -> day?.let { app.tracker.add(it.date, path, p.gap.start, p.gap.end) }
                        else -> app.tracker.start(path, ago)
                    }
                    pick = null
                },
            )
        }
    }
    editing?.let { e -> EntrySheet(e, day, say, onClose = { editing = null }) }
    if (noting) s.running?.let { r ->
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        SmoothSheet(onDismissRequest = { noting = false }, sheetState = sheet) {
            TextStep("Note", placeholder = "What are you doing?", saveLabel = "Add", onBack = { noting = false }, onSave = { t ->
                if (t.isNotBlank()) app.tracker.note(r.date, r.id, t.trim())
                noting = false
            })
        }
    }
}

private fun Modifier.clip24() = this.clip(RoundedCornerShape(16.dp))

/** The running card: path, ticking time, Stop and Switch. Nothing runs: one line and Start. */
@Composable
private fun RunningCard(run: DayEntry?, startMs: Long, onStop: () -> Unit, onSwitch: () -> Unit, onNote: () -> Unit, onOpen: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val rows = app.tracker.state.collectAsState().value.rows
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Column(Modifier.padding(Space.xl)) {
            if (run == null) {
                Text("Nothing running", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(Space.l))
                PillButton("Start", onSwitch)
            } else {
                // Ticks once a second, only while this card is on screen.
                val now by produceState(System.currentTimeMillis(), startMs) { while (true) { value = System.currentTimeMillis(); delay(1000L - value % 1000L) } }
                Row(Modifier.clickable(onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
                    PathDot(pathColour(run.shown, rows), size = 12)
                    Spacer(Modifier.width(Space.m))
                    PathText(run.shown, Modifier.weight(1f))
                }
                Text(
                    TimeDates.clock(now - startMs),
                    style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Light, fontSize = 52.sp),
                    modifier = Modifier.padding(vertical = Space.s),
                )
                Text(
                    listOfNotNull("Since ${TimeDates.hhmm(run.start)}", run.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                )
                Spacer(Modifier.height(Space.l))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    PillButton("Stop", onStop, Modifier.weight(1f))
                    PillButton("Switch", onSwitch, Modifier.weight(1f), tone = PillTone.Quiet)
                    PillButton("Note", onNote, Modifier.weight(1f), tone = PillTone.Quiet)
                }
            }
        }
    }
}

/** "Not saved to Obsidian yet · Link vault": small and quiet, the action one tap. */
@Composable
private fun NotInVault(text: String, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = Space.l), verticalAlignment = Alignment.CenterVertically) {
        Text("$text · ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            action,
            Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 4.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** Recent paths as chips: one tap switches. */
@Composable
private fun Recents(recents: List<String>, rows: Map<String, app.obsi.core.time.PathRow>, running: String?, onStart: (String) -> Unit, onMore: () -> Unit) {
    if (recents.isEmpty()) return
    FlowRow(Modifier.fillMaxWidth().padding(top = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        recents.filter { running == null || TimePaths.keyOf(it) != TimePaths.keyOf(running) }.take(8).forEach { p ->
            Surface(onClick = { onStart(p) }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PathDot(pathColour(p, rows), size = 8)
                    Spacer(Modifier.width(8.dp))
                    Text(TimePaths.leafOf(p).ifEmpty { p }, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Surface(onClick = onMore, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) { Icon(Icons.Rounded.Add, "More paths") }
        }
    }
}

/** The day from 00:00 to 24:00: entries in their colours, gaps dashed. */
@Composable
private fun DayBar(day: Day, rows: Map<String, app.obsi.core.time.PathRow>) {
    val colours = day.entries.associate { it.id to pathColour(it.shown, rows) }
    val dash = MaterialTheme.colorScheme.outlineVariant
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(Modifier.padding(top = Space.l)) {
        Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val w = size.width
            val h = size.height
            drawRoundRect(track, size = size, cornerRadius = CornerRadius(h / 2))
            fun x(min: Int) = w * min.coerceIn(0, TimeDates.DAY) / TimeDates.DAY
            for (e in day.entries) {
                val a = x(e.start)
                val b = x(e.until)
                if (b > a) drawRect(colours[e.id] ?: dash, Offset(a, 0f), Size(b - a, h))
            }
            for (g in day.gaps) {
                val a = x(g.start)
                val b = x(g.end)
                if (b - a > 2f) drawRect(dash, Offset(a, 1f), Size(b - a, h - 2f), style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            listOf("0", "6", "12", "18", "24").forEachIndexed { i, t ->
                Text(t, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (i < 4) Spacer(Modifier.weight(1f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
            Text("${TimeDates.duration(day.total)} tracked", style = MaterialTheme.typography.bodyMedium)
            if (day.rated > 0) Text("${TimeDates.duration(day.good)} good", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** One entry: time, path, rating, note, and the faint path chip when the background has an idea. */
@Composable
fun EntryLine(e: DayEntry, rows: Map<String, app.obsi.core.time.PathRow>, idea: String?, onClick: () -> Unit, onIdea: () -> Unit = {}, onDropIdea: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = Space.xs),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.width(64.dp)) {
            Text(TimeDates.hhmm(e.start), style = MaterialTheme.typography.bodyMedium)
            Text(if (e.running) "now" else TimeDates.duration(e.min), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PathDot(pathColour(e.shown, rows), Modifier.padding(top = 6.dp, end = Space.m))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PathText(e.shown, Modifier.weight(1f, fill = false))
                faceName(e.rating)?.let { Spacer(Modifier.width(8.dp)); Tag(it) }
            }
            if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
            if (idea != null) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tag("Move to $idea?", onClick = onIdea)
                Tag("No", onClick = onDropIdea)
            }
        }
    }
}

/** A small "more" menu for the top of a screen. */
@Composable
fun MoreMenu(items: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, "More") }
        DropdownMenu(open, { open = false }) { items.forEach { (label, act) -> DropdownMenuItem(text = { Text(label) }, onClick = { open = false; act() }) } }
    }
}
