package app.obsitime.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.DatePicker
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Aim
import app.obsi.core.time.Aims
import app.obsi.core.time.Funnel
import app.obsi.core.time.AimStep
import app.obsi.core.time.DailyTask
import app.obsi.core.time.DailyTasks
import app.obsi.core.time.OneThing
import app.obsi.core.time.InTheWay
import app.obsi.core.time.Tried
import app.obsi.core.time.OneThingDone
import app.obsi.core.time.Repeat
import app.obsi.core.time.TaskOp
import app.obsi.core.time.TaskState
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.AddRow
import app.obsi.core.ui.Caption
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.ObsiField
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.SearchField
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SheetOrigin
import app.obsi.core.ui.rememberSheetOrigin
import app.obsi.core.ui.sheetOrigin
import app.obsi.core.ui.SheetPages
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.TextStep
import app.obsi.core.ui.ValueRing
import app.obsi.core.ui.groupGap
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Plan
import app.obsitime.data.Pyramid
import app.obsitime.data.PyramidOffers
import app.obsitime.data.SetupOffer
import app.obsitime.data.OfferDay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

private fun leaf(p: String) = TimePaths.leafOf(p).ifEmpty { p }

private fun short(e: Throwable, fallback: String) = e.message?.takeIf { it.length < 120 } ?: fallback

/** Ticks, skips or unticks a daily task, with Undo on the notice. */
fun tickWithUndo(app: ObsiTimeApp, say: Say, name: String, op: TaskOp) {
    app.tracker.scope.launch {
        runCatching { app.tracker.tickTask(name, op) }
            .onSuccess {
                when (op) {
                    TaskOp.Tick -> say.show("Done: $name", "Undo") { app.tracker.scope.launch { runCatching { app.tracker.tickTask(name, TaskOp.Untick) } } }
                    TaskOp.Skip -> say.show("$name: not today", "Undo") { app.tracker.scope.launch { runCatching { app.tracker.tickTask(name, TaskOp.Untick) } } }
                    TaskOp.Untick -> say.show("$name is open again")
                }
            }
            .onFailure { say.show(short(it, "Not saved")) }
    }
}

/** "Every day", "Weekdays", "Mon, Wed, Fri", "Every 3 days". */
fun repeatWords(r: Repeat): String = when (r) {
    is Repeat.Days -> if (r.n <= 1) "Every day" else "Every ${r.n} days"
    is Repeat.Weekdays -> when (r.days) {
        Repeat.WEEKDAYS -> "Weekdays"
        setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> "Weekends"
        else -> r.days.sorted().joinToString(", ") { DailyTasks.dayName(it).take(3) }
    }
    is Repeat.Other -> r.raw
}

// ------------------------------------------------------------ The circle: a task's one control

/**
 * A daily task's circle: empty when open, filled with a tick when done, a dash when not today. A task that ticks
 * itself after tracked time fills its ring as the time comes ([progress]): the state sits on the control.
 */
@Composable
fun TaskCircle(state: TaskState, progress: Float?, onClick: () -> Unit, label: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val w = 2.dp.toPx()
            val r = size.minDimension / 2 - w / 2
            when (state) {
                TaskState.Done -> drawCircle(scheme.primary, radius = size.minDimension / 2)
                else -> {
                    drawCircle(scheme.outline, radius = r, style = Stroke(w))
                    if (state == TaskState.Open && progress != null && progress > 0f) {
                        drawArc(scheme.primary, -90f, 360f * progress.coerceIn(0f, 1f), false, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                    }
                    if (state == TaskState.Skipped) drawLine(scheme.outline, Offset(size.width * 0.3f, size.height / 2), Offset(size.width * 0.7f, size.height / 2), w, StrokeCap.Round)
                }
            }
        }
        if (state == TaskState.Done) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = scheme.onPrimary)
    }
}

