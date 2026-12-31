package app.obsitime.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.BackRow
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.LocalSheetOrigin
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.Radius
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SheetOrigin
import app.obsi.core.ui.Space
import app.obsi.core.ui.Tabular
import app.obsi.core.ui.pathColour
import app.obsi.core.ui.selectedFill
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DayNote
import app.obsitime.data.Plan
import app.obsitime.system.Haptics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Asks for the plan and Rate the day from anywhere (Today's card, a notification, a key, Rate's "plan tomorrow"):
 * App opens the page or the sheet and clears the ask.
 */
object PlanNav {
    /** Open the Plan page on today (0) or tomorrow (1). */
    val askPlan = MutableStateFlow<Int?>(null)
    fun plan(tomorrow: Boolean = false) { askPlan.value = if (tomorrow) 1 else 0 }

    /** The day the Plan page shows: 0 today, 1 tomorrow. */
    val day = MutableStateFlow(0)

    /** Open Rate the day for this date. */
    val askRate = MutableStateFlow<String?>(null)
    fun rate(date: String) { askRate.value = date }
}

private const val STEP = 30
private val SlotHeight = 44.dp
private val HourGutter = 56.dp
private val LENGTHS = listOf(30, 60, 90, 120, 150, 180, 240)

/** "09:00 – 10:30". */
private fun span(p: Plan.Item) = "${TimeDates.hhmm(p.start)} – ${TimeDates.hhmm(p.end)}"

private fun leaf(path: String) = TimePaths.leafOf(path).ifEmpty { path }

/** [old] taken out and [new] put in its place (what it covers is cut back), keeping its tick. */
private fun replaced(plan: List<Plan.Item>, old: Plan.Item, new: Plan.Item): List<Plan.Item> {
    val added = Plan.add(plan - old, new.path, new.start, new.end - new.start, new.critical)
    return if (!new.done) added else Plan.join(added.map { if (it.start == new.start && TimePaths.keyOf(it.path) == TimePaths.keyOf(new.path)) it.copy(done = true) else it })
}

