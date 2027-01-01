package app.obsitime.ui

import app.obsi.core.time.PathRow
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Box
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.Gap
import app.obsi.core.time.GapGuess
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.EmptyState
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PathDot
import app.obsi.core.ui.RoundIconButton
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SheetPages
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.Tabular
import app.obsi.core.ui.ValueRing
import app.obsi.core.ui.pageSlide
import app.obsi.core.ui.pathColour
import app.obsi.core.ui.rememberSheetOrigin
import app.obsi.core.ui.sheetOrigin
import app.obsitime.ObsiTimeApp
import app.obsitime.data.CalFill
import app.obsitime.data.DateSpan
import app.obsitime.data.DayStrip
import app.obsitime.data.Goals
import app.obsitime.data.Overlaps
import app.obsitime.data.ReviewMath
import app.obsitime.data.Seg

/** A day from the tracker's memory (read off the main thread when it is not there yet); today comes from the state so it stays live. */
@Composable
fun rememberDay(date: String): Day? {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val today = s.today
    val other = rememberDays(date, date)?.firstOrNull()
    return if (today != null && today.date == date) today else other
}

/** The three weeks before [date], for the plain gap guesses. From memory, so a gap shows its guess at once. */
@Composable
fun rememberPast(date: String): List<Day> = rememberDays(TimeDates.addDays(date, -21), TimeDates.addDays(date, -1)).orEmpty()

/**
 * The day view (brief "The reference"): one day full screen, the strip large with segments you can tap, then the
 * day in order with its gaps (tap one to fill it), and where the day went. Step days with the arrows or a swipe;
 * the day slides in from the side it comes from.
 */