/**
 * One task row on Today: tap the circle to tick, tap the name to start its path, hold for Not today. Swipe right
 * ticks, swipe left is Not today, as in a mail list. TalkBack gets both as actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TodayTaskRow(t: Pyramid.TodayTask, minutesOn: Int, isOneThing: Boolean, say: Say) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val scheme = MaterialTheme.colorScheme
    val ui = rememberCoroutineScope()
    val slide = remember { Animatable(0f) }
    val density = LocalDensity.current
    val line = with(density) { 88.dp.toPx() }
    val name = t.task.name
    fun act(op: TaskOp) = tickWithUndo(app, say, name, op)
    val progress = if (t.task.minutes > 0 && t.task.path.isNotEmpty()) minutesOn / t.task.minutes.toFloat() else null
    Box(Modifier.fillMaxWidth().groupGap()) {
        // What a swipe does, under the row.
        if (slide.value != 0f) Row(
            Modifier.matchParentSize().clip(RoundedCornerShape(12.dp)).background(if (slide.value > 0) scheme.primaryContainer else scheme.surfaceContainerHighest).padding(horizontal = Space.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (slide.value > 0) Arrangement.Start else Arrangement.End,
        ) { Text(if (slide.value > 0) "Done" else "Not today", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface) }
        Row(
            Modifier.fillMaxWidth().offset { IntOffset(slide.value.roundToInt(), 0) }.background(scheme.surfaceContainer).heightIn(min = 56.dp)
                .pointerInput(t.key, t.state) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val v = slide.value
                            ui.launch { slide.animateTo(0f, spring()) }
                            if (t.open && v > line) act(TaskOp.Tick) else if (t.open && v < -line) act(TaskOp.Skip)
                        },
                        onDragCancel = { ui.launch { slide.animateTo(0f, spring()) } },
                    ) { _, dx -> ui.launch { slide.snapTo((slide.value + dx).coerceIn(-line * 1.4f, line * 1.4f)) } }
                }
                .semantics {
                    customActions = if (t.open) listOf(
                        CustomAccessibilityAction("Done") { act(TaskOp.Tick); true },
                        CustomAccessibilityAction("Not today") { act(TaskOp.Skip); true },
                    ) else listOf(CustomAccessibilityAction("Open again") { act(TaskOp.Untick); true })
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(Space.xs))
            TaskCircle(
                t.state, progress,
                onClick = { act(if (t.open) TaskOp.Tick else TaskOp.Untick) },
                label = if (t.open) "Done: $name" else "Open $name again",
            )
            Column(
                Modifier.weight(1f).combinedClickable(
                    onClickLabel = if (t.task.path.isNotEmpty()) "Start ${leaf(t.task.path)}" else null,
                    onClick = {
                        if (t.task.path.isEmpty()) return@combinedClickable
                        app.tracker.scope.launch {
                            runCatching { app.tracker.startWithUndo(t.task.path) }
                                .onSuccess { u -> if (u != null) say.show("Started ${leaf(t.task.path)}", "Undo") { app.tracker.undoStart(u) } }
                        }
                    },
                    onLongClickLabel = "Not today",
                    onLongClick = { if (t.open) act(TaskOp.Skip) },
                ).padding(vertical = Space.s, horizontal = Space.xs),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge, color = if (t.open) scheme.onSurface else scheme.onSurfaceVariant,
                    )
                    if (isOneThing) Icon(Icons.Rounded.Star, "The one thing", Modifier.padding(start = Space.xs).size(16.dp), tint = scheme.primary)
                }
                val sub = listOfNotNull(
                    t.task.path.takeIf { it.isNotEmpty() }?.let { leaf(it) },
                    if (progress != null && t.open) "${TimeDates.duration(minutesOn.coerceAtMost(t.task.minutes))} of ${TimeDates.duration(t.task.minutes)}" else null,
                    if (t.auto) "Done by tracked time" else null,
                ).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1)
            }
            Spacer(Modifier.width(Space.s))
        }
    }
}

/**
 * Today's daily tasks, under the goals on the Today card: the running path's tasks first, then the block now, then
 * the rest; five, then "4 more"; what is done folds into "3 done".
 */
@Composable
fun TodayTaskRows(say: Say, nowMinute: Int) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    if (s.todayTasks.isEmpty()) return
    val block = Plan.at(s.plan, nowMinute)?.takeIf { it.second }?.first?.path
    val list = remember(s.todayTasks, s.running?.shown, block) { Pyramid.order(s.todayTasks, s.running?.shown, block) }
    val open = list.filter { it.open }
    val closed = list.filter { !it.open }
    var more by remember { mutableStateOf(false) }
    var fold by remember { mutableStateOf(false) }
    val oneTask = Pyramid.oneThingTask(s.oneThing, s.todayTasks)
    fun minutes(t: Pyramid.TodayTask) = s.today?.rolled?.get(TimePaths.keyOf(t.task.path)) ?: 0
    (if (more) open else open.take(Pyramid.SHOWN)).forEach { t -> TodayTaskRow(t, minutes(t), oneTask?.key == t.key, say) }
    if (!more && open.size > Pyramid.SHOWN) ListRow("${open.size - Pyramid.SHOWN} more", icon = Icons.Rounded.ExpandMore, onClick = { more = true })
    Pyramid.foldWords(list)?.let { words ->
        ListRow(words, icon = if (fold) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, onClick = { fold = !fold })
        if (fold) closed.forEach { t -> TodayTaskRow(t, minutes(t), oneTask?.key == t.key, say) }
    }
}

// ------------------------------------------------------------ The one thing on Today

/**
 * The Today card's top line: the one thing (a star that fills when it is done), or in the morning the question
 * itself. Under it, yesterday's Try next. On a day rated low, who the nearest aim makes you.
 */
@Composable
fun OneThingRows(say: Say, nowMinute: Int) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    val one = s.oneThing
    val done = (one.done ?: s.oneThingAuto) == OneThingDone.Yes
    if (one.isSet) ListRow(
        one.text,
        subtitle = listOfNotNull(
            "The one thing",
            one.path.takeIf { it.isNotBlank() }?.let { leaf(it) },
            when (one.done ?: s.oneThingAuto) { OneThingDone.Yes -> "done"; OneThingDone.Partly -> "partly"; OneThingDone.No -> "not today"; null -> null },
        ).joinToString(" · "),
        icon = if (done) Icons.Rounded.Star else Icons.Rounded.StarBorder,
        onClick = { open = true },
    ) else if (Pyramid.asksOneThing(nowMinute, s.aims.size, s.tasks.size, s.yesterdayThing.isSet, false)) ListRow(
        "The one thing", subtitle = "What would make today a good day?", icon = Icons.Rounded.StarBorder, onClick = { open = true },
    )
    if (s.tryNext.isNotBlank() && one.tried == null) ListRow("Try next: ${s.tryNext}", subtitle = "From yesterday's review", icon = Icons.Rounded.Lightbulb)
    if ((s.rating?.rating ?: 5) <= 2) {
        s.aims.filter { it.becoming.isNotBlank() }.minByOrNull { it.byDate ?: LocalDate.MAX }?.let { a ->
            ListRow(a.becoming, subtitle = "Who ${a.name} makes you")
        }
    }
    if (open) OneThingSheet(s.today?.date ?: todayYmd(), say, onClose = { open = false })
}