/**
 * Plan today (or tomorrow), the phone's twin of Hours' Plan today. The day in half hours with the now line; tap a
 * free half hour (or Add a block) to plan a path there, tap a block to tick it, mark it critical, move it, change
 * its length or path, or take it out. Every change goes into the daily note at once, with Undo. "Same as
 * yesterday" and "Fill with my usual day" fill only the free time from now on.
 *
 * Keys (Hours' keys where it has them): Tab and the arrows move between half hours and blocks, J and K jump from
 * block to block, Enter opens one, Space ticks it, X marks it critical, + and - change its length, D takes it out,
 * N adds a block, T flips today and tomorrow, R rates the day, Ctrl + Z undoes the last change, Esc goes back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlanScreen(say: Say, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val offset by PlanNav.day.collectAsState()
    val today = s.today?.date ?: todayYmd()
    val date = TimeDates.addDays(today, offset)
    val isToday = offset == 0
    val tick = rememberTickState(60_000L)
    val nowMin = if (isToday) minuteNow(tick.value) else -1
    val tracker = app.tracker
    val view = androidx.compose.ui.platform.LocalView.current

    var plan by remember(date) { mutableStateOf<List<Plan.Item>?>(null) }
    var yesterday by remember(date) { mutableStateOf<List<Plan.Item>>(emptyList()) }
    var rating by remember(date) { mutableStateOf<DayNote.Rating?>(null) }
    // Today follows the tracker (the desktop may change it); tomorrow is read when it opens and after each change.
    LaunchedEffect(date, if (isToday) s.plan else null, if (isToday) s.rating else null) {
        plan = runCatching { tracker.readPlan(date) }.getOrDefault(emptyList())
        rating = if (isToday) s.rating else null
    }
    LaunchedEffect(date) { yesterday = runCatching { tracker.readPlan(TimeDates.addDays(date, -1)) }.getOrDefault(emptyList()) }
    val history = remember(date) { ArrayList<List<Plan.Item>>() }

    fun write(next: List<Plan.Item>) {
        tracker.scope.launch {
            runCatching { tracker.savePlan(date, next) }.onFailure { e ->
                say.show(e.message?.takeIf { it.length < 120 } ?: "Plan not saved")
                plan = runCatching { tracker.readPlan(date) }.getOrNull()
            }
        }
    }
    fun undo() {
        val last = history.removeLastOrNull() ?: run { say.show("Nothing to undo"); return }
        plan = last
        write(last)
    }
    /** Saves [next] at once, with Undo on the notice that says [said]. */
    fun change(next: List<Plan.Item>, said: String) {
        val before = plan ?: return
        if (next == before) return
        history += before
        plan = next
        write(next)
        say.show(said, "Undo") { if (history.lastOrNull() == before) undo() else { plan = before; write(before) } }
    }

    // The pickers and the block's sheet.
    var pickAt by remember { mutableStateOf<Int?>(null) }
    var repath by remember { mutableStateOf<Plan.Item?>(null) }
    var open by remember { mutableStateOf<Plan.Item?>(null) }
    val bounds = remember { mutableStateMapOf<Int, Rect>() }
    val origin = remember { SheetOrigin() }
    fun openBlock(p: Plan.Item) { origin.bounds = bounds[p.start]; open = p }

    val cur = plan.orEmpty()
    val from = if (nowMin < 0) 0 else (nowMin / STEP) * STEP
    val yFree = remember(cur, yesterday, from) { Plan.placeFree(cur, yesterday.map { it.copy(done = false) }, from).size - cur.size }
    val usual = remember(date, s.rows, s.today) {
        runCatching {
            val slots = tracker.usualSlots(date).sortedBy { it.minute }
            Plan.usualBlocks(slots.map { it.path to it.minute }, { p -> tracker.usualFor(p)?.median ?: 60 }, STEP)
        }.getOrDefault(emptyList())
    }
    val uFree = remember(cur, usual, from) { Plan.placeFree(cur, usual, from).size - cur.size }
    val dayName = if (isToday) "yesterday" else "today"
    val score = Plan.score(cur, if (isToday) s.today else null)

    fun addAt(m: Int) { pickAt = m }
    fun addNext() = addAt(Plan.nextFree(cur, if (isToday) nowMin else 7 * 60, STEP))

    val focus = remember { FocusRequester() }
    // The half hour or block the keyboard is on, and a way to put the keyboard on any block.
    var cursor by remember(date) { mutableStateOf<Int?>(null) }
    val blockFocus = remember(date) { HashMap<Int, FocusRequester>() }
    fun focusBlock(p: Plan.Item?) { p?.let { runCatching { blockFocus[it.start]?.requestFocus() } } }
    val onBlock = cur.firstOrNull { it.start == cursor }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || open != null || pickAt != null || repath != null) return@onPreviewKeyEvent false
                when {
                    e.isCtrlPressed && e.key == Key.Z -> { undo(); true }
                    e.isCtrlPressed -> false
                    e.key == Key.N -> { addNext(); true }
                    e.key == Key.T -> { PlanNav.day.value = if (isToday) 1 else 0; true }
                    e.key == Key.R && isToday -> { PlanNav.rate(today); true }
                    e.key == Key.Escape -> { onBack(); true }
                    // The day's keys, as in Hours' Plan today: J and K walk the blocks, Space ticks one, X marks it
                    // critical, + and - change its length by half an hour, D or Delete takes it out.
                    e.key == Key.J -> { focusBlock(cur.firstOrNull { it.start > (cursor ?: -1) } ?: cur.firstOrNull()); true }
                    e.key == Key.K -> { focusBlock(cur.lastOrNull { it.start < (cursor ?: TimeDates.DAY) } ?: cur.lastOrNull()); true }
                    onBlock == null -> false
                    e.key == Key.Spacebar -> { change(cur.map { if (it == onBlock) it.copy(done = !it.done) else it }, if (onBlock.done) "Not done" else "Done: ${leaf(onBlock.path)}"); true }
                    e.key == Key.X -> { change(cur.map { if (it == onBlock) it.copy(critical = !it.critical) else it }, if (onBlock.critical) "Not critical" else "Critical: ${leaf(onBlock.path)}"); true }
                    e.key == Key.Equals || e.key == Key.Plus || e.key == Key.NumPadAdd -> {
                        change(replaced(cur, onBlock, onBlock.copy(end = minOf(TimeDates.DAY, onBlock.end + STEP))), "${leaf(onBlock.path)} for ${TimeDates.duration(onBlock.end + STEP - onBlock.start)}"); true
                    }
                    e.key == Key.Minus || e.key == Key.NumPadSubtract -> {
                        if (onBlock.end - onBlock.start > STEP) change(replaced(cur, onBlock, onBlock.copy(end = onBlock.end - STEP)), "${leaf(onBlock.path)} for ${TimeDates.duration(onBlock.end - STEP - onBlock.start)}"); true
                    }
                    e.key == Key.D || e.key == Key.Delete -> { change(cur - onBlock, "Took out ${leaf(onBlock.path)}"); true }
                    else -> false
                }
            }
            .focusRequester(focus).focusable(),
    ) {
        BackRow(
            if (isToday) "Plan today" else "Plan tomorrow", onBack,
            subtitle = when {
                score.planned == 0 -> "Nothing planned yet"
                isToday && score.done > 0 -> "${TimeDates.duration(score.planned)} planned · ${score.percent}% kept"
                score.critical > 0 -> "${TimeDates.duration(score.planned)} planned · ${TimeDates.duration(score.critical)} critical"
                else -> "${TimeDates.duration(score.planned)} planned"
            },
        )
        DayChoice(isToday) { PlanNav.day.value = if (it) 0 else 1 }
        Box(Modifier.weight(1f)) {
            val scroll = rememberScrollState()
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = Space.gutter).navigationBarsPadding().padding(bottom = 112.dp)) {
                if (yFree > 0 || uFree > 0) GroupCard(Modifier.padding(top = Space.s)) {
                    if (yFree > 0) ListRow("Same as $dayName", icon = Icons.Rounded.ContentCopy, value = blocks(yFree), onClick = {
                        change(Plan.placeFree(cur, yesterday.map { it.copy(done = false) }, from), "${blocks(yFree)} from $dayName")
                    })
                    if (uFree > 0) ListRow("Fill with my usual day", icon = Icons.Rounded.Repeat, value = blocks(uFree), onClick = {
                        change(Plan.placeFree(cur, usual, from), "${blocks(uFree)} from your usual day")
                    })
                }
                if (plan != null) Timeline(
                    plan = cur, day = if (isToday) s.today else null, nowMin = nowMin, rows = s.rows,
                    onSlot = ::addAt, onBlock = ::openBlock,
                    onFocus = { m, on -> if (on) cursor = m else if (cursor == m) cursor = null }, focusOf = { m -> blockFocus.getOrPut(m) { FocusRequester() } },
                    scroll = scroll,
                    onBounds = { p, r -> bounds[p.start] = r },
                )
                // With a keyboard plugged in, the page's keys, so none has to be guessed.
                if (androidx.compose.ui.platform.LocalConfiguration.current.keyboard == android.content.res.Configuration.KEYBOARD_QWERTY) Text(
                    "N add · J K next and back · Enter open · Space done · X critical · + - length · D take out · T today or tomorrow · Ctrl+Z undo",
                    Modifier.padding(top = Space.m, start = Space.xs, end = Space.xs),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // As on the time log and in Hours: from the rate time on, or once rated.
                if (isToday && (rating != null || nowMin >= s.rateAt)) GroupCard(Modifier.padding(top = Space.m)) {
                    val r = rating
                    ListRow(
                        if (r == null) "Rate the day" else "Day rated", icon = Icons.Rounded.Star,
                        value = r?.let { ratingWords(it.rating, s.shared.rating) },
                        onClick = { PlanNav.rate(today) },
                    )
                }
            }
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        PillButton("Add a block", { addNext() }, Modifier.navigationBarsPadding().padding(horizontal = Space.gutter, vertical = Space.m))
    }

    pickAt?.let { m ->
        PathPickerSheet(
            title = "Plan ${TimeDates.hhmm(m)}",
            known = s.known,
            recents = remember(s.recents, usual, m) {
                // What you usually do from about then first, then the recents.
                (usual.filter { it.start >= m - 60 }.map { it.path } + s.next + s.recents).distinctBy { TimePaths.keyOf(it) }
            },
            rows = s.rows,
            onDismiss = { pickAt = null },
            onPick = { path, _ ->
                pickAt = null
                val clean = TimePaths.cleanPath(path)
                if (clean.isEmpty()) return@PathPickerSheet
                val next = Plan.add(cur, clean, m, STEP, false)
                change(next, "Planned ${leaf(clean)} at ${TimeDates.hhmm(m)}")
                Haptics.start(view)
                // Straight on to its length and the rest, from the block just made.
                next.firstOrNull { it.start <= m && m < it.end && TimePaths.keyOf(it.path) == TimePaths.keyOf(clean) }?.let { open = it }
            },
        )
    }
    repath?.let { p ->
        PathPickerSheet(
            title = "Change ${leaf(p.path)}",
            known = s.known, recents = s.recents, rows = s.rows,
            onDismiss = { repath = null },
            onPick = { path, _ ->
                repath = null
                val clean = TimePaths.cleanPath(path)
                if (clean.isNotEmpty()) change(replaced(cur, p, p.copy(path = clean)), "Changed to ${leaf(clean)}")
            },
        )
    }
    open?.let { p0 ->
        // The block as it is now (a change made from the sheet shows in it).
        val p = cur.firstOrNull { it.start == p0.start && it.path == p0.path } ?: p0
        CompositionLocalProvider(LocalSheetOrigin provides origin) {
            BlockSheet(
                p, canStart = isToday,
                onDismiss = { open = null },
                onDone = { change(cur.map { if (it == p) it.copy(done = !p.done) else it }, if (p.done) "Not done" else "Done: ${leaf(p.path)}") },
                onCritical = { change(cur.map { if (it == p) it.copy(critical = !p.critical) else it }, if (p.critical) "Not critical" else "Critical: ${leaf(p.path)}") },
                onStart = {
                    Haptics.start(view)
                    tracker.scope.launch {
                        runCatching { tracker.startWithUndo(p.path) }
                            .onSuccess { u -> if (u != null) say.show("Started ${leaf(p.path)}", "Undo") { tracker.undoStart(u) } }
                            .onFailure { say.show("Could not start it") }
                    }
                },
                onStartAt = { m ->
                    val len = p.end - p.start
                    val start = m.coerceIn(0, TimeDates.DAY - 5)
                    change(replaced(cur, p, p.copy(start = start, end = start + len)), "Moved to ${TimeDates.hhmm(start)}")
                },
                onLength = { len -> change(replaced(cur, p, p.copy(end = p.start + len)), "${leaf(p.path)} for ${TimeDates.duration(len)}") },
                onPath = { repath = p },
                onRemove = { change(cur - p, "Took out ${leaf(p.path)}") },
            )
        }
    }
}