@Composable
fun DayView(
    startDate: String,
    say: Say,
    onBack: () -> Unit,
    onEntry: (DayEntry) -> Unit,
    onEntryHold: (DayEntry) -> Unit,
    onAdd: (EntryDraft) -> Unit,
) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val today = s.today?.date ?: todayYmd()
    var date by rememberSaveable { mutableStateOf(startDate) }
    var fill by remember { mutableStateOf<Pair<String, Seg>?>(null) }
    // Save and share a day (its report, CSV, calendar): hold the day's name, or the row at the end of the day.
    var exporting by remember { mutableStateOf<String?>(null) }
    val exportOrigin = rememberSheetOrigin()
    val density = LocalDensity.current
    val swipe = remember { mutableFloatStateOf(0f) }
    fun step(by: Int) { val next = TimeDates.addDays(date, by); if (next <= today) date = next }
    val tick = rememberTickState(30_000L)
    val nowMs = tick.value
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    androidx.activity.compose.BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
            Spacer(Modifier.width(Space.m))
            Text(dayTitle(date, today), Modifier.weight(1f).pointerInput(date) { detectTapGestures(onLongPress = { exporting = date }) }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            RoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Day before", { step(-1) })
            Spacer(Modifier.width(Space.s))
            // The slot stays on today, so the day-before arrow never jumps sideways.
            Box(Modifier.alpha(if (date < today) 1f else 0.3f)) { RoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next day", { step(1) }) }
        }
        AnimatedContent(
            date,
            transitionSpec = { pageSlide(deeper = targetState > initialState) },
            modifier = Modifier.fillMaxSize().pointerInput(date) {
                detectHorizontalDragGestures(
                    onDragStart = { swipe.floatValue = 0f },
                    onDragEnd = {
                        val line = with(density) { 96.dp.toPx() }
                        if (swipe.floatValue > line) step(-1) else if (swipe.floatValue < -line) step(1)
                    },
                ) { _, dx -> swipe.floatValue += dx }
            },
            label = "day",
        ) { d ->
            val day = rememberDay(d)
            val past = rememberPast(d)
            val isToday = d == today
            val nowMin = if (isToday) minuteNow(nowMs) else null
            // Two phones tracking at once leave the same minutes in two entries: shown here, only when there are some.
            val overlaps = remember(day) { day?.let { Overlaps.find(it) }.orEmpty() }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, bottom = 120.dp)) {
                if (day == null) return@LazyColumn
                val segs = DayStrip.segments(day, nowMin, gaps = true)
                val total = if (isToday) liveTotal(day, nowMs, s.runningStartMs) else day.total
                if (day.entries.isEmpty() && day.spill.isEmpty()) {
                    item("empty") {
                        EmptyState(
                            Icons.Rounded.Today, "Nothing tracked", "Add what you did, and it shows here. Swipe sideways for the days around it.",
                            action = "Add past entry", onAction = { onAdd(EntryDraft(d, "", 9 * 60, 10 * 60)) },
                        )
                    }
                    return@LazyColumn
                }
                item("total") {
                    Column(Modifier.padding(vertical = Space.s)) {
                        Text(TimeDates.duration(total), style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = Tabular))
                        if (day.untracked >= 5) Text("${TimeDates.duration(day.untracked)} untracked", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item("strip") {
                    Column(Modifier.padding(vertical = Space.s)) {
                        DayStripBar(day, s.rows, nowMin = nowMin, height = 48.dp, gaps = true, onTap = { seg ->
                            val e = seg.entry
                            if (e != null) onEntry(e) else fill = d to seg
                        }, onBoundary = { l, r, m ->
                            scope.launch {
                                app.tracker.moveBoundary(d, l, r, m)
                                say.show("${TimePaths.leafOf(r.shown).ifEmpty { r.shown }} now starts ${TimeDates.hhmm(m)}", "Undo") {
                                    scope.launch { app.tracker.moveBoundary(d, l, r, l.until) }
                                }
                            }
                        })
                        Row(Modifier.fillMaxWidth().padding(top = Space.xs)) {
                            listOf("00", "06", "12", "18", "24").forEachIndexed { i, t ->
                                Text(t, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (i < 4) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (overlaps.isNotEmpty()) item("overlaps") { OverlapRows(overlaps, say, Modifier.padding(top = Space.s)) }
                item("list") {
                    GroupCard(Modifier.padding(top = Space.s)) {
                        segs.filter { it.entry != null || it.minutes >= 5 }.forEach { seg ->
                            val e = seg.entry
                            if (e != null) EntryRow(
                                e, s.rows, live = if (e.running) ({ liveDuration(tick.value - s.runningStartMs) }) else null, picked = null,
                                onClick = { onEntry(e) }, onHold = { onEntryHold(e) },
                            ) else {
                                val guess = (if (isToday) s.guesses[seg.start] else null)?.path
                                    ?: remember(d, seg.start, seg.end, past) { runCatching { GapGuess.guess(d, Gap(seg.start, seg.end), past)?.path }.getOrNull() }
                                GapRow(seg, guess, onFill = { fill = d to seg }, onGuess = guess?.let { g ->
                                    { fillGap(app, say, d, g, seg) }
                                })
                            }
                        }
                    }
                }
                val where = ReviewMath.where(listOf(day), "")
                if (where.isNotEmpty()) item("where") {
                    Column(Modifier.padding(top = Space.m)) {
                        GroupLabel("Where it went")
                        GroupCard {
                            val sum = where.sumOf { it.minutes }.coerceAtLeast(1)
                            where.forEach { p -> PathShareRow(p.path, p.minutes, sum, listOf(day), s.rows) }
                        }
                    }
                }
                item("share") {
                    GroupCard(Modifier.padding(top = Space.m).sheetOrigin(exportOrigin)) {
                        ListRow("Save and share this day", subtitle = "Report, spreadsheet, calendar", icon = Icons.Rounded.Share, onClick = { exporting = d })
                    }
                }
            }
        }
    }

    exporting?.let { d ->
        TimeExportSheet(DateSpan(d, d), dayTitle(d, today), onDismiss = { exporting = null }, origin = exportOrigin)
    }
    fill?.let { (d, seg) ->
        FillSheet(d, seg, rememberGuess(d, seg), say, onClose = { fill = null }, onDetails = { draft -> fill = null; onAdd(draft) })
    }
}

/** Fills a gap with [path], with Undo (the new entry goes again). */
fun fillGap(app: ObsiTimeApp, say: Say, date: String, path: String, seg: Seg) {
    // The tracker's own scope: the sheet that asked may already be gone when the write ends.
    val scope = app.tracker.scope
    scope.launch(kotlinx.coroutines.Dispatchers.Main) {
        runCatching { app.tracker.addNow(date, path, seg.start, seg.end) }
            .onSuccess { id -> say.show("Filled with ${TimePaths.leafOf(path).ifEmpty { path }}", "Undo") { scope.launch { runCatching { app.tracker.removeNow(date, id) } } } }
            .onFailure { say.show("Could not fill it") }
    }
}

/** The plain guess for a gap (no AI): the path you usually have at that time on that weekday. */
@Composable
private fun rememberGuess(date: String, seg: Seg): String? {
    val past = rememberPast(date)
    return remember(date, seg, past) { runCatching { GapGuess.guess(date, Gap(seg.start, seg.end), past)?.path }.getOrNull() }
}

/**
 * A path's row in "Where it went": its name, a bar for its share, the time at the right, and its goal as a ring
 * when it has one (the ring fills toward the goal; a passed limit shows in the error colour).
 */
@Composable
fun PathShareRow(path: String, minutes: Int, of: Int, days: List<Day>, rows: Map<String, PathRow>, onClick: (() -> Unit)? = null, onColour: (() -> Unit)? = null, change: String? = null, onGoal: (() -> Unit)? = null, valueText: String? = null) {
    val goal = rows[TimePaths.keyOf(path)]?.goal?.let(Goals::parse)
    val prog = goal?.let { Goals.progress(it, path, days) }
    // A hold opens the path's few actions (colour, goal) in a menu that grows from the row, as Android's own
    // lists do; the row itself shows the colour in its share bar and has no extra buttons.
    val hasMenu = onColour != null || onGoal != null
    var menu by remember { mutableStateOf(false) }
    Box(
        if (!hasMenu) Modifier else Modifier.combinedClickable(
            onClickLabel = if (onClick != null) "Open" else null,
            onLongClickLabel = "Colour and goal",
            onClick = { onClick?.invoke() },
            // combinedClickable ticks on a hold by itself.
            onLongClick = { menu = true },
        ),
    ) {
        ListRow(
            TimePaths.leafOf(path).ifEmpty { path },
            // What share of the time it was, so a row with no goal still says something.
            // and against the range before when it moved ("+2h vs last week").
            subtitle = listOfNotNull(goal?.words, "${ReviewMath.percent(minutes, of)}% of the time".takeIf { of > 0 && minutes < of }, change).joinToString(" · ").ifEmpty { null },
            // Review hands its own value when it rounds or shows money ("$340 · 8h 30m").
            value = valueText ?: TimeDates.duration(minutes),
            onClick = if (hasMenu) null else onClick,
            trailing = {
                ShareBar(minutes.toFloat() / of.coerceAtLeast(1), pathColour(path, rows), Modifier.width(48.dp).padding(start = Space.m))
                if (goal != null && prog != null) {
                    val (done, target) = prog
                    val over = Goals.over(goal, done, target)
                    ValueRing(
                        goalRingText(done, target, over), Goals.fill(done, target),
                        Modifier.padding(start = Space.m, end = Space.s),
                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        label = "${TimeDates.duration(done)} of ${TimeDates.duration(target)}" + if (over) ", over the limit" else "",
                    )
                }
            },
        )
        androidx.compose.material3.DropdownMenu(menu, { menu = false }, offset = androidx.compose.ui.unit.DpOffset(Space.l, 0.dp)) {
            if (onColour != null) androidx.compose.material3.DropdownMenuItem(
                text = { Text("Change colour") },
                leadingIcon = { app.obsi.core.ui.PathDot(pathColour(path, rows), size = 14) },
                onClick = { menu = false; onColour() },
            )
            if (onGoal != null) androidx.compose.material3.DropdownMenuItem(
                text = { Text(if (rows[TimePaths.keyOf(path)]?.goal?.isNotBlank() == true) "Change goal" else "Set a goal") },
                leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Flag, null) },
                onClick = { menu = false; onGoal() },
            )
        }
    }
}

/**
 * The number in a goal's ring: the percent done, a tick once it is reached ("99" read as nearly there when it was
 * twice the goal), or "!" over a limit.
 */
internal fun goalRingText(done: Int, target: Int, over: Boolean): String = when {
    over -> "!"
    target > 0 && done >= target -> "✓"
    else -> "${ReviewMath.percent(done, target).coerceAtMost(99)}"
}

/**
 * Filling a gap (brief "Day timeline"): "What were you doing?", the usual path at that time first, then recents,
 * one tap fills the whole gap. Something else opens the picker; With details opens the full entry sheet.
 */
@Composable
fun FillSheet(date: String, seg: Seg, guess: String?, say: Say, onClose: () -> Unit, onDetails: (EntryDraft) -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var step by remember { mutableStateOf<String?>(null) }
    var calPick by remember { mutableStateOf<CalFill?>(null) }
    fun fillWith(p: String) {
        onClose()
        fillGap(app, say, date, TimePaths.cleanPath(p), seg)
    }
    // A calendar event's part of the gap, with its path; the path is remembered for that title.
    fun fillEvent(f: CalFill, p: String) {
        rememberCalendarPath(app, f.title, p)
        onClose()
        fillGap(app, say, date, TimePaths.cleanPath(p), seg.copy(start = f.start, end = f.end, entry = null))
    }
    val picks = (listOfNotNull(guess) + s.recents).distinctBy { TimePaths.keyOf(it) }.take(5)
    SmoothSheet(onDismissRequest = onClose, sheetState = sheet) {
        SheetPages(step, onBack = { step = null }) { page ->
            if (page == "cal") TimePathPicker(
                known = s.known, recents = s.recents, rows = s.rows, title = calPick?.title ?: "Event",
                onBack = { step = null }, onPick = { p, _ -> calPick?.let { fillEvent(it, p) } ?: fillWith(p) },
            ) else if (page == "pick") TimePathPicker(
                known = s.known, recents = s.recents, rows = s.rows, title = "${TimeDates.hhmm(seg.start)}–${TimeDates.hhmm(seg.end)}",
                onBack = { step = null }, onPick = { p, _ -> fillWith(p) },
            ) else Column(Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                SheetHeader("What were you doing?", subtitle = "${TimeDates.hhmm(seg.start)}–${TimeDates.hhmm(seg.end)} · ${TimeDates.duration(seg.minutes)}")
                GroupCard {
                    picks.forEach { p ->
                        ListRow(
                            TimePaths.leafOf(p).ifEmpty { p },
                            subtitle = if (guess != null && TimePaths.keyOf(p) == TimePaths.keyOf(guess)) "Usually at this time" else TimePaths.parentOf(p).ifEmpty { null },
                            onClick = { fillWith(p) },
                            trailing = { PathDot(pathColour(p, s.rows), Modifier.padding(end = Space.s), size = 12) },
                        )
                    }
                    ListRow("Something else", icon = Icons.Rounded.Search, onClick = { step = "pick" })
                    ListRow("With details", subtitle = "Rating, tags, note", icon = Icons.Rounded.Edit, onClick = { onDetails(EntryDraft(date, guess.orEmpty(), seg.start, seg.end)) })
                    CalendarGapRows(date, seg, onFill = { f -> f.path?.let { fillEvent(f, it) } }, onPick = { f -> calPick = f; step = "cal" })
                }
            }
        }
    }
}