/**
 * Setting the one thing, for today (the morning) or tomorrow (the evening review): the words, picked from a few
 * suggestions or typed, and the path it is about, which makes its plan block critical. For today, how it went.
 */
@Composable
fun OneThingSheet(date: String, say: Say, onClose: () -> Unit, origin: SheetOrigin? = null) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = s.today?.date ?: todayYmd()
    val isToday = date == today
    var loaded by remember { mutableStateOf<OneThing?>(if (isToday) s.oneThing else null) }
    androidx.compose.runtime.LaunchedEffect(date) { if (!isToday) loaded = runCatching { app.tracker.readOneThing(date) }.getOrNull() ?: OneThing() }
    val before = loaded
    var text by remember(before) { mutableStateOf(before?.text.orEmpty()) }
    var path by remember(before) { mutableStateOf(before?.path.orEmpty()) }
    var picking by remember { mutableStateOf(false) }
    val week = rememberWeekSoFar(s.today)
    val weekMin = remember(week) { HashMap<String, Int>().also { m -> week.orEmpty().forEach { d -> d.rolled.forEach { (k, v) -> m[k] = (m[k] ?: 0) + v } } } }
    val ideas = remember(s.plan, s.yesterdayThing, s.aims, weekMin) {
        Pyramid.suggestions(if (isToday) s.plan else emptyList(), if (isToday) s.yesterdayThing else s.oneThing, s.aims, weekMin, LocalDate.parse(today))
    }
    fun save(o: OneThing, words: String) {
        app.tracker.scope.launch {
            runCatching {
                app.tracker.setOneThing(date, o)
                // A path linked: its first block that day becomes critical, so the plan protects it.
                if (o.path.isNotBlank()) {
                    val plan = app.tracker.readPlan(date)
                    val i = plan.indexOfFirst { TimePaths.isUnder(it.path, o.path) }
                    if (i >= 0 && plan.none { it.critical && TimePaths.isUnder(it.path, o.path) }) {
                        app.tracker.savePlan(date, plan.mapIndexed { j, b -> if (j == i) b.copy(critical = true) else b })
                    }
                }
            }.onSuccess { say.show(words) }.onFailure { say.show(short(it, "Not saved")) }
        }
        onClose()
    }
    SmoothSheet(onDismissRequest = onClose, sheetState = sheet, origin = origin) {
        Column(
            Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            SheetHeader(if (isToday) "The one thing" else "Tomorrow's one thing", subtitle = "If one thing gets done, what would make it a good day?")
            ObsiField(text, { text = it.take(120) }, label = "The one thing", placeholder = "Finish the physics lab")
            if (text.isBlank() && ideas.isNotEmpty()) GroupCard {
                ideas.forEach { o -> ListRow(o.text, subtitle = o.path.takeIf { it.isNotBlank() && leaf(it) != o.text }?.let { leaf(it) }, onClick = { text = o.text; path = o.path }) }
            }
            GroupCard {
                ListRow("Path", subtitle = if (path.isBlank()) "Link a path: its plan block becomes critical" else null, value = path.takeIf { it.isNotBlank() }?.let { leaf(it) } ?: "None", onClick = { picking = true })
                if (isToday && before?.isSet == true) {
                    val d = before.done ?: s.oneThingAuto
                    ListRow(
                        if (d == OneThingDone.Yes) "Done" else "Mark done", icon = Icons.Rounded.Check,
                        onClick = { save(before.copy(done = if (d == OneThingDone.Yes) null else OneThingDone.Yes), if (d == OneThingDone.Yes) "The one thing is open again" else "The one thing is done") },
                    )
                }
                if (before?.isSet == true) ListRow("Clear", icon = Icons.Rounded.Delete, onClick = { save(OneThing(tried = before.tried), "One thing cleared") })
            }
            PillButton("Save", { save((before ?: OneThing()).copy(text = text.trim(), path = path), "The one thing: ${text.trim()}") }, enabled = text.isNotBlank() && before != null)
        }
    }
    if (picking) PathPickerSheet(
        title = "The one thing's path", known = s.known, recents = s.recents, rows = s.rows,
        onDismiss = { picking = false },
        onPick = { p, _ -> picking = false; path = TimePaths.cleanPath(p); if (text.isBlank()) text = leaf(path) },
    )
}

// ------------------------------------------------------------ Funnel counts

/** Each funnel path's numbers today ("42 › 9 › 3 › 1"); a tap opens +1 per step. */
@Composable
fun FunnelRows(say: Say) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    var open by remember { mutableStateOf<String?>(null) }
    val origin = rememberSheetOrigin()
    s.funnels.forEach { (k, steps) ->
        val path = s.known.firstOrNull { TimePaths.keyOf(it) == k } ?: s.rows[k]?.path ?: k
        val values = s.funnelToday[k] ?: steps.map { 0 }
        Box(Modifier.then(if (open == k) Modifier.sheetOrigin(origin) else Modifier)) {
            ListRow(
                leaf(path), subtitle = steps.joinToString(" › "), value = Funnel.formatValues(values),
                onClick = { open = k },
                trailing = { RowAction("+1", { addStep(app, say, path, steps.first()) }) },
            )
        }
    }
    open?.let { k -> FunnelSheet(k, say, onClose = { open = null }, origin = origin) }
}