private fun blocks(n: Int) = if (n == 1) "1 block" else "$n blocks"

/** "Good" or "★4", as the rating scale shows it. */
fun ratingWords(r: Int, scale: String): String = if (scale == "faces") faceName(r).orEmpty() else "★$r"

/** Today and Tomorrow as two equal choices, the picked one in the Obsi pick look. */
@Composable
private fun DayChoice(today: Boolean, onPick: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.xs), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        listOf(true to "Today", false to "Tomorrow").forEach { (t, label) ->
            val picked = t == today
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(CircleShape)
                    .background(if (picked) selectedFill() else scheme.surfaceContainerHigh)
                    .clickable(onClickLabel = "Plan ${label.lowercase()}") { onPick(t) }
                    .semantics { contentDescription = if (picked) "$label, picked" else label },
                contentAlignment = Alignment.Center,
            ) { Text(label, style = MaterialTheme.typography.titleSmall, color = if (picked) scheme.primary else scheme.onSurface) }
        }
    }
}

/**
 * The day in half hours: the hours down the left, a free half hour a tap target of its own, the blocks over them
 * in their path's colour, and the now line. Laid out in time order, so Tab and the arrows walk the day.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Timeline(
    plan: List<Plan.Item>,
    day: Day?,
    nowMin: Int,
    rows: Map<String, app.obsi.core.time.PathRow>,
    onSlot: (Int) -> Unit,
    onBlock: (Plan.Item) -> Unit,
    onBounds: (Plan.Item, Rect) -> Unit,
    onFocus: (minute: Int, focused: Boolean) -> Unit,
    focusOf: (Int) -> FocusRequester,
    scroll: androidx.compose.foundation.ScrollState,
) {
    val scheme = MaterialTheme.colorScheme
    val dayEnd = TimeDates.DAY
    val first = listOfNotNull(7 * 60, plan.minOfOrNull { it.start }?.let { it / 60 * 60 }, nowMin.takeIf { it >= 0 }?.let { maxOf(0, it / 60 * 60 - 60) }).min()
    val last = minOf(dayEnd, maxOf(23 * 60 + 30, plan.maxOfOrNull { minOf(it.end, dayEnd) }?.let { (it + 59) / 60 * 60 } ?: 0))
    val slots = (first until last step STEP).toList()
    fun y(m: Int): Dp = SlotHeight * ((m - first) / STEP.toFloat())
    // Where the page opens: an hour before now (or the first block), so what is next is in sight. Scrolled to
    // once, the first time the day is laid out; bringIntoView only nudged it to the nearest edge.
    val anchor = if (nowMin >= 0) maxOf(first, nowMin - 60) else plan.minOfOrNull { it.start } ?: first
    val density = androidx.compose.ui.platform.LocalDensity.current
    var top by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(top != null) { top?.let { scroll.scrollTo((it + with(density) { y(anchor).toPx() }).toInt()) } }
    Box(Modifier.fillMaxWidth().padding(top = Space.m).height(SlotHeight * slots.size)
        .onGloballyPositioned { if (top == null) top = it.positionInParent().y }) {
        for (m in slots) {
            val covered = plan.any { it.start <= m && m < it.end } || plan.any { it.start < m + STEP && it.end > m }
            Row(Modifier.offset(y = y(m)).height(SlotHeight).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(
                    if (m % 60 == 0) TimeDates.hhmm(m) else "",
                    Modifier.width(HourGutter).offset(y = (-8).dp),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = Tabular), color = scheme.onSurfaceVariant,
                )
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(Radius.thumb))
                        .then(if (covered) Modifier else Modifier.onFocusChanged { onFocus(m, it.isFocused) }.clickable(onClickLabel = "Plan ${TimeDates.hhmm(m)}") { onSlot(m) })
                        .semantics { if (!covered) contentDescription = "${TimeDates.hhmm(m)}, free" },
                ) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant.copy(alpha = if (m % 60 == 0) 0.7f else 0.3f)))
                }
            }
            // The blocks that start in this half hour, right after it, so the keyboard meets them in time order.
            for (p in plan.filter { it.start >= m && it.start < m + STEP }) {
                PlanBlock(p, day, nowMin, rows, Modifier.padding(start = HourGutter).offset(y = y(p.start) + 1.dp)
                    .height(SlotHeight * ((minOf(p.end, last) - p.start) / STEP.toFloat()) - 2.dp)
                    .onGloballyPositioned { onBounds(p, it.boundsInWindow()) }
                    .focusRequester(focusOf(p.start)).onFocusChanged { onFocus(p.start, it.isFocused) }) { onBlock(p) }
            }
        }
        if (nowMin in first until last) {
            Row(Modifier.offset(y = y(nowMin) - 4.dp).padding(start = HourGutter - 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(scheme.primary))
                Box(Modifier.weight(1f).height(2.dp).background(scheme.primary))
            }
        }
    }
}

/** One block: its colour down the left, the path and its time, and marks for critical and done. */
@Composable
private fun PlanBlock(p: Plan.Item, day: Day?, nowMin: Int, rows: Map<String, app.obsi.core.time.PathRow>, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // A ring when the keyboard is on it, so J, K and Tab show where they landed.
    var focused by remember { mutableStateOf(false) }
    val colour = pathColour(p.path, rows)
    val len = p.end - p.start
    val kept = minOf(len, Plan.doneMinutes(p, day))
    val past = nowMin >= 0 && p.end <= nowMin
    val time = if (day != null && (past || kept > 0)) "${span(p)} · ${TimeDates.duration(kept)} of ${TimeDates.duration(len)}" else "${span(p)} · ${TimeDates.duration(len)}"
    val said = "${leaf(p.path)}, $time" + (if (p.critical) ", critical" else "") + (if (p.done) ", done" else "")
    Row(
        modifier.onFocusChanged { focused = it.isFocused }.fillMaxWidth().clip(RoundedCornerShape(Radius.thumb))
            .then(if (focused) Modifier.border(2.dp, scheme.primary, RoundedCornerShape(Radius.thumb)) else Modifier)
            .background(colour.copy(alpha = if (past || p.done) 0.12f else 0.22f).compositeOver(scheme.surfaceContainer))
            .clickable(onClickLabel = "Change ${leaf(p.path)}", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = said },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(colour))
        Column(Modifier.weight(1f).padding(horizontal = Space.m, vertical = 2.dp)) {
            if (len <= STEP) {
                Text(
                    "${leaf(p.path)} · ${TimeDates.hhmm(p.start)}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall, color = if (p.done) scheme.onSurfaceVariant else scheme.onSurface,
                )
            } else {
                Text(leaf(p.path), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium), color = if (p.done) scheme.onSurfaceVariant else scheme.onSurface)
                Text(time, maxLines = 1, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = Tabular), color = scheme.onSurfaceVariant)
            }
        }
        if (p.critical) Icon(Icons.Rounded.Flag, null, Modifier.padding(end = Space.s).size(18.dp), tint = scheme.error)
        if (p.done) Icon(Icons.Rounded.Check, null, Modifier.padding(end = Space.m).size(18.dp), tint = scheme.primary)
    }
}

