package app.obsitime.ui

import app.obsitime.data.MinEntry
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.EmptyState
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.MenuChip
import app.obsi.core.ui.MenuChoice
import app.obsi.core.ui.PickItem
import app.obsi.core.ui.QuickPick
import app.obsi.core.ui.RoundIconButton
import app.obsi.core.ui.SearchField
import app.obsi.core.ui.SearchHintRow
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Faces
import app.obsitime.data.LogFilter
import app.obsitime.data.Ranges
import app.obsitime.data.StopResult
import app.obsitime.data.Tags

/**
 * Log (brief "Log"): every day, newest first, grouped with the day's total. Search matches path, tag and note
 * ("#focus", "math", "worksheet"); chips narrow by path, tag, rating and when. Hold an entry to pick many, then
 * change path, add a tag, set a rating or delete them (one Undo).
 *
 * Opened from Review or a total with [initial], it shows exactly those entries, with a back arrow ([onBack]).
 */
@Composable
fun LogScreen(say: Say, initial: LogFilter? = null, onBack: (() -> Unit)? = null) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val today = s.today?.date ?: todayYmd()
    var filter by remember(initial) { mutableStateOf(initial ?: LogFilter()) }
    var query by rememberSaveable(initial) { mutableStateOf(initial?.query.orEmpty()) }
    val f = filter.copy(query = query)

    // With no range, read back in windows as you scroll, like the time log.
    var span by rememberSaveable { mutableIntStateOf(60) }
    val from = f.range?.from ?: TimeDates.addDays(today, -span)
    val to = minOf(f.range?.to ?: today, today)
    // From the tracker's memory: the first frame already has the days, and an edit changes only its own day.
    val days = rememberDays(from, to)
    // A long empty stretch at the far end: there is nothing older to read.
    val exhausted = remember(days, span) {
        // Judged only on the window just read, not on the last one still on screen while it reads.
        f.range == null && span >= 240 && days?.firstOrNull()?.date == from &&
            days.none { it.date < TimeDates.addDays(from, 120) && it.entries.isNotEmpty() }
    }
    val shown = remember(days, f) { f.apply(days.orEmpty().asReversed()) }
    val matched = remember(shown) { shown.sumOf { (_, list) -> list.size } }
    val minutes = remember(shown) { shown.sumOf { (_, list) -> list.sumOf { it.min } } }

    val open = remember { mutableStateMapOf<String, Boolean>() }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var editing by remember { mutableStateOf<EntryDraft?>(null) }
    var choose by remember { mutableStateOf<String?>(null) }
    var stopSheet by remember { mutableStateOf<DayEntry?>(null) }
    var holdRun by remember { mutableStateOf<DayEntry?>(null) }
    val tick = rememberTickState(if (s.running != null) 1000L else 60_000L)
    val nowMs = remember(tick) { { tick.value } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, bottom = 120.dp)) {
            if (onBack != null) item("back") { DataPageTop("Log", onBack) }
            item("search") {
                // Filters hide until a colon is typed: then hints for path:, tag:, is:good, after:, >1h unfold here.
                val hintKeys = remember(days) { LogFilter.hintKeys(days.orEmpty().flatMap { it.entries }) }
                Column {
                    SearchField(query, { query = it }, "Search paths, #tags and notes", Modifier.padding(vertical = Space.s), filterKeys = LogFilter.KEYS)
                    SearchHintRow(query, hintKeys, { query = it })
                }
            }
            item("chips") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    PickChip(f.path?.let { TimePaths.leafOf(it).ifEmpty { it } } ?: "Path", f.path != null, { choose = "path" }) { filter = filter.copy(path = null) }
                    PickChip(f.tag?.let { "#$it" } ?: "Tag", f.tag != null, { choose = "tag" }) { filter = filter.copy(tag = null) }
                    MenuChip(
                        listOf(MenuChoice("any", "Rating"), MenuChoice("${Faces.GOOD}", "Good"), MenuChoice("${Faces.OK}", "OK"), MenuChoice("${Faces.BAD}", "Bad"), MenuChoice("${Faces.UNRATED}", "Not rated")),
                        f.face?.toString() ?: "any", { id -> filter = filter.copy(face = id.toIntOrNull()) },
                    )
                    MenuChip(
                        listOf(MenuChoice("all", "Any time"), MenuChoice("week", "This week"), MenuChoice("month", "This month"), MenuChoice("year", "This year"), MenuChoice("30", "Last 30 days"))
                            + listOfNotNull(f.range?.takeIf { it.kind == "custom" || it.kind == "day" }?.let { MenuChoice("now", it.title) }),
                        rangeChoice(f.range, today),
                        { id ->
                            filter = filter.copy(range = when (id) {
                                "all" -> null
                                "30" -> Ranges.custom(TimeDates.addDays(today, -29), today)
                                "now" -> filter.range
                                else -> Ranges.of(id, today)
                            })
                        },
                    )
                    if (f.hour != null) PickChip("%02d:00".format(f.hour), true, {}) { filter = filter.copy(hour = null) }
                }
            }
            if (!f.isEmpty && matched > 0) item("count") {
                GroupLabel(if (matched == 1) "1 entry" else "$matched entries", Modifier.padding(top = Space.s), trailing = TimeDates.duration(minutes))
            }
            if (days != null && shown.isEmpty()) item("empty") {
                if (f.isEmpty) EmptyState(Icons.Rounded.Timer, "Nothing tracked yet", "Tap Start on the Time log. What you track shows here, newest first.")
                else EmptyState(Icons.Rounded.SearchOff, "Nothing found", "Try other words, or take a chip off.")
            }
            items(shown, key = { it.first.date }) { (d, list) ->
                val isOpen = open[d.date] ?: true
                DayGroup(
                    day = d, entries = list, today = today, open = isOpen, rows = s.rows,
                    nowMs = nowMs, runningStartMs = s.runningStartMs, picked = picked,
                    onToggle = { open[d.date] = !isOpen },
                    onStrip = { filter = filter.copy(range = Ranges.custom(d.date, d.date)) },
                    onEntry = { e -> if (picked.isNotEmpty()) picked = picked.toggle(key(e)) else editing = draftOf(e) },
                    // Hold picks: many entries at once, like the other Obsi apps' lists. The running one has its own menu.
                    onEntryHold = { e -> if (e.running && picked.isEmpty()) holdRun = e else picked = picked.toggle(key(e)) },
                    modifier = Modifier.padding(vertical = Space.xs).animateItem(),
                    total = if (f.isEmpty) null else list.sumOf { it.min },
                )
            }
            if (f.range == null && days != null && !exhausted && span < 3650) item("more") { LaunchedEffect(days) { span += 120 } }
        }
        EntryPickBar(picked, { picked = it }, { shown.flatMap { (_, l) -> l.map(::key) }.toSet() }, say, Modifier.align(Alignment.TopCenter))
    }

    when (choose) {
        "path" -> {
            val all = (s.known + s.rows.values.map { it.path }).flatMap { TimePaths.ancestors(it) }.distinctBy { TimePaths.keyOf(it) }.sortedBy { it.lowercase() }
            QuickPick(
                "Path", all.map { PickItem(it, it, subtitle = "With the paths under it") }, f.path,
                onPick = { filter = filter.copy(path = it.id); choose = null }, onDismiss = { choose = null }, placeholder = "Find a path",
            )
        }
        "tag" -> {
            val all = (s.recentTags + days.orEmpty().flatMap { d -> d.entries.flatMap { Tags.inNote(it.note) } }).distinctBy { it.lowercase() }
            QuickPick(
                "Tag", all.map { PickItem(it, "#$it") }, f.tag,
                onPick = { filter = filter.copy(tag = Tags.clean(it.id)); choose = null }, onDismiss = { choose = null },
                placeholder = "Find a tag", empty = "No tags yet. Add #words to a note.",
            )
        }
    }
    editing?.let { d -> EntrySheet(d, say, onClose = { editing = null }) }
    holdRun?.let { e ->
        EntryHoldSheet(e, say, onDismiss = { holdRun = null }, onEdit = { editing = draftOf(it) }, onStopped = { r ->
            when (r) {
                is StopResult.Ended -> if (app.tracker.asksAfterStop(r.entry)) { app.tracker.markAsked(r.entry.date, r.entry.id); stopSheet = r.entry }
                is StopResult.Short -> say.show(MinEntry.words(r.min), "Keep") { app.tracker.keepShort(r.run, r.minutes) }
                StopResult.NotRunning -> {}
            }
        })
    }
    stopSheet?.let { e -> StopSheet(e, say, onClose = { stopSheet = null }) }
}

/** Which of the range chip's choices [r] is. */
private fun rangeChoice(r: app.obsitime.data.Range?, today: String): String = when {
    r == null -> "all"
    r.kind == "custom" && r.to == today && TimeDates.daysBetween(r.from, today) == 29 -> "30"
    r.kind in listOf("week", "month", "year") && r == Ranges.of(r.kind, today) -> r.kind
    else -> "now"
}

/** A filter chip that opens a picker; when set, it is picked and its × takes it off. */
@Composable
private fun PickChip(label: String, on: Boolean, onOpen: () -> Unit, onClear: () -> Unit) {
    FilterChip(
        selected = on, onClick = if (on) onClear else onOpen,
        label = { Text(label) },
        trailingIcon = if (on) ({ Icon(Icons.Rounded.Close, "Take off $label", Modifier.size(16.dp)) }) else null,
    )
}