private fun addStep(app: ObsiTimeApp, say: Say, path: String, step: String, by: Int = 1) {
    app.tracker.scope.launch {
        runCatching { app.tracker.addStep(path, step, by) }
            .onSuccess { if (by > 0) say.show("$step +1", "Undo") { app.tracker.scope.launch { runCatching { app.tracker.addStep(path, step, -1) } } } }
            .onFailure { say.show(short(it, "Not counted")) }
    }
}

/** +1 and −1 for every step of a funnel path, today. */
@Composable
fun FunnelSheet(key: String, say: Say, onClose: () -> Unit, origin: SheetOrigin? = null) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val steps = s.funnels[key].orEmpty()
    val path = s.known.firstOrNull { TimePaths.keyOf(it) == key } ?: s.rows[key]?.path ?: key
    val values = s.funnelToday[key] ?: steps.map { 0 }
    SmoothSheet(onDismissRequest = onClose, sheetState = sheet, origin = origin) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            SheetHeader(leaf(path), subtitle = "Today")
            GroupCard {
                steps.forEachIndexed { i, st ->
                    ListRow(st, value = "${values.getOrElse(i) { 0 }}", trailing = {
                        if (values.getOrElse(i) { 0 } > 0) RowAction("−1", { addStep(app, say, path, st, -1) })
                        RowAction("+1", { addStep(app, say, path, st) })
                    })
                }
            }
        }
    }
}

// ------------------------------------------------------------ A daily task's sheet

private enum class TPage { Main, Days, Timer }

/**
 * Adding or changing a daily task: its name, its path (picked like any path), which days, and whether it ticks
 * itself after some tracked time. Paused keeps it without it coming due. Saved in ObsiTime.md's Daily tasks.
 */
@Composable
fun TaskSheet(task: DailyTask?, defaultPath: String, say: Say, onClose: () -> Unit, origin: SheetOrigin? = null) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var page by remember { mutableStateOf(TPage.Main) }
    var name by remember { mutableStateOf(task?.name ?: leaf(defaultPath).takeIf { defaultPath.isNotBlank() }.orEmpty()) }
    var path by remember { mutableStateOf(task?.path ?: defaultPath) }
    var repeat by remember { mutableStateOf(task?.repeat ?: Repeat.EVERY_DAY) }
    var minutes by remember { mutableStateOf(task?.minutes ?: 0) }
    var paused by remember { mutableStateOf(task?.paused ?: false) }
    var picking by remember { mutableStateOf(false) }
    val clash = name.isNotBlank() && s.tasks.any { DailyTasks.key(it.name) == DailyTasks.key(name) && (task == null || DailyTasks.key(task.name) != DailyTasks.key(it.name)) }
    fun save() {
        val base = task ?: DailyTask(name.trim())
        val renamed = if (task != null) DailyTasks.rename(base, name.trim()) else base.copy(name = name.trim())
        val next = renamed.copy(path = TimePaths.cleanPath(path), repeat = repeat, minutes = if (path.isBlank()) 0 else minutes, paused = paused)
        app.tracker.scope.launch {
            runCatching { app.tracker.saveTask(next, task?.name ?: next.name) }
                .onSuccess { say.show(if (task == null) "Added ${next.name}" else "Saved ${next.name}") }
                .onFailure { say.show(short(it, "Not saved")) }
        }
        onClose()
    }
    SmoothSheet(onDismissRequest = onClose, sheetState = sheet, origin = origin) {
        SheetPages(if (page == TPage.Main) null else page, onBack = { page = TPage.Main }) { at ->
            when (at ?: TPage.Main) {
                TPage.Main -> Column(
                    Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
                    verticalArrangement = Arrangement.spacedBy(Space.m),
                ) {
                    SheetHeader(if (task == null) "Daily task" else task.name, subtitle = "Small, done or not, on the days it is due")
                    ObsiField(name, { name = it.take(80) }, label = "Name", placeholder = "Make bed", supporting = if (clash) "You have a daily task with that name" else null)
                    GroupCard {
                        ListRow("Path", subtitle = if (path.isBlank()) "Optional: the path it serves" else null, value = path.takeIf { it.isNotBlank() }?.let { leaf(it) } ?: "None", onClick = { picking = true })
                        ListRow("Days", value = repeatWords(repeat), onClick = { page = TPage.Days })
                        if (path.isNotBlank()) ListRow(
                            "Ticks itself", subtitle = "After this much time on ${leaf(path)}",
                            value = if (minutes > 0) DailyTasks.formatMinutes(minutes) else "Off", onClick = { page = TPage.Timer },
                        )
                        if (task != null) SwitchRow("Paused", "Kept, but never due", paused) { paused = it }
                    }
                    PillButton(if (task == null) "Add" else "Save", ::save, enabled = name.isNotBlank() && !clash)
                    if (task != null) GroupCard {
                        ListRow("Remove", icon = Icons.Rounded.Delete, titleColor = MaterialTheme.colorScheme.error, onClick = {
                            val gone = task
                            app.tracker.scope.launch {
                                runCatching { app.tracker.removeTask(gone.name) }
                                    .onSuccess { say.show("Removed ${gone.name}", "Undo") { app.tracker.scope.launch { runCatching { app.tracker.saveTask(gone) } } } }
                                    .onFailure { say.show(short(it, "Not removed")) }
                            }
                            onClose()
                        })
                    }
                }
                TPage.Days -> DaysStep(repeat, onBack = { page = TPage.Main }) { repeat = it; page = TPage.Main }
                TPage.Timer -> Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    SheetHeader("Ticks itself", subtitle = "Never writes time; only ticks the task", onBack = { page = TPage.Main })
                    GroupCard {
                        listOf(0, 10, 15, 20, 30, 45, 60, 90, 120).forEach { m ->
                            ListRow(
                                if (m == 0) "Off, tick by hand" else "After ${DailyTasks.formatMinutes(m)}",
                                trailing = if (m == minutes) { { Icon(Icons.Rounded.Check, "Picked", tint = MaterialTheme.colorScheme.primary) } } else null,
                                onClick = { minutes = m; page = TPage.Main },
                            )
                        }
                    }
                }
            }
        }
    }
    if (picking) PathPickerSheet(
        title = "Path", known = s.known, recents = s.recents, rows = s.rows,
        onDismiss = { picking = false },
        onPick = { p, _ -> picking = false; path = TimePaths.cleanPath(p); if (name.isBlank()) name = leaf(path) },
    )
}