/** A block's sheet: Done, Critical and Start as tiles; its start time, length and path; take it out. */
@Composable
private fun BlockSheet(
    p: Plan.Item,
    canStart: Boolean,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
    onCritical: () -> Unit,
    onStart: () -> Unit,
    onStartAt: (Int) -> Unit,
    onLength: (Int) -> Unit,
    onPath: () -> Unit,
    onRemove: () -> Unit,
) {
    val len = p.end - p.start
    HoldSheet(
        title = leaf(p.path),
        subtitle = "${span(p)} · ${TimeDates.duration(len)}",
        tiles = listOfNotNull(
            HoldTile("Done", Icons.Rounded.Check, on = p.done, run = onDone),
            HoldTile("Critical", Icons.Rounded.Flag, on = p.critical, run = onCritical),
            if (canStart) HoldTile("Start", Icons.Rounded.PlayArrow, run = onStart) else null,
        ),
        rows = listOf(
            HoldRow("Start time", Icons.Rounded.Schedule, value = TimeDates.hhmm(p.start), step = "start"),
            HoldRow("Length", Icons.Rounded.Timelapse, value = TimeDates.duration(len), step = "length"),
            HoldRow("Change path", Icons.Rounded.Edit, run = onPath),
            HoldRow("Take out of the plan", Icons.Rounded.Delete, danger = true, run = onRemove),
        ),
        onDismiss = onDismiss,
        steps = { step, back, close ->
            when (step) {
                "start" -> ClockStep("Start time", p.start, onBack = back, caption = leaf(p.path)) { m, _ -> onStartAt(m); close() }
                "length" -> Column(Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    SheetHeader("Length", subtitle = leaf(p.path), onBack = back)
                    GroupCard {
                        (LENGTHS + len).distinct().sorted().forEach { l ->
                            ListRow(
                                TimeDates.duration(l), value = "until ${TimeDates.hhmm(p.start + l)}",
                                trailing = if (l == len) { { Icon(Icons.Rounded.Check, "Now", tint = MaterialTheme.colorScheme.primary) } } else null,
                                onClick = { onLength(l); close() },
                            )
                        }
                    }
                }
            }
        },
    )
}