/** Which days: every day, weekdays, weekends, picked weekdays, or every few days. */
@Composable
private fun DaysStep(initial: Repeat, onBack: () -> Unit, onPick: (Repeat) -> Unit) {
    val picked = remember { mutableStateListOf<DayOfWeek>().apply { (initial as? Repeat.Weekdays)?.days?.let { addAll(it) } } }
    Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SheetHeader("Days", onBack = onBack)
        GroupCard {
            listOf(Repeat.EVERY_DAY, Repeat.Weekdays(Repeat.WEEKDAYS), Repeat.Weekdays(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)), Repeat.Days(2), Repeat.Days(3)).forEach { r ->
                ListRow(repeatWords(r), trailing = if (r == initial) { { Icon(Icons.Rounded.Check, "Picked", tint = MaterialTheme.colorScheme.primary) } } else null, onClick = { onPick(r) })
            }
        }
        GroupLabel("Or pick the days")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            DayOfWeek.entries.forEach { d ->
                val on = d in picked
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(onClickLabel = DailyTasks.dayName(d)) { if (on) picked.remove(d) else picked.add(d) }
                        .semantics { contentDescription = DailyTasks.dayName(d) + if (on) ", picked" else "" },
                    contentAlignment = Alignment.Center,
                ) { Text(DailyTasks.dayName(d).take(2), color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
            }
        }
        PillButton("Use these days", { onPick(Repeat.Weekdays(picked.toSet())) }, enabled = picked.isNotEmpty())
    }
}

// ------------------------------------------------------------ An aim's sheet

private enum class APage { Main, By, Step }

/**
 * Adding or changing an aim: its name, by when, who it makes you, the paths under it and its steps (milestones,
 * ticked here as Tasks checkboxes). Saved in ObsiTime.md's Aims.
 */
@Composable
fun AimSheet(aim: Aim?, say: Say, onClose: () -> Unit, origin: SheetOrigin? = null, firstPath: String = "", firstName: String = "") {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var page by remember { mutableStateOf(APage.Main) }
    var name by remember { mutableStateOf(aim?.name ?: firstName) }
    var by by remember { mutableStateOf(aim?.by.orEmpty()) }
    var becoming by remember { mutableStateOf(aim?.becoming.orEmpty()) }
    var note by remember { mutableStateOf(aim?.note.orEmpty()) }
    val paths = remember { mutableStateListOf<String>().apply { addAll(aim?.paths ?: listOfNotNull(firstPath.takeIf { it.isNotBlank() })) } }
    val steps = remember { mutableStateListOf<AimStep>().apply { addAll(aim?.steps.orEmpty()) } }
    var picking by remember { mutableStateOf(false) }
    val today = LocalDate.parse(s.today?.date ?: todayYmd())
    val clash = name.isNotBlank() && s.aims.any { Aims.key(it.name) == Aims.key(name) && (aim == null || Aims.key(aim.name) != Aims.key(it.name)) }
    fun save() {
        val next = (aim ?: Aim(name.trim())).copy(name = name.trim(), by = by, becoming = becoming.trim(), note = note.trim(), paths = paths.toList(), steps = steps.toList())
        app.tracker.scope.launch {
            runCatching {
                app.tracker.saveAim(next, aim?.name ?: next.name)
                // A path lives under one aim: it leaves any other.
                for (p in next.paths) app.tracker.movePathToAim(p, next.name)
            }.onSuccess { say.show(if (aim == null) "Added ${next.name}" else "Saved ${next.name}") }.onFailure { say.show(short(it, "Not saved")) }
        }
        onClose()
    }
    SmoothSheet(onDismissRequest = onClose, sheetState = sheet, origin = origin) {
        SheetPages(if (page == APage.Main) null else page, onBack = { page = APage.Main }) { at ->
            when (at ?: APage.Main) {
                APage.Main -> Column(
                    Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
                    verticalArrangement = Arrangement.spacedBy(Space.m),
                ) {
                    SheetHeader(if (aim == null) "Aim" else aim.name, subtitle = "What the paths under it are for")
                    ObsiField(name, { name = it.take(60) }, label = "Aim", placeholder = "Get into engineering", supporting = if (clash) "You have an aim with that name" else null)
                    ObsiField(becoming, { becoming = it.take(100) }, label = "Becoming", placeholder = "Someone who finishes what they start")
                    GroupCard {
                        ListRow("By", value = TimeDates.parseYmd(by)?.let { d -> WeekRulesWords.date(d) + (Pyramid.timeLeft(d, today)?.let { " · $it" } ?: "") } ?: "No date", onClick = { page = APage.By })
                    }
                    GroupLabel("Paths")
                    GroupCard {
                        paths.forEach { p -> ListRow(leaf(p), subtitle = p.takeIf { it.contains('/') }, trailing = { RowAction("Remove", { paths.remove(p) }) }) }
                        AddRow("Add a path") { picking = true }
                    }
                    GroupLabel(Pyramid.stepLine(Aim("", steps = steps.toList())) ?: if (steps.isEmpty()) "Steps" else "Every step done")
                    GroupCard {
                        steps.forEachIndexed { i, st ->
                            Row(Modifier.fillMaxWidth().groupGap().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                                TaskCircle(if (st.done) TaskState.Done else TaskState.Open, null, label = if (st.done) "Open ${st.text} again" else "Done: ${st.text}", onClick = {
                                    steps[i] = st.copy(done = !st.done)
                                    // A saved aim's step is ticked at once, with its date, as in Obsidian.
                                    if (aim != null && aim.steps.getOrNull(i)?.text == st.text) app.tracker.scope.launch { runCatching { app.tracker.tickStep(aim.name, i, !st.done) } }
                                })
                                Text(st.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (st.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                                RowAction("Remove", { steps.removeAt(i) })
                            }
                        }
                        AddRow("Add a step") { page = APage.Step }
                    }
                    ObsiField(note, { note = it.take(120) }, label = "Note", placeholder = "[[Engineering]]")
                    PillButton(if (aim == null) "Add" else "Save", ::save, enabled = name.isNotBlank() && !clash)
                    if (aim != null) GroupCard {
                        ListRow("Remove aim", subtitle = "Its paths and daily tasks stay", icon = Icons.Rounded.Delete, titleColor = MaterialTheme.colorScheme.error, onClick = {
                            val gone = aim
                            app.tracker.scope.launch {
                                runCatching { app.tracker.removeAim(gone.name) }
                                    .onSuccess { say.show("Removed ${gone.name}", "Undo") { app.tracker.scope.launch { runCatching { app.tracker.saveAim(gone) } } } }
                                    .onFailure { say.show(short(it, "Not removed")) }
                            }
                            onClose()
                        })
                    }
                }
                APage.By -> ByStep(by, today, onBack = { page = APage.Main }) { by = it; page = APage.Main }
                APage.Step -> TextStep("Add a step", placeholder = "Apply to the U of A", saveLabel = "Add", onBack = { page = APage.Main }) { t ->
                    steps.add(AimStep(t.trim(), false)); page = APage.Main
                }
            }
        }
    }
    if (picking) PathPickerSheet(
        title = "Add a path", known = s.known, recents = s.recents, rows = s.rows,
        onDismiss = { picking = false },
        onPick = { p, _ -> picking = false; val c = TimePaths.cleanPath(p); if (c.isNotEmpty() && paths.none { TimePaths.keyOf(it) == TimePaths.keyOf(c) }) paths.add(c) },
    )
}

/** Dates in words for the aim sheet: "1 Sep 2027". */
object WeekRulesWords {
    fun date(d: LocalDate): String = d.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))
}

@Composable
private fun ByStep(initial: String, today: LocalDate, onBack: () -> Unit, onSave: (String) -> Unit) {
    fun utc(d: LocalDate) = d.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
    fun ymd(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneOffset.UTC).toLocalDate()
    val st = rememberDatePickerState(initialSelectedDateMillis = utc(TimeDates.parseYmd(initial) ?: today.plusMonths(6)))
    Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SheetHeader("By", onBack = onBack)
        DatePicker(st, title = null, headline = null, showModeToggle = false)
        PillButton("Use this date", { st.selectedDateMillis?.let { onSave(TimeDates.ymd(ymd(it))) } }, enabled = st.selectedDateMillis != null)
        GroupCard { ListRow("No date", onClick = { onSave("") }) }
    }
}

// ------------------------------------------------------------ Picking an aim (omni style)

/** A fuzzy list of aims for a path's Aim row: type to narrow, None, or a new aim by that name. */
@Composable
fun AimPickStep(aims: List<Aim>, current: String?, onBack: () -> Unit, onPick: (String?) -> Unit, onNew: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val names = remember(aims, q) { Pyramid.rank(aims.map { it.name }, q) }
    Column(Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SheetHeader("Aim", onBack = onBack)
        SearchField(q, { q = it }, "Search or name a new aim")
        GroupCard {
            if (q.isBlank()) ListRow("None", trailing = if (current == null) { { Icon(Icons.Rounded.Check, "Picked", tint = MaterialTheme.colorScheme.primary) } } else null, onClick = { onPick(null) })
            names.forEach { n ->
                ListRow(n, trailing = if (current != null && Aims.key(current) == Aims.key(n)) { { Icon(Icons.Rounded.Check, "Picked", tint = MaterialTheme.colorScheme.primary) } } else null, onClick = { onPick(n) })
            }
            if (q.isNotBlank() && aims.none { Aims.key(it.name) == Aims.key(q) }) AddRow("New aim \u201c${q.trim()}\u201d") { onNew(q.trim()) }
        }
    }
}

// ------------------------------------------------------------ The aim's ring