/**
 * Today's plan, counts and Rate the day on the time log, in one card: shown only when there is something in it
 * (a plan, a count goal, or the time to rate). The plan row opens the Plan page; +1 counts with one tap.
 */
@Composable
fun TodayPlanCard(say: Say, nowMinute: Int) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    if (!s.vault) return
    val today = s.today?.date ?: todayYmd()
    val rateDue = nowMinute >= s.rateAt || s.rating != null
    if (s.plan.isEmpty() && s.counts.isEmpty() && !rateDue) return
    GroupCard(Modifier.padding(vertical = Space.xs)) {
        if (s.plan.isNotEmpty()) {
            val at = Plan.at(s.plan, nowMinute)
            val sc = Plan.score(s.plan, s.today)
            ListRow(
                "Plan",
                subtitle = when {
                    at == null -> "Done for today"
                    at.second -> "Now ${leaf(at.first.path)} until ${TimeDates.hhmm(at.first.end)}"
                    else -> "Next ${TimeDates.hhmm(at.first.start)} ${leaf(at.first.path)}"
                },
                icon = Icons.Rounded.Schedule,
                value = if (sc.done > 0) "${sc.percent}% kept" else TimeDates.duration(sc.planned),
                onClick = { PlanNav.plan() },
            )
        }
        s.counts.forEach { c ->
            ListRow(
                leaf(c.path), value = "${c.done} of ${c.target}",
                trailing = {
                    RowAction("+1", {
                        app.tracker.scope.launch {
                            runCatching { app.tracker.addCount(c.key, 1) }
                                .onSuccess { say.show("${leaf(c.path)} ${c.done + 1} of ${c.target}", "Undo") { app.tracker.scope.launch { runCatching { app.tracker.addCount(c.key, -1) } } } }
                                .onFailure { say.show(it.message?.takeIf { m -> m.length < 120 } ?: "Not counted") }
                        }
                    })
                },
            )
        }
        if (rateDue) {
            val r = s.rating
            ListRow(
                if (r == null) "Rate the day" else "Day rated", icon = Icons.Rounded.Star,
                value = r?.let { ratingWords(it.rating, s.shared.rating) },
                onClick = { PlanNav.rate(today) },
            )
        }
    }
}