/** An aim's strength as a ring (Loop Habit Tracker's score over four weeks), its percent inside. */
@Composable
fun AimRing(strength: Double, modifier: Modifier = Modifier) {
    val pct = (strength * 100).roundToInt()
    ValueRing("$pct", strength.toFloat(), modifier, size = 40.dp, label = "Strength $pct percent over four weeks")
}

/** The tree's indent guide: a thin line where a level starts, as in a file tree. */
@Composable
fun IndentGuides(depth: Int, modifier: Modifier = Modifier) {
    if (depth <= 0) return
    val c = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
    Box(modifier.width((depth * 20).dp).height(48.dp)) {
        for (i in 0 until depth) Box(Modifier.offset(x = (i * 20 + 14).dp).width(1.dp).fillMaxHeight().background(c))
    }
}

/** The stroke colour of a drop target under a drag. */
@Composable
internal fun dropTint(on: Boolean): Color = if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent


// ------------------------------------------------------------ A path's place in the pyramid (its page)

/**
 * On a path's page: the aim it serves, its daily tasks, the steps it counts (a funnel: Applied › Interview ›
 * Offer) and its floor (the lowest, average and best of the last four weeks). Two learned offers sit on their own
 * rows here, one a day at most: make a habit a daily task, or make the lowest week the minimum.
 */
@Composable
fun PathPyramid(path: String, say: Say, onAim: () -> Unit, onSteps: () -> Unit, onTask: (DailyTask?) -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    val key = TimePaths.keyOf(path)
    val todayStr = s.today?.date ?: todayYmd()
    val today = LocalDate.parse(todayStr)
    val aim = Aims.aimOf(s.aims, path)
    val tasks = s.tasks.filter { it.path.isNotEmpty() && TimePaths.keyOf(it.path) == key }
    val steps = s.funnels[key]
    // Five weeks back covers the floor's four whole weeks and the habit's seven days.
    val from = TimeDates.ymd(PyramidOffers.weekStartOf(today, s.shared.weekStart).minusDays(PyramidOffers.FLOOR_WEEKS * 7L))
    val days = rememberDays(from, todayStr).orEmpty()
    val byDate = remember(days) { days.associateBy { it.date } }
    val spread = remember(byDate, key, s.shared.weekStart) { runCatching { PyramidOffers.weekSpread(path, today, s.shared.weekStart) { byDate[it] } }.getOrNull() }
    var accepted by remember { mutableStateOf<SetupOffer?>(null) }
    val row = s.rows[key]
    val candidate = remember(byDate, s.tasks, s.shared.declinedOffers, row, spread, accepted) {
        if (accepted != null || !s.vault) null else runCatching {
            PyramidOffers.dailyTask(days.filter { d -> d.entries.any { TimePaths.isUnder(it.shown, path) } }, todayStr, s.tasks, { s.offClock(it) }, { s.shared.hasDeclined(it) })
                ?.takeIf { TimePaths.keyOf(it.path) == key }
                ?: PyramidOffers.floor(path, spread, row, s.offClock(path), { s.shared.hasDeclined(it) })
        }.getOrNull()
    }
    val tracked = remember(days) { days.count { it.total > 0 } }
    val seen = OfferDay.Seen(phone.offerDate, phone.offerId, phone.offerShows)
    val decision = candidate?.let { OfferDay.decide(seen, todayStr, it.id, tracked, lowDay = (s.rating?.rating ?: 5) <= 2) }
    val offer = candidate?.takeIf { decision?.first == OfferDay.Decision.SHOW }
    androidx.compose.runtime.LaunchedEffect(candidate?.id, decision?.first) {
        val (d, next) = decision ?: return@LaunchedEffect
        when (d) {
            OfferDay.Decision.SHOW -> if (next != seen) app.phone.update { it.copy(offerDate = next.date, offerId = next.id, offerShows = next.shows) }
            OfferDay.Decision.DECLINE -> candidate?.let { app.tracker.declineOffer(it.id) }
            OfferDay.Decision.HIDE -> {}
        }
    }
    androidx.compose.runtime.LaunchedEffect(accepted) { if (accepted != null) { kotlinx.coroutines.delay(10_000); accepted = null } }

    GroupLabel("Pyramid")
    GroupCard {
        ListRow(
            "Aim", icon = Icons.Rounded.Star, onClick = onAim,
            subtitle = if (aim == null) "What this path is for" else listOfNotNull(Pyramid.timeLeft(aim.byDate, today), Pyramid.stepLine(aim)).joinToString(" · ").ifEmpty { null },
            value = aim?.name ?: "None",
        )
        tasks.forEach { t -> ListRow(t.name, subtitle = listOfNotNull(repeatWords(t.repeat), if (t.paused) "Paused" else null).joinToString(" · "), icon = Icons.Rounded.Check, onClick = { onTask(t) }) }
        if (s.vault) AddRow("Daily task") { onTask(null) }
        ListRow("Steps", icon = Icons.Rounded.FilterList, subtitle = steps?.joinToString(" › ") ?: "Count steps, like Applied › Interview › Offer", onClick = onSteps)
        spread?.takeIf { it.days > 0 && it.best > 0 }?.let { sp -> ListRow("Weeks", icon = Icons.Rounded.Insights, subtitle = PyramidOffers.spreadWords(sp), value = "${sp.days} of ${PyramidOffers.FLOOR_WEEKS}") }
        offer?.let { o ->
            ListRow(o.text, trailing = {
                RowAction("Yes", {
                    app.tracker.scope.launch {
                        runCatching { app.tracker.acceptPyramidOffer(o) }.onSuccess { accepted = o }.onFailure { say.show(short(it, "Not saved")) }
                    }
                })
                RowAction("Not now", { app.tracker.declineOffer(o.id) })
            })
        }
        accepted?.let { o ->
            ListRow("Done.", trailing = {
                RowAction("Undo", {
                    app.tracker.scope.launch { runCatching { app.tracker.undoPyramidOffer(o) }; app.tracker.declineOffer(o.id) }
                    accepted = null
                })
            })
        }
    }
}

/** A path's funnel steps, typed in order: "Applied, Interview, Offer". Empty removes them. */
@Composable
fun StepsStep(path: String, current: List<String>?, onBack: () -> Unit, onSave: (List<String>) -> Unit) {
    TextStep(
        "Steps", initial = current.orEmpty().joinToString(", "), placeholder = "Applied, Interview, Offer", saveLabel = "Save",
        onBack = onBack,
    ) { t -> onSave(t.split(',', '>', '›').map { it.trim() }.filter { it.isNotEmpty() }.distinct()) }
}

// ------------------------------------------------------------ The evening review

/** A row of small choices; the picked one is filled. Each at least 48dp tall. */
@Composable
fun PickChips(choices: List<Pair<String, String>>, picked: String?, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        choices.forEach { (id, label) ->
            val on = id == picked
            Box(
                Modifier.heightIn(min = 48.dp).clip(CircleShape).background(if (on) scheme.primaryContainer else scheme.surfaceContainerHigh)
                    .clickable(onClickLabel = label) { onPick(id) }.semantics { contentDescription = label + if (on) ", picked" else "" }
                    .padding(horizontal = Space.l),
                contentAlignment = Alignment.Center,
            ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) scheme.onPrimaryContainer else scheme.onSurface) }
        }
    }
}

/**
 * Review, today: did the one thing get done (Done, Partly, No; on No, what got in the way, if you like), was
 * yesterday's Try next kept, and the daily tasks still open, ticked late or Not today. No streaks, no "missed".
 */
@Composable
fun ReviewPyramid(say: Say) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val date = s.today?.date ?: return
    val one = s.oneThing
    fun set(o: OneThing) {
        app.tracker.scope.launch { runCatching { app.tracker.setOneThing(date, o) }.onFailure { say.show(short(it, "Not saved")) } }
    }
    if (one.isSet) {
        GroupLabel("The one thing")
        GroupCard {
            ListRow(one.text, subtitle = one.path.takeIf { it.isNotBlank() }?.let { leaf(it) }, icon = if ((one.done ?: s.oneThingAuto) == OneThingDone.Yes) Icons.Rounded.Star else Icons.Rounded.StarBorder)
        }
        if (s.oneThingAuto == OneThingDone.Yes && one.done == null) Caption("Done by what you tracked and ticked.")
        else {
            PickChips(listOf("yes" to "Done", "partly" to "Partly", "no" to "No"), one.done?.id) { id ->
                val d = OneThingDone.of(id)
                set(one.copy(done = if (d == one.done) null else d, inTheWay = if (d == OneThingDone.No) one.inTheWay else ""))
            }
            if (one.done == OneThingDone.No) {
                Text("What got in the way? Optional.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PickChips(InTheWay.entries.map { it.id to it.label }, one.inTheWayKind?.id) { id ->
                    set(one.copy(inTheWay = if (one.inTheWayKind?.id == id) "" else id))
                }
            }
        }
    }
    if (s.tryNext.isNotBlank()) {
        GroupLabel("Try next · ${s.tryNext}")
        PickChips(listOf("kept" to "Kept it", "drop" to "Drop it"), one.tried?.id) { id ->
            val t = Tried.of(id)
            set(one.copy(tried = if (t == one.tried) null else t))
        }
    }
    val list = s.todayTasks
    if (list.isNotEmpty()) {
        val done = list.count { it.state == TaskState.Done }
        GroupLabel("Tasks · $done of ${list.size}")
        GroupCard {
            list.filter { it.open }.forEach { t ->
                ListRow(t.task.name, subtitle = t.task.path.takeIf { it.isNotEmpty() }?.let { leaf(it) }, trailing = {
                    RowAction("Done", { tickWithUndo(app, say, t.task.name, TaskOp.Tick) })
                    RowAction("Not today", { tickWithUndo(app, say, t.task.name, TaskOp.Skip) })
                })
            }
            if (list.none { it.open }) ListRow("Every task done or set aside", icon = Icons.Rounded.Check)
        }
    }
}

/** Tomorrow's one thing, in the Review's Tomorrow group: what it is, or the question. */
@Composable
fun TomorrowOneThingRow(tomorrow: String, say: Say) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    if (!s.vault) return
    var open by remember { mutableStateOf(false) }
    var text by remember(tomorrow, open) { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(tomorrow, open) { if (!open) text = runCatching { app.tracker.readOneThing(tomorrow)?.text }.getOrNull() }
    val origin = rememberSheetOrigin()
    Box(Modifier.sheetOrigin(origin)) {
        ListRow(
            text?.takeIf { it.isNotBlank() } ?: "The one thing", icon = if (text.isNullOrBlank()) Icons.Rounded.StarBorder else Icons.Rounded.Star,
            subtitle = if (text.isNullOrBlank()) "What would make tomorrow a good day?" else "Tomorrow's one thing",
            onClick = { open = true },
        )
    }
    if (open) OneThingSheet(tomorrow, say, onClose = { open = false }, origin = origin)
}
