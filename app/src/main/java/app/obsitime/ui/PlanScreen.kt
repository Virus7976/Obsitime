package app.obsitime.ui

import app.obsitime.data.Hm
import app.obsitime.data.GridZoom
import app.obsitime.data.TimelineLayout
import app.obsitime.data.OffClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.obsi.core.time.Day
import app.obsi.core.time.PathRow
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
import app.obsi.core.ui.reduceMotion
import app.obsi.core.ui.rememberSheetOrigin
import app.obsi.core.ui.Space
import app.obsi.core.ui.Tabular
import app.obsi.core.ui.hasKeyboard
import app.obsi.core.ui.pathColour
import app.obsi.core.ui.selectedFill
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DayNote
import app.obsitime.data.Pyramid
import app.obsitime.data.DayTemplates
import app.obsitime.data.KeyMap
import app.obsitime.data.Plan
import app.obsitime.data.GoalNow
import app.obsitime.data.PlanGrid
import app.obsitime.data.Details
import app.obsitime.data.Tags
import app.obsi.core.time.DayEntry
import app.obsitime.system.Haptics
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import app.obsitime.data.WeekRules

/**
 * Asks for the plan and Rate the day from anywhere (Today's card, a notification, a key, Rate's "plan tomorrow"):
 * App opens the page or the sheet and clears the ask.
 */
object PlanNav {
    /** Open the Plan page on today (0) or tomorrow (1). */
    val askPlan = MutableStateFlow<Int?>(null)
    fun plan(tomorrow: Boolean = false) { askPlan.value = if (tomorrow) 1 else 0 }

    /** The day the Plan page shows, in days from today: 0 today, 1 tomorrow, -1 yesterday, any number. */
    val day = MutableStateFlow(0)

    /** Open Rate the day for this date. */
    val askRate = MutableStateFlow<String?>(null)
    fun rate(date: String) { askRate.value = date }
}

private val HourGutter = 52.dp
private const val DAY = TimeDates.DAY

/** One slot's height: a tap target of its own at 30 and 60 minutes, still a finger wide at 15. */
/** A slot's height, taller with a bigger font (up to half again) so a block's name and time still fit. */
private fun slotHeight(slot: Int, fontScale: Float = 1f): Dp =
    (when (slot) { 15 -> 30.dp; 60 -> 60.dp; else -> 44.dp }) * fontScale.coerceIn(1f, 1.5f)

/** "09:00 – 10:30". */
private fun span(p: Plan.Item) = "${Hm.of(p.start)} – ${Hm.of(p.end)}"

private fun leaf(path: String) = TimePaths.leafOf(path).ifEmpty { path }

private fun blocks(n: Int) = if (n == 1) "1 block" else "$n blocks"

/** A block on the grid: its day and its start (a block's start is unique within its day). */
private data class Sel(val date: String, val start: Int)

/** Where to plan a new block, once its path is picked. */
private data class Pick(val date: String, val start: Int, val len: Int)

/** What a finger is doing on the grid right now. */
private sealed interface GridDrag {
    data class Create(val date: String, val anchor: Int, val start: Int, val end: Int) : GridDrag
    data class Move(val from: String, val to: String, val item: Plan.Item, val grab: Int, val start: Int) : GridDrag
    data class Resize(val date: String, val item: Plan.Item, val top: Boolean, val now: Plan.Item) : GridDrag
}

private val VIEWS = listOf(PlanGrid.DAY_VIEW to "Day", PlanGrid.THREE_DAYS to "3 days", PlanGrid.WEEK to "Week")

/** "Dec 29 – Jan 4". */
private fun rangeTitle(a: String, b: String): String {
    val f = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    val x = TimeDates.parseYmd(a) ?: return a
    val y = TimeDates.parseYmd(b) ?: return b
    return "${x.format(f)} – ${y.format(f)}"
}

/** "today", "tomorrow" or "Sat, Jan 2", to sit inside a sentence. */
private fun dayWords(date: String, today: String): String =
    dayTitle(date, today).let { if (it == "Today" || it == "Tomorrow" || it == "Yesterday") it.lowercase() else it }

private fun utcMillis(date: String): Long? = TimeDates.parseYmd(date)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
private fun ymdOfUtc(ms: Long): String = TimeDates.ymd(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate())

/**
 * Plan any day, the phone's twin of Hours' Plan today. A day in slots with the now line, or 3 days or a week side
 * by side (Settings › Plan). Touch first, like a calendar app: tap free time or Add a block to plan a path there;
 * hold free time and drag to plan over the dragged range; hold a block and drag it to move it (to another day in the
 * 3 day and week views); a held block shows handles to drag its start and end, and a bar to tick it, mark it
 * critical, copy it or take it out. Swipe sideways for the next or last day; the date opens a calendar. Every change
 * goes into that day's daily note at once (made as Hours makes it when missing), with Undo.
 *
 * Keys (Hours' keys where it has them, see [KeyMap.plan]): Tab and the arrows move between slots and blocks, J and
 * K jump from block to block, Enter opens one, Space ticks it, C marks it critical, X, D or Delete take it out, + and
 * - change its length, [ and ] go a day back or on, V changes the view, T flips today and tomorrow, R rates the day,
 * Ctrl + Z undoes the last change, Esc goes back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlanScreen(say: Say, onBack: () -> Unit, onManageTemplates: () -> Unit = {}) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    val offset by PlanNav.day.collectAsState()
    val today = s.today?.date ?: todayYmd()
    val date = TimeDates.addDays(today, offset)
    val isToday = offset == 0
    val tick = rememberTickState(60_000L)
    val nowToday = minuteNow(tick.value)
    val tracker = app.tracker
    val view0 = androidx.compose.ui.platform.LocalView.current
    val ui = rememberCoroutineScope()

    // Settings › Plan, read safely: a hand-edited file never breaks the grid.
    val slot = phone.planSlot.takeIf { it in PlanGrid.SLOTS } ?: 30
    val defLen = phone.planLength.coerceIn(5, 240)
    val ahead = phone.planAhead
    var view by rememberSaveable { mutableStateOf(phone.planView.takeIf { v -> VIEWS.any { it.first == v } } ?: PlanGrid.DAY_VIEW) }
    // The view a day was opened from (a day header in the week), so Back returns there.
    var cameFrom by rememberSaveable { mutableStateOf<String?>(null) }
    val dayView = view == PlanGrid.DAY_VIEW
    val weekStart = WeekRules.jsDay(s.shared.weekStart)
    val dates = remember(view, date, weekStart) { PlanGrid.visibleDates(view, date, weekStart) }

    // Today starts from what the tracker already read, so the page opens with the day in place.
    val plans = remember { mutableStateMapOf<String, List<Plan.Item>>().apply { if (s.loaded) put(today, s.plan) } }
    var rating by remember(date) { mutableStateOf<DayNote.Rating?>(null) }
    // Today follows the tracker (the desktop may change it); other days are read when they show and after each change.
    LaunchedEffect(dates, s.plan, s.rating) {
        // A day that could not be read stays out of [plans]: it is unknown, never "empty", so nothing fills over it.
        for (d in dates) runCatching { tracker.readPlan(d) }.onSuccess { plans[d] = it }
        rating = if (isToday) s.rating else null
    }
    var yesterday by remember(date) { mutableStateOf<List<Plan.Item>>(emptyList()) }
    LaunchedEffect(date) { yesterday = runCatching { tracker.readPlan(TimeDates.addDays(date, -1)) }.getOrDefault(emptyList()) }
    // Undo: each entry is the plans of the days one change touched, as they were before it.
    val history = remember { ArrayList<Map<String, List<Plan.Item>>>() }

    fun write(d: String, next: List<Plan.Item>) {
        tracker.scope.launch {
            runCatching { tracker.savePlan(d, next) }.onFailure { e ->
                say.show(e.message?.takeIf { it.length < 120 } ?: "Plan not saved")
                runCatching { tracker.readPlan(d) }.onSuccess { plans[d] = it }
            }
        }
    }
    fun apply(changes: Map<String, List<Plan.Item>>) = changes.forEach { (d, p) -> plans[d] = p; write(d, p) }
    fun undo() {
        val last = history.removeLastOrNull() ?: run { say.show("Nothing to undo"); return }
        apply(last)
    }
    /** Saves [changes] (plans by date) at once, with Undo on the notice that says [said]. */
    fun changeAll(changes: Map<String, List<Plan.Item>>, said: String) {
        val before = changes.keys.associateWith { plans[it].orEmpty() }
        if (changes.all { (d, p) -> before[d] == p }) return
        history += before
        apply(changes)
        say.show(said, "Undo") { if (history.lastOrNull() === before) undo() else apply(before) }
    }
    fun change(d: String, next: List<Plan.Item>, said: String) = changeAll(mapOf(d to next), said)

    // The pickers, the block's sheet, the block that is held (handles and its bar) and a drag in progress.
    var pick by remember { mutableStateOf<Pick?>(null) }
    var repath by remember { mutableStateOf<Pair<String, Plan.Item>?>(null) }
    var open by remember { mutableStateOf<Pair<String, Plan.Item>?>(null) }
    var selected by remember { mutableStateOf<Sel?>(null) }
    var drag by remember { mutableStateOf<GridDrag?>(null) }
    var picking by remember { mutableStateOf(false) }
    var viewMenu by remember { mutableStateOf(false) }
    val bounds = remember { mutableStateMapOf<Sel, Rect>() }
    val origin = remember { SheetOrigin() }
    fun openBlock(d: String, p: Plan.Item) { origin.bounds = bounds[Sel(d, p.start)]; selected = null; open = d to p }
    // What you tracked on the shown days, beside the plan (Settings › Plan › Show tracked): a tap opens the entry
    // on its note and tags.
    var editingEntry by remember { mutableStateOf<DayEntry?>(null) }
    val pastDates = dates.filter { it <= today }
    val trackedDays = if (pastDates.isEmpty()) null else rememberDays(pastDates.first(), pastDates.last())
    val tracked = remember(trackedDays, s.today) {
        buildMap { trackedDays?.forEach { put(it.date, it) }; s.today?.let { put(it.date, it) } }.filterKeys { it in dates }
    }

    val cur = plans[date].orEmpty()
    val nowMin = if (isToday) nowToday else -1
    val from = if (nowMin < 0) 0 else (nowMin / slot) * slot
    val yFree = remember(cur, yesterday, from) { Plan.placeFree(cur, yesterday.map { it.copy(done = false) }, from).size - cur.size }
    val usual = remember(date, s.rows, s.today, slot) {
        runCatching {
            val slots = tracker.usualSlots(date).sortedBy { it.minute }
            Plan.usualBlocks(slots.map { it.path to it.minute }, { p -> tracker.usualFor(p)?.median ?: 60 }, slot)
        }.getOrDefault(emptyList())
    }
    val dayName = if (isToday) "yesterday" else "the day before"

    fun canCreate(d: String) = PlanGrid.canPlan(today, d, ahead)

    // The grid's zoom: pinch, double tap the hours, or Zoom in the view menu. Kept per phone.
    val scroll = rememberScrollState()
    val zs = remember { ZoomState(phone.planZoom) }
    LaunchedEffect(phone.planZoom) { if (abs(zs.zoom - phone.planZoom) > 0.001f) zs.reset(phone.planZoom) }
    var viewportH by remember { mutableIntStateOf(0) }
    val still = reduceMotion()
    fun keepZoom(z: Float) = app.phone.update { it.copy(planZoom = z) }
    fun zoomTo(to: Float, focalY: Float) {
        val from = zs.zoom
        val target = GridZoom.clamp(to)
        if (target == from) return
        if (still) { zs.zoomTo(target, focalY, scroll); keepZoom(target); return }
        ui.launch {
            androidx.compose.animation.core.animate(from, target, animationSpec = androidx.compose.animation.core.tween(220)) { v, _ -> zs.zoomTo(v, focalY, scroll) }
            zs.zoomTo(target, focalY, scroll)
            keepZoom(target)
        }
    }

    // Day templates (Settings › Plan), from the shared settings note: the last copy first, so the menu opens at once.
    var templates by remember { mutableStateOf(runCatching { DayTemplates.parse(phone.cachedShared) }.getOrDefault(emptyList())) }
    LaunchedEffect(Unit) { runCatching { tracker.readTemplates() }.onSuccess { templates = it } }
    var lastWeek by remember(date) { mutableStateOf<List<Plan.Item>>(emptyList()) }
    LaunchedEffect(date) { lastWeek = runCatching { tracker.readPlan(TimeDates.addDays(date, -7)) }.getOrDefault(emptyList()) }
    var fillOpen by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    /** Where filling starts on a day: now (on its slot) on today, the start of the day ahead. */
    fun fromOf(d: String) = if (d == today) (nowToday / slot) * slot else 0
    val weekday = DayTemplates.weekdayName(date)
    // Same as yesterday, Same as last Monday, My usual day, then each template (as Structured and Tiimo list theirs).
    val fillOptions = remember(yesterday, lastWeek, usual, templates, dayName, weekday) {
        buildList {
            if (yesterday.isNotEmpty()) add(FillOption("Same as $dayName", yesterday, dayName))
            if (lastWeek.isNotEmpty()) add(FillOption("Same as last $weekday", lastWeek, "last $weekday"))
            if (usual.isNotEmpty()) add(FillOption("My usual day", usual, "your usual day"))
            templates.forEach { add(FillOption(it.name, it.blocks, it.name)) }
        }
    }
    // Side by side: each day its weekday's template, or one template on every day (Google Calendar's week, filled).
    val weekOptions = remember(templates) {
        buildList {
            if (templates.any { it.days.isNotEmpty() }) add(FillOption("Each day's template", emptyList(), "each day's template"))
            templates.forEach { add(FillOption(it.name, it.blocks, it.name)) }
        }
    }
    fun weekChanges(o: FillOption, replace: Boolean): Map<String, List<Plan.Item>> {
        val t = templates.firstOrNull { o.blocks.isNotEmpty() && it.name == o.from }
        return DayTemplates.applyWeek(plans, dates.filter { it >= today && canCreate(it) && it in plans }, templates, t, replace, ::fromOf)
    }
    // An empty day ahead with a weekday template shows it faintly, with one tap to plan it; never written untapped.
    val preview = if (dayView && date >= today && canCreate(date) && date in plans && cur.isEmpty() && !phone.planFillEmpty)
        DayTemplates.defaultFor(templates, date)?.takeIf { it.blocks.isNotEmpty() } else null
    val ghost = remember(preview, date, nowToday / slot) { preview?.let { DayTemplates.apply(emptyList(), it.blocks, fromOf(date), false) }.orEmpty() }

    /** Saves the template list, with Undo on the notice that says [said]. */
    fun keepTemplates(next: List<DayTemplates.Template>, said: String?) {
        val before = templates
        templates = next
        tracker.scope.launch {
            runCatching { tracker.saveTemplates(next) }
                .onSuccess { if (said != null) say.show(said, "Undo") { templates = before; tracker.scope.launch { runCatching { tracker.saveTemplates(before) } } } }
                .onFailure { e ->
                    say.show(e.message?.takeIf { it.length < 120 } ?: "Template not saved")
                    runCatching { tracker.readTemplates() }.onSuccess { templates = it }
                }
        }
    }
    fun tooFar() {
        Haptics.no(view0)
        say.show(if (ahead == 1) "Plan ahead is set to tomorrow in Settings › Plan" else "Plan ahead is set to $ahead days in Settings › Plan")
    }

    // Fill empty days by themselves (Settings › Plan): the days in view that are empty take their weekday's template, once.
    LaunchedEffect(phone.planFillEmpty, templates, dates, dates.map { plans[it] }) {
        if (!phone.planFillEmpty) return@LaunchedEffect
        val todo = DayTemplates.toAutoFill(plans, dates.filter { canCreate(it) && !s.shared.isDayOff(it) }, today, phone.planFilled, templates)
        if (todo.isEmpty()) return@LaunchedEffect
        app.phone.update { it.copy(planFilled = DayTemplates.keepFilled(it.planFilled, todo, today)) }
        val changes = todo.associateWith { d -> DayTemplates.apply(emptyList(), DayTemplates.defaultFor(templates, d)!!.blocks, fromOf(d), false) }
            .filterValues { it.isNotEmpty() }
        if (changes.isEmpty()) return@LaunchedEffect
        // Each day is read again, fresh, just before writing, and filled only when its note still has no plan.
        val done = changes.filter { (d, blocks) -> runCatching { tracker.fillIfEmpty(d, blocks) }.getOrDefault(false) }
        if (done.isEmpty()) return@LaunchedEffect
        val before = done.keys.associateWith { emptyList<Plan.Item>() }
        done.forEach { (d, p) -> plans[d] = p }
        history += before
        val said = if (done.size == 1) "Planned ${dayWords(done.keys.first(), today)} from its template" else "Planned ${done.size} days from their templates"
        say.show(said, "Undo") { if (history.lastOrNull() === before) undo() else apply(before) }
    }

    // Moving between days: a swipe, the arrows, a date from the calendar, [ and ].
    val slide = remember { Animatable(0f) }
    var pageWidth by remember { mutableIntStateOf(1) }
    fun goTo(d: String, fromRight: Boolean? = null): Boolean {
        val firstShown = PlanGrid.visibleDates(view, d, weekStart).first()
        if (!PlanGrid.canPlan(today, firstShown, ahead)) { tooFar(); return false }
        selected = null
        PlanNav.day.value = PlanGrid.daysBetween(today, d)
        // The new day slides in from the side it came from.
        val dir = fromRight ?: (PlanGrid.daysBetween(date, d) > 0)
        ui.launch { slide.snapTo(if (dir) pageWidth * 0.25f else -pageWidth * 0.25f); slide.animateTo(0f) }
        return true
    }
    fun shift(n: Int) = goTo(TimeDates.addDays(date, n * PlanGrid.span(view)), fromRight = n > 0)
    fun openDay(d: String) {
        cameFrom = view
        view = PlanGrid.DAY_VIEW
        selected = null
        PlanNav.day.value = PlanGrid.daysBetween(today, d)
    }
    fun goBack() {
        val back = cameFrom
        when {
            selected != null -> selected = null
            back != null -> { view = back; cameFrom = null }
            else -> onBack()
        }
    }
    BackHandler(enabled = selected != null || cameFrom != null) { goBack() }

    fun addAt(d: String, m: Int) {
        // With a block held, a tap on free time lets it go first.
        if (selected != null) { selected = null; return }
        if (!canCreate(d)) { tooFar(); return }
        val room = PlanGrid.roomAfter(plans[d].orEmpty(), m)
        if (room <= 0) return
        pick = Pick(d, m, minOf(defLen, room))
    }
    fun addNext() {
        // Side by side, it plans on the held block's day, else today, never just the first column.
        val d = PlanGrid.addDay(dates, today, selected?.date)
        val list = plans[d].orEmpty()
        val m = Plan.nextFree(list, if (d == today) nowToday else phone.planDayStart.coerceIn(0, 23) * 60, slot)
        selected = null
        if (!canCreate(d)) { tooFar(); return }
        val room = PlanGrid.roomAfter(list, m)
        if (room <= 0) { say.show("No free time left in this day"); return }
        pick = Pick(d, m, minOf(defLen, room))
    }

    /** One action on a block: from its bar, TalkBack, or a key. */
    fun act(d: String, p: Plan.Item, a: String) {
        val list = plans[d] ?: return
        val len = p.end - p.start
        val name = leaf(p.path)
        when (a) {
            "done" -> change(d, list.map { if (it == p) it.copy(done = !p.done) else it }, if (p.done) "Not done" else "Done: $name")
            "critical" -> change(d, list.map { if (it == p) it.copy(critical = !p.critical) else it }, if (p.critical) "Not critical" else "Critical: $name")
            "remove" -> { if (selected == Sel(d, p.start)) selected = null; change(d, list - p, "Took out $name") }
            "duplicate" -> {
                val next = PlanGrid.duplicate(list, p, slot)
                if (next == null) say.show("No free time after it") else {
                    change(d, next, "Copied $name")
                    next.firstOrNull { it.start >= p.end && TimePaths.keyOf(it.path) == TimePaths.keyOf(p.path) }?.let { selected = Sel(d, it.start) }
                }
            }
            "open" -> openBlock(d, p)
            "earlier", "later" -> {
                val st = (p.start + if (a == "later") slot else -slot).coerceIn(0, DAY - len)
                if (st != p.start) {
                    change(d, PlanGrid.replaced(list, p, p.copy(start = st, end = st + len)), "Moved to ${Hm.of(st)}")
                    if (selected != null) selected = Sel(d, st)
                }
            }
            "longer" -> if (p.end < DAY) change(d, PlanGrid.replaced(list, p, p.copy(end = minOf(DAY, p.end + slot))), "$name for ${TimeDates.duration(minOf(DAY, p.end + slot) - p.start)}")
            "shorter" -> if (len > slot) change(d, PlanGrid.replaced(list, p, p.copy(end = p.end - slot)), "$name for ${TimeDates.duration(len - slot)}")
            "prevDay", "nextDay" -> {
                val to = TimeDates.addDays(d, if (a == "nextDay") 1 else -1)
                if (!canCreate(to)) { tooFar(); return }
                // The other day is read fresh: it may not be on screen.
                ui.launch {
                    val target = runCatching { tracker.readPlan(to) }.getOrNull() ?: return@launch
                    val changes = PlanGrid.moveAcross(plans + (to to target), d, to, p, p.start)
                    changeAll(changes, "Moved $name to ${dayWords(to, today)}")
                    if (selected != null) selected = if (to in dates) Sel(to, p.start) else null
                }
            }
        }
    }

    /** A drag let go: a new block's path picker, or the block moved or resized. */
    fun drop(g: GridDrag) {
        when (g) {
            is GridDrag.Create -> {
                // A hold with no drag plans the default length, up to the next block; a drag plans what it covered.
                val room = PlanGrid.roomAfter(plans[g.date].orEmpty(), g.start)
                val len = if (g.end - g.start <= slot) minOf(defLen, room).coerceAtLeast(g.end - g.start) else g.end - g.start
                pick = Pick(g.date, g.start, len)
            }
            is GridDrag.Move -> {
                if (g.to == g.from && g.start == g.item.start) { selected = Sel(g.from, g.item.start); return }
                if (!canCreate(g.to)) { tooFar(); return }
                changeAll(
                    PlanGrid.moveAcross(plans, g.from, g.to, g.item, g.start),
                    if (g.to == g.from) "Moved to ${Hm.of(g.start)}" else "Moved to ${dayWords(g.to, today)} ${Hm.of(g.start)}",
                )
                selected = Sel(g.to, g.start)
                Haptics.start(view0)
            }
            is GridDrag.Resize -> {
                val list = plans[g.date] ?: return
                if (g.now != g.item) {
                    change(g.date, PlanGrid.replaced(list, g.item, g.now), "${leaf(g.item.path)} ${span(g.now)}")
                }
                selected = Sel(g.date, g.now.start)
            }
        }
    }

    val focus = remember { FocusRequester() }
    // The slot or block the keyboard is on, and a way to put the keyboard on any block.
    var cursor by remember(date) { mutableStateOf<Sel?>(null) }
    val blockFocus = remember { HashMap<Sel, FocusRequester>() }
    fun focusBlock(k: Sel?) { k?.let { runCatching { blockFocus[it]?.requestFocus() } } }
    val order = dates.flatMap { d -> plans[d].orEmpty().map { Sel(d, it.start) } }
    fun itemOf(k: Sel?): Plan.Item? = k?.let { plans[it.date]?.firstOrNull { p -> p.start == it.start } }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // The score of what shows: the day, or the days side by side.
    val shownPlans = dates.flatMap { plans[it].orEmpty() }
    val score = if (dayView) Plan.score(cur, if (isToday) s.today else null) else Plan.score(shownPlans, null)
    // How the plan covers each day's goals (today from now on; days ahead whole; past days not at all).
    fun goalCover(d: String) = if (d < today) emptyList() else GoalNow.cover(s.rows, d, plans[d].orEmpty(), s.today, if (d == today) nowToday else null)
    val goalWords = if (dayView) remember(date, plans[date], s.rows, s.today, nowToday) { GoalNow.coverWords(goalCover(date)) } else null
    val title = when {
        !dayView -> "Plan ${rangeTitle(dates.first(), dates.last())}"
        isToday -> "Plan today"
        offset == 1 -> "Plan tomorrow"
        else -> "Plan ${dayWords(date, today)}"
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || open != null || pick != null || repath != null || picking) return@onPreviewKeyEvent false
                val a = KeyMap.planAction(e.isCtrlPressed, e.isAltPressed, android.view.KeyEvent.keyCodeToString(e.nativeKeyEvent.keyCode))
                    ?: return@onPreviewKeyEvent false
                val k = cursor ?: selected
                val onBlock = itemOf(k)
                when (a) {
                    "undo" -> undo()
                    "add" -> addNext()
                    "flip" -> { view = PlanGrid.DAY_VIEW; goTo(TimeDates.addDays(today, if (isToday) 1 else 0)) }
                    "rate" -> if (isToday) PlanNav.rate(today) else return@onPreviewKeyEvent false
                    "back" -> goBack()
                    "prevDay" -> shift(-1)
                    "nextDay" -> shift(1)
                    "view" -> { view = VIEWS[(VIEWS.indexOfFirst { it.first == view } + 1) % VIEWS.size].first; cameFrom = null }
                    "next" -> {
                        val i = order.indexOf(k)
                        focusBlock((if (i >= 0) order.getOrNull(i + 1) else order.firstOrNull { k == null || it.date > k.date || (it.date == k.date && it.start > k.start) }) ?: order.firstOrNull())
                    }
                    "prev" -> {
                        val i = order.indexOf(k)
                        focusBlock((if (i >= 0) order.getOrNull(i - 1) else order.lastOrNull { k == null || it.date < k.date || (it.date == k.date && it.start < k.start) }) ?: order.lastOrNull())
                    }
                    else -> { if (onBlock == null || k == null) return@onPreviewKeyEvent false; act(k.date, onBlock, a) }
                }
                true
            }
            .focusRequester(focus).focusable(),
    ) {
        BackRow(
            title, ::goBack,
            subtitle = when {
                !dates.all { it in plans } -> "Reading the daily note"
                score.planned == 0 && dates.any(::canCreate) -> "Nothing planned yet. Hold and drag on the grid to plan"
                score.planned == 0 -> "Nothing planned yet"
                dayView && isToday && score.done > 0 -> "${TimeDates.duration(score.planned)} planned · ${score.percent}% kept"
                score.critical > 0 -> "${TimeDates.duration(score.planned)} planned · ${TimeDates.duration(score.critical)} critical"
                else -> "${TimeDates.duration(score.planned)} planned"
            } + (goalWords?.let { " · $it" } ?: ""),
        )
        DayBar(
            zoom = zs.zoom,
            onZoom = { z -> viewMenu = false; zoomTo(z, viewportH / 2f) },
            label = if (dayView) dayTitle(date, today) else rangeTitle(dates.first(), dates.last()),
            viewLabel = VIEWS.firstOrNull { it.first == view }?.second ?: "Day",
            onPrev = { shift(-1) }, onNext = { shift(1) }, onPickDate = { picking = true },
            onView = { viewMenu = true }, menuOpen = viewMenu, onMenuDismiss = { viewMenu = false },
            views = VIEWS, picked = view, onPickView = { v -> viewMenu = false; view = v; cameFrom = null; selected = null },
        )
        if (!dayView) DayHeaders(dates, today, date) { openDay(it) }
        Box(
            Modifier.weight(1f).onSizeChanged { pageWidth = maxOf(1, it.width) }
                // Two fingers zoom the grid; checked before the swipe below, which a pinch then never starts.
                .pinchZoom(zs, scroll, busy = { drag != null }, onEnd = ::keepZoom)
                // Swipe sideways for the next or last day (or 3 days, or week). The page follows the finger a little.
                .pointerInput(view, date) {
                    var dx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dx = 0f },
                        onDragEnd = {
                            val far = size.width * 0.22f
                            val moved = when {
                                dx < -far -> shift(1)
                                dx > far -> shift(-1)
                                else -> false
                            }
                            if (!moved) ui.launch { slide.animateTo(0f) }
                        },
                        onDragCancel = { ui.launch { slide.animateTo(0f) } },
                    ) { change, amount ->
                        change.consume()
                        dx += amount
                        ui.launch { slide.snapTo(dx * 0.5f) }
                    }
                },
        ) {
            Column(
                Modifier.fillMaxSize().onSizeChanged { viewportH = it.height }
                    .graphicsLayer { translationX = slide.value; alpha = 1f - minOf(0.5f, abs(slide.value) / pageWidth) }
                    .zoomScroll(zs, scroll)
                    .verticalScroll(scroll).padding(horizontal = Space.gutter).navigationBarsPadding().padding(bottom = 112.dp),
            ) {
                // One Fill row: the menu grows from it (Same as yesterday, last weekday, usual day, templates). With a
                // weekday template on an empty day, the row plans it in one tap and the arrow opens the menu.
                val canFill = dates.any { canCreate(it) && it >= today }
                val anyFill = if (dayView) fillOptions.isNotEmpty() || cur.isNotEmpty() else weekOptions.isNotEmpty()
                if (canFill && anyFill && (dayView || dates.all { it in plans })) GroupCard(Modifier.padding(top = Space.s)) {
                    androidx.compose.foundation.layout.Box {
                        val p = preview
                        ListRow(
                            when { p != null -> "Plan it as ${p.name}"; dayView -> "Fill the day"; else -> "Fill these days" },
                            subtitle = when {
                                p != null -> "${templateWords(p)} · shown faintly below"
                                !dayView -> "From your day templates"
                                yFree > 0 -> "Same as $dayName, your usual day or a template"
                                else -> null
                            },
                            icon = if (p != null) Icons.Rounded.Repeat else Icons.Rounded.ContentCopy,
                            onClick = {
                                if (p != null) change(date, DayTemplates.apply(cur, p.blocks, from, false), "${blocks(ghost.size)} from ${p.name}")
                                else fillOpen = true
                            },
                            trailing = {
                                IconButton({ fillOpen = true }, Modifier.size(48.dp)) { Icon(Icons.Rounded.ArrowDropDown, "More ways to fill") }
                            },
                        )
                        FillMenu(
                            open = fillOpen, onDismiss = { fillOpen = false },
                            options = if (dayView) fillOptions else weekOptions,
                            count = { o, replace ->
                                if (dayView) {
                                    if (replace) DayTemplates.apply(cur, o.blocks, from, true).count { it.start >= from } else DayTemplates.adds(cur, o.blocks, from)
                                } else weekChanges(o, replace).entries.sumOf { (d, next) -> if (replace) next.count { it.start >= fromOf(d) } else next.size - plans[d].orEmpty().size }
                            },
                            onPick = { o, replace ->
                                fillOpen = false
                                if (dayView) {
                                    val next = DayTemplates.apply(cur, o.blocks, from, replace)
                                    change(date, next, if (replace) "Replaced with ${o.from}" else "${blocks(next.size - cur.size)} from ${o.from}")
                                } else {
                                    val ch = weekChanges(o, replace)
                                    if (ch.isEmpty()) say.show("No free time for these") else changeAll(ch, "Planned ${ch.size} ${if (ch.size == 1) "day" else "days"} from ${o.from}")
                                }
                            },
                            onSave = if (dayView && cur.isNotEmpty()) ({ fillOpen = false; naming = true }) else null,
                            onManage = { fillOpen = false; onManageTemplates() },
                            replaceLabel = if (dayView) "Replace the day" else "Replace these days",
                        )
                    }
                }
                if (dates.all { it in plans }) {
                    // What you tracked counts too, so the grid reaches your morning's entries on a day with no plan.
                    val doneItems = if (phone.planTracked) tracked.values.flatMap { d -> d.entries.filter { it.min > 0 }.map { Plan.Item(it.start, minOf(it.until, DAY), it.shown, false, false) } } else emptyList()
                    val first = PlanGrid.firstMinute(phone.planDayStart, shownPlans + ghost + doneItems, if (today in dates) nowToday else -1)
                    val last = PlanGrid.lastMinute(phone.planDayEnd, shownPlans + ghost + doneItems, first)
                    PlanGridView(
                        dates = dates, plans = plans, today = today, todayDay = s.today, nowToday = nowToday, rows = s.rows,
                        slot = slot, first = first, last = last, showNow = phone.planNowLine, showTracked = phone.planTracked,
                        // While the path picker is open the new block keeps its place on the grid, so you see where it goes.
                        ghost = if (dayView) ghost else emptyList(),
                        selected = selected, drag = drag ?: pick?.let { k -> GridDrag.Create(k.date, k.start, k.start, minOf(DAY, k.start + k.len)) },
                        scroll = scroll, viewportHeight = viewportH,
                        onDrag = { drag = it; (it as? GridDrag.Move)?.let { m -> selected = Sel(m.from, m.item.start) }; (it as? GridDrag.Resize)?.let { r -> selected = Sel(r.date, r.item.start) } },
                        onDrop = { drag = null; drop(it) },
                        onSlot = ::addAt, onBlock = ::openBlock, onAction = ::act, canCreate = ::canCreate, onTooFar = ::tooFar,
                        onOpenDay = ::openDay,
                        onFocus = { k, on -> if (on) cursor = k else if (cursor == k) cursor = null },
                        focusOf = { k -> blockFocus.getOrPut(k) { FocusRequester() } },
                        onBounds = { k, r -> bounds[k] = r },
                        tracked = if (phone.planTracked) tracked else emptyMap(),
                        onEntry = { e -> selected = null; editingEntry = e },
                        zoom = zs.zoom,
                        onGridTop = { zs.gridTop = it },
                        onZoomTap = { yInView -> zoomTo(GridZoom.doubleTap(zs.zoom), yInView) },
                    )
                }
                // Only with a keyboard plugged in: the page's keys, so none has to be guessed.
                if (hasKeyboard()) Text(
                    KeyMap.plan.joinToString(" · ") { "${it.shown} ${it.what.lowercase()}" },
                    Modifier.padding(top = Space.m, start = Space.xs, end = Space.xs),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // As on the time log and in Hours: from the rate time on, or once rated.
                if (dayView && isToday && (rating != null || nowMin >= s.rateAt)) GroupCard(Modifier.padding(top = Space.m)) {
                    val r = rating
                    ListRow(
                        if (r == null) "Review the day" else "Day rated", icon = Icons.Rounded.Star,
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

    editingEntry?.let { e -> EntrySheet(draftOf(e), say, onClose = { editingEntry = null }) }
    if (picking) {
        val st = rememberDatePickerState(
            initialSelectedDateMillis = utcMillis(date),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = PlanGrid.canPlan(today, ymdOfUtc(utcTimeMillis), ahead)
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = { picking = false; st.selectedDateMillis?.let { goTo(ymdOfUtc(it)) } }) { Text("Open") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { picking = false; goTo(today) }) { Text("Today") }
                    TextButton(onClick = { picking = false }) { Text("Cancel") }
                }
            },
        ) { DatePicker(st) }
    }

    if (naming) {
        val dayLabel = dayTitle(date, today)
        TemplateNameSheet(
            title = "Save as a template", subtitle = "${blocks(cur.size)} from $dayLabel. Apply it to any day from Fill the day.",
            initial = "",
            problem = { DayTemplates.nameProblem(templates, it) },
            onDismiss = { naming = false },
            onSave = { name ->
                naming = false
                keepTemplates(DayTemplates.save(templates, name, cur), "Saved $name")
            },
        )
    }

    pick?.let { k ->
        PathPickerSheet(
            title = "Plan ${if (k.date == today) "" else dayWords(k.date, today) + " "}${Hm.of(k.start)} – ${Hm.of(minOf(DAY, k.start + k.len))}",
            known = s.known,
            recents = remember(s.recents, usual, k) {
                // Goals the plan does not cover yet first, then what you usually do from about then, then the recents.
                GoalNow.suggestFirst((usual.filter { it.start >= k.start - 60 }.map { it.path } + s.next + s.recents).distinctBy { TimePaths.keyOf(it) }, goalCover(k.date))
            },
            rows = s.rows,
            onDismiss = { pick = null },
            onPick = { path, _ ->
                pick = null
                val clean = TimePaths.cleanPath(path)
                if (clean.isEmpty()) return@PathPickerSheet
                val list = plans[k.date].orEmpty()
                // Never joins the block before it, even one of the same path: a new block stays its own block.
                val next = PlanGrid.created(list, clean, k.start, k.len)
                change(k.date, next, "Planned ${leaf(clean)} at ${Hm.of(k.start)}")
                Haptics.start(view0)
                // The new block is held: drag its handles to change its length, or use its bar.
                selected = Sel(k.date, k.start)
            },
        )
    }
    repath?.let { (d, p) ->
        PathPickerSheet(
            title = "Change ${leaf(p.path)}",
            known = s.known, recents = s.recents, rows = s.rows,
            onDismiss = { repath = null },
            onPick = { path, _ ->
                repath = null
                val clean = TimePaths.cleanPath(path)
                if (clean.isNotEmpty()) change(d, PlanGrid.replaced(plans[d].orEmpty(), p, p.copy(path = clean)), "Changed to ${leaf(clean)}")
            },
        )
    }
    open?.let { (d, p0) ->
        // The block as it is now (a change made from the sheet shows in it).
        val list = plans[d].orEmpty()
        val p = list.firstOrNull { it.start == p0.start && it.path == p0.path } ?: p0
        CompositionLocalProvider(LocalSheetOrigin provides origin) {
            BlockSheet(
                p, canStart = d == today,
                goalLine = GoalNow.coverFor(p.path, goalCover(d))?.line,
                onDismiss = { open = null },
                onDone = { act(d, p, "done") },
                onCritical = { act(d, p, "critical") },
                onStart = {
                    Haptics.taskStart(view0)
                    tracker.scope.launch {
                        runCatching { tracker.startWithUndo(p.path) }
                            .onSuccess { u -> if (u != null) say.show("Started ${leaf(p.path)}", "Undo") { tracker.undoStart(u) } }
                            .onFailure { say.show("Could not start it") }
                    }
                },
                onStartAt = { m ->
                    val len = p.end - p.start
                    val start = m.coerceIn(0, DAY - 5)
                    change(d, PlanGrid.replaced(list, p, p.copy(start = start, end = start + len)), "Moved to ${Hm.of(start)}")
                },
                onLength = { len -> change(d, PlanGrid.replaced(list, p, p.copy(end = p.start + len)), "${leaf(p.path)} for ${TimeDates.duration(len)}") },
                onDuplicate = { open = null; act(d, p, "duplicate") },
                onPath = { repath = d to p },
                onRemove = { act(d, p, "remove") },
            )
        }
    }
}

/**
 * The day grid on its own with the real zoom and tracked lane, on data it is given, for the debug Timeline preview.
 * Writes nothing: taps on blocks and slots do nothing, a tracked entry or the dense list only closes.
 */
@Composable
internal fun PlanGridPreview(date: String, plan: List<Plan.Item>, day: Day, rows: Map<String, PathRow>, slot: Int, startZoom: Float) {
    val scroll = rememberScrollState()
    val zs = remember { ZoomState(startZoom) }
    var viewportH by remember { mutableIntStateOf(0) }
    val ui = rememberCoroutineScope()
    val first = PlanGrid.firstMinute(8, plan + day.entries.map { Plan.Item(it.start, it.until, it.shown, false, false) }, -1)
    val last = PlanGrid.lastMinute(14, plan, first)
    Box(Modifier.fillMaxSize().pinchZoom(zs, scroll, busy = { false }, onEnd = {})) {
        Column(
            Modifier.fillMaxSize().onSizeChanged { viewportH = it.height }.zoomScroll(zs, scroll).verticalScroll(scroll)
                .padding(horizontal = Space.gutter).navigationBarsPadding().padding(bottom = 40.dp),
        ) {
            Text("Preview · ${GridZoom.words(zs.zoom)} · pinch or double tap the hours", style = MaterialTheme.typography.labelMedium)
            PlanGridView(
                dates = listOf(date), plans = mapOf(date to plan), today = date, todayDay = day, nowToday = -1, rows = rows,
                slot = slot, first = first, last = last, showNow = false, showTracked = true, ghost = emptyList(),
                selected = null, drag = null, scroll = scroll, viewportHeight = viewportH,
                onDrag = {}, onDrop = {}, onSlot = { _, _ -> }, onBlock = { _, _ -> }, onAction = { _, _, _ -> },
                canCreate = { false }, onTooFar = {}, onOpenDay = {}, onFocus = { _, _ -> },
                focusOf = { FocusRequester() }, onBounds = { _, _ -> },
                tracked = mapOf(date to day), onEntry = {},
                zoom = zs.zoom, onGridTop = { zs.gridTop = it },
                onZoomTap = { y -> ui.launch { zs.zoomTo(GridZoom.doubleTap(zs.zoom), y, scroll) } },
            )
        }
    }
}

/** "Today, picked" between the arrows: the date opens a calendar; the view (Day, 3 days, Week) at the right. */
@Composable
private fun DayBar(
    zoom: Float,
    onZoom: (Float) -> Unit,
    label: String,
    viewLabel: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPickDate: () -> Unit,
    onView: () -> Unit,
    menuOpen: Boolean,
    onMenuDismiss: () -> Unit,
    views: List<Pair<String, String>>,
    picked: String,
    onPickView: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(start = Space.xs, end = Space.gutter, top = Space.xs, bottom = Space.xs),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        IconButton(onPrev, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Back a day") }
        Row(
            Modifier.weight(1f).heightIn(min = 44.dp).clip(CircleShape).background(scheme.surfaceContainerHigh)
                .clickable(onClickLabel = "Pick a date", onClick = onPickDate).padding(horizontal = Space.m),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp), tint = scheme.primary)
            Text(label, Modifier.padding(start = Space.s), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onNext, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "On a day") }
        Box {
            Row(
                Modifier.heightIn(min = 44.dp).clip(CircleShape).background(selectedFill())
                    .clickable(onClickLabel = "Change the view", onClick = onView).padding(start = Space.m, end = Space.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(viewLabel, style = MaterialTheme.typography.titleSmall, color = scheme.primary)
                Icon(Icons.Rounded.ArrowDropDown, null, tint = scheme.primary)
            }
            DropdownMenu(menuOpen, onMenuDismiss) {
                views.forEach { (id, name) ->
                    DropdownMenuItem(
                        text = { Text(name, color = if (id == picked) scheme.primary else scheme.onSurface) },
                        onClick = { onPickView(id) },
                        trailingIcon = if (id == picked) ({ Icon(Icons.Rounded.Check, "Picked", tint = scheme.primary) }) else null,
                    )
                }
                // Zoom sits with the view: the same as a pinch on the grid or a double tap on the hours.
                androidx.compose.material3.HorizontalDivider()
                if (zoom < GridZoom.MAX) DropdownMenuItem(text = { Text("Zoom in") }, onClick = { onZoom(GridZoom.step(zoom, true)) })
                if (zoom > GridZoom.MIN) DropdownMenuItem(text = { Text("Zoom out") }, onClick = { onZoom(GridZoom.step(zoom, false)) })
                if (zoom != 1f) DropdownMenuItem(
                    text = { Text("Reset zoom") }, onClick = { onZoom(1f) },
                    trailingIcon = { Text(GridZoom.words(zoom), color = scheme.onSurfaceVariant) },
                )
            }
        }
    }
}

/** The days side by side: weekday and date, today in the accent; a tap opens that day on its own. */
@Composable
private fun DayHeaders(dates: List<String>, today: String, picked: String, onOpen: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = Space.gutter + HourGutter, end = Space.gutter, bottom = Space.xs)) {
        dates.forEach { d ->
            val ld = TimeDates.parseYmd(d)
            val wd = ld?.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())).orEmpty()
            val isToday = d == today
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(Radius.thumb))
                    .clickable(onClickLabel = "Open ${dayTitle(d, today)}") { onOpen(d) }
                    .semantics(mergeDescendants = true) { contentDescription = dayTitle(d, today) + if (d == picked) ", picked" else "" },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Text(wd, style = MaterialTheme.typography.labelSmall, color = if (isToday) scheme.primary else scheme.onSurfaceVariant, maxLines = 1)
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(if (isToday) scheme.primary else androidx.compose.ui.graphics.Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        (ld?.dayOfMonth ?: 0).toString(), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = Tabular),
                        color = if (isToday) scheme.onPrimary else scheme.onSurface,
                    )
                }
            }
        }
    }
}

/** Everything a gesture on the grid reads, kept fresh without restarting the gesture. */
private class GridInputs(
    val dates: List<String>,
    val plans: Map<String, List<Plan.Item>>,
    val selected: Sel?,
    val first: Int,
    val slot: Int,
    val slotPx: Float,
    val gutterPx: Float,
    val colPx: Float,
    val gridTop: Float,
    val viewportH: Int,
    val bottomZonePx: Float,
    val toolbar: Rect?,
    val dayView: Boolean,
    /** The tracked lane's pieces by date (top to bottom, pixels, as drawn), and the share of a column the lane takes. */
    val lanes: Map<String, List<ClosedFloatingPointRange<Float>>> = emptyMap(),
    val laneShare: Float = 0f,
) {
    /** True when [x], [y] fall on a tracked entry in the lane: its own tap opens it, the grid keeps out. */
    fun inLane(x: Float, y: Float): Boolean {
        val c = col(x) ?: return false
        val ranges = lanes[dates[c]] ?: return false
        if (ranges.isEmpty() || x < gutterPx + colPx * (c + 1 - laneShare)) return false
        return ranges.any { y in it }
    }
    fun y(m: Int) = (m - first) / slot.toFloat() * slotPx
    fun minute(y: Float) = (first + y / slotPx * slot).roundToInt().coerceIn(0, DAY)
    fun exactMinute(y: Float) = (first + y / slotPx * slot).coerceIn(0f, DAY.toFloat())
    fun col(x: Float): Int? = if (x < gutterPx) null else ((x - gutterPx) / colPx).toInt().coerceIn(0, dates.size - 1)
    fun colClamped(x: Float): Int = ((x - gutterPx) / colPx).toInt().coerceIn(0, dates.size - 1)
}

/**
 * The days in slots: the hours down the left, the blocks in their path's colour, and the now line. In the day view a
 * free slot is a tap target of its own, laid out in time order, so Tab and the arrows walk the day.
 *
 * Touch: hold free time and drag to plan over the range; hold a block and drag to move it; a held block shows handles
 * (drag them to change its start or end) and a bar of actions. Near the top or bottom edge the page scrolls by itself.
 */
@Composable
private fun PlanGridView(
    dates: List<String>,
    plans: Map<String, List<Plan.Item>>,
    today: String,
    todayDay: Day?,
    nowToday: Int,
    rows: Map<String, PathRow>,
    slot: Int,
    first: Int,
    last: Int,
    showNow: Boolean,
    showTracked: Boolean,
    ghost: List<Plan.Item>,
    selected: Sel?,
    drag: GridDrag?,
    scroll: ScrollState,
    viewportHeight: Int,
    onDrag: (GridDrag?) -> Unit,
    onDrop: (GridDrag) -> Unit,
    onSlot: (String, Int) -> Unit,
    onBlock: (String, Plan.Item) -> Unit,
    onAction: (String, Plan.Item, String) -> Unit,
    canCreate: (String) -> Boolean,
    onTooFar: () -> Unit,
    onOpenDay: (String) -> Unit,
    onFocus: (Sel, Boolean) -> Unit,
    focusOf: (Sel) -> FocusRequester,
    onBounds: (Sel, Rect) -> Unit,
    tracked: Map<String, Day> = emptyMap(),
    onEntry: (DayEntry) -> Unit = {},
    /** The grid's zoom ([GridZoom]): its height scales by this. */
    zoom: Float = 1f,
    /** Where the grid starts inside the scrolled content, in pixels, so a zoom keeps the minute under the fingers. */
    onGridTop: (Float) -> Unit = {},
    /** A double tap on the hours, with its place down the viewport in pixels. */
    onZoomTap: ((Float) -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val view = androidx.compose.ui.platform.LocalView.current
    val ui = rememberCoroutineScope()
    val n = dates.size
    val dayView = n == 1
    val slotH = slotHeight(slot, density.fontScale) * zoom
    val slots = (PlanGrid.floorTo(first, slot) until last step slot).toList()
    fun y(m: Int): Dp = slotH * ((m - first) / slot.toFloat())
    val total = slotH * ((last - first) / slot.toFloat())
    val nowMin = if (today in dates) nowToday else -1

    // Where the page opens: an hour before now (or the first block), so what is next is in sight. Scrolled to once.
    val anchor = if (nowMin >= 0) maxOf(first, nowMin - 60) else dates.flatMap { plans[it].orEmpty() }.minOfOrNull { maxOf(first, it.start - slot) } ?: first
    var top by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(top != null) { top?.let { scroll.scrollTo((it + with(density) { y(anchor).toPx() }).toInt()) } }
    // Another day keeps the scroll, unless none of its blocks would be in sight: then it goes to its first block.
    var shownFirst by remember { mutableStateOf(dates.first()) }
    LaunchedEffect(dates.first()) {
        if (shownFirst == dates.first()) return@LaunchedEffect
        shownFirst = dates.first()
        val t = top ?: return@LaunchedEffect
        val items = dates.flatMap { plans[it].orEmpty() }
        if (items.isEmpty()) return@LaunchedEffect
        with(density) {
            val visTop = scroll.value - t
            val visBottom = visTop + viewportHeight - 120.dp.toPx()
            val seen = items.any { y(it.end).toPx() > visTop && y(it.start).toPx() < visBottom }
            if (!seen) scroll.animateScrollTo((t + y(maxOf(first, items.minOf { it.start } - 30)).toPx()).toInt())
        }
    }
    var toolbarRect by remember { mutableStateOf<Rect?>(null) }

    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(top = Space.m).height(total)
            .onGloballyPositioned { top = it.positionInParent().y; onGridTop(it.positionInParent().y) },
    ) {
        val gridW = maxWidth
        val colW = (gridW - HourGutter) / n
        // The tracked lane of each day, laid out so short entries never cover each other ([TimelineLayout]).
        val fontUp = density.fontScale.coerceIn(1f, 1.5f)
        val lanes = remember(tracked, first, last, slotH, slot, density) {
            with(density) {
                val metrics = TimelineLayout.Metrics(
                    first = first, pxPerMin = slotH.toPx() / slot, minPx = 3.dp.toPx(),
                    namePx = 16.dp.toPx() * fontUp, notePx = 42.dp.toPx() * fontUp,
                )
                tracked.mapValues { (_, day) ->
                    val done = day.entries.filter { it.until > first && it.start < last && it.min > 0 }
                    done to TimelineLayout.place(done.map { TimelineLayout.Span(maxOf(it.start, first), minOf(it.until, last)) }, metrics)
                }.filterValues { it.first.isNotEmpty() }
            }
        }
        var denseList by remember { mutableStateOf<List<DayEntry>?>(null) }
        val denseOrigin = rememberSheetOrigin()
        val inputs = with(density) {
            GridInputs(
                dates, plans, selected, first, slot, slotH.toPx(), HourGutter.toPx(), colW.toPx(), top ?: 0f, viewportHeight,
                120.dp.toPx(), toolbarRect, dayView,
                lanes = lanes.mapValues { (_, l) -> l.second.map { it.top..it.bottom } },
                laneShare = if (dayView) 0.34f else 0.3f,
            )
        }
        val latest = rememberUpdatedState(inputs)
        val dragNow = rememberUpdatedState(drag)
        val cbDrag = rememberUpdatedState(onDrag)
        val cbDrop = rememberUpdatedState(onDrop)
        val cbSlot = rememberUpdatedState(onSlot)
        val cbCan = rememberUpdatedState(canCreate)
        val cbFar = rememberUpdatedState(onTooFar)
        val lineColour = scheme.outlineVariant

        Box(
            Modifier.fillMaxSize()
                // The slot lines and, side by side, a line between the days: drawn, not laid out.
                .drawBehind {
                    val gx = HourGutter.toPx()
                    for (m in slots) {
                        val yy = (m - first) / slot.toFloat() * slotH.toPx()
                        drawLine(lineColour.copy(alpha = if (m % 60 == 0) 0.7f else 0.3f), Offset(gx, yy), Offset(size.width, yy), 1.dp.toPx())
                    }
                    if (n > 1) for (i in 1 until n) {
                        val x = gx + colW.toPx() * i
                        drawLine(lineColour.copy(alpha = 0.4f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                    }
                }
                .pointerInput(Unit) { gridGestures(latest, dragNow, cbDrag, cbDrop, cbSlot, cbCan, cbFar, scroll, view, ui) },
        ) {
            // The hours down the left.
            for (m in slots) if (m % 60 == 0) Text(
                Hm.short(m),
                Modifier.width(HourGutter).offset(y = y(m) - 8.dp),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = Tabular), color = scheme.onSurfaceVariant,
            )
            // Double tap the hours to zoom in (1x, 2x, 4x, then back), as a calendar's day view does.
            val zoomTap = rememberUpdatedState(onZoomTap)
            if (onZoomTap != null) Box(
                Modifier.width(HourGutter).fillMaxHeight().pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { pos -> zoomTap.value?.invoke((top ?: 0f) + pos.y - scroll.value) })
                },
            )
            // A weekday template on an empty day: faint outlines under everything, for a look only (taps go to the slots).
            for (g in ghost) {
                if (g.end <= first || g.start >= last) continue
                val c = pathColour(g.path, rows)
                Box(
                    Modifier.offset(x = HourGutter, y = y(maxOf(g.start, first)) + 1.dp).width(colW)
                        .height(y(minOf(g.end, last)) - y(maxOf(g.start, first)) - 2.dp)
                        .clip(RoundedCornerShape(Radius.thumb)).background(c.copy(alpha = 0.08f))
                        .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(Radius.thumb)).padding(horizontal = Space.s, vertical = 2.dp),
                ) {
                    Text(
                        leaf(g.path), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            dates.forEachIndexed { i, d ->
                val plan = plans[d].orEmpty()
                val x = HourGutter + colW * i
                val dayOf = if (d == today) todayDay else null
                val nowHere = if (d == today) nowToday else -1
                // The tracked lane on the right of the day, when it has entries; the plan keeps the rest.
                val lane = lanes[d]
                val laneW = if (lane == null) 0.dp else if (dayView) colW * 0.34f else colW * 0.3f
                val planW = colW - laneW
                if (lane != null) {
                    val (done, pieces) = lane
                    for (piece in pieces) with(density) {
                        val w = laneW / piece.cols
                        val px = x + planW + w * piece.col
                        val pTop = piece.top.toDp()
                        // A sliver keeps a hairline gap under it only when it is tall enough to spare one.
                        val pH = (piece.bottom - piece.top).toDp()
                        val gap = if (pH >= 6.dp) 1.dp else 0.dp
                        when (piece) {
                            is TimelineLayout.Piece.Single -> {
                                val e = done[piece.index]
                                TrackedBlock(e, rows, Modifier.offset(x = px + 1.dp, y = pTop + gap).width(w - 2.dp).height(pH - gap * 2), wide = dayView, label = piece.label) { onEntry(e) }
                            }
                            is TimelineLayout.Piece.Dense -> {
                                val es = piece.indices.map { done[it] }
                                DenseBlock(
                                    es, piece.slivers.map { sl -> Triple(done[sl.index], (sl.top - piece.top).toDp(), (sl.bottom - piece.top).toDp()) }, rows,
                                    label = piece.label && dayView && w >= 56.dp,
                                    modifier = Modifier.offset(x = px + 1.dp, y = pTop).width(w - 2.dp).height(pH),
                                ) { list, b -> denseOrigin.bounds = b; denseList = list }
                            }
                        }
                    }
                }
                if (dayView) {
                    for (m in slots) {
                        val covered = plan.any { it.start < m + slot && it.end > m }
                        if (!covered) Box(
                            Modifier.offset(x = x, y = y(m)).width(planW).height(slotH).clip(RoundedCornerShape(Radius.thumb))
                                .onFocusChanged { onFocus(Sel(d, m), it.isFocused) }
                                .clickable(onClickLabel = "Plan ${Hm.of(m)}") { onSlot(d, m) }
                                .semantics { contentDescription = "${Hm.of(m)}, free. Hold and drag to plan a longer block" },
                        )
                        // The blocks that start in this slot, right after it, so the keyboard meets them in time order.
                        for (p in plan.filter { it.start >= m && it.start < m + slot }) {
                            BlockAt(d, p, i, x, planW, ::y, slotH, slot, last, dayOf, nowHere, rows, true, showTracked, selected, drag, onBlock, onAction, onFocus, focusOf, onBounds)
                        }
                    }
                    // Blocks before the first slot line (never, as the grid starts at the earliest block) are safe anyway.
                } else {
                    // A day's column for TalkBack: a double tap opens it on its own.
                    Box(
                        Modifier.offset(x = x).width(colW).fillMaxHeight()
                            .semantics { contentDescription = "${dayTitle(d, today)}, ${blocks(plan.size)}"; onClick(label = "Open this day") { onOpenDay(d); true } },
                    )
                    for (p in plan) BlockAt(d, p, i, x, planW, ::y, slotH, slot, last, dayOf, nowHere, rows, false, showTracked, selected, drag, onBlock, onAction, onFocus, focusOf, onBounds)
                }
                if (showNow && nowHere in first until last) {
                    Row(Modifier.offset(x = x - 4.dp, y = y(nowHere) - 4.dp).width(colW + 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(scheme.primary))
                        Box(Modifier.weight(1f).height(2.dp).background(scheme.primary))
                    }
                }
            }

            // What a drag shows: the new block's range, or the block where it will land.
            when (val g = drag) {
                is GridDrag.Create -> {
                    val i = dates.indexOf(g.date).coerceAtLeast(0)
                    Box(
                        Modifier.offset(x = HourGutter + colW * i, y = y(g.start) + 1.dp).width(colW).height(y(g.end) - y(g.start) - 2.dp)
                            .clip(RoundedCornerShape(Radius.thumb)).background(scheme.primary.copy(alpha = 0.18f))
                            .border(2.dp, scheme.primary, RoundedCornerShape(Radius.thumb)).padding(horizontal = Space.s, vertical = 2.dp),
                    ) {
                        Text(
                            if (dayView) "New block · ${Hm.of(g.start)} – ${Hm.of(g.end)} · ${TimeDates.duration(g.end - g.start)}" else Hm.of(g.start),
                            style = MaterialTheme.typography.labelMedium, color = scheme.primary, maxLines = 2,
                        )
                    }
                }
                is GridDrag.Move -> {
                    val i = dates.indexOf(g.to).coerceAtLeast(0)
                    val len = g.item.end - g.item.start
                    val p = g.item.copy(start = g.start, end = g.start + len)
                    PlanBlock(
                        p, null, -1, rows, compact = !dayView, showTracked = false, selected = true, lifted = true,
                        modifier = Modifier.offset(x = HourGutter + colW * i, y = y(p.start) + 1.dp).width(colW)
                            .height(slotH * ((minOf(p.end, last) - p.start) / slot.toFloat()) - 2.dp),
                    ) {}
                }
                is GridDrag.Resize -> {
                    val i = dates.indexOf(g.date).coerceAtLeast(0)
                    val p = g.now
                    PlanBlock(
                        p, null, -1, rows, compact = !dayView, showTracked = false, selected = true, lifted = true,
                        modifier = Modifier.offset(x = HourGutter + colW * i, y = y(p.start) + 1.dp).width(colW)
                            .height(slotH * ((minOf(p.end, last) - p.start) / slot.toFloat()) - 2.dp),
                    ) {}
                }
                null -> {}
            }

            // The held block's bar: Done, Critical, Copy, Take out, More. Above it, or below when it is at the top.
            val heldItem = selected?.let { k -> plans[k.date]?.firstOrNull { it.start == k.start } }
            if (selected != null && heldItem != null && drag == null) {
                val i = dates.indexOf(selected.date)
                if (i >= 0) {
                    val barW = 48.dp * 5 + 8.dp
                    val barH = 52.dp
                    val bx = (HourGutter + colW * i + colW / 2 - barW / 2).coerceIn(0.dp, maxOf(0.dp, gridW - barW))
                    // Above the block when that is in sight, else below it, else pinned to the top of what shows.
                    val gap = 6.dp
                    Surface(
                        Modifier.offset {
                            val visTop = scroll.value - (top ?: 0f)
                            val visBottom = visTop + viewportHeight - 120.dp.toPx()
                            val above = y(heldItem.start).toPx() - barH.toPx() - gap.toPx()
                            val below = y(minOf(heldItem.end, last)).toPx() + gap.toPx()
                            val yy = when {
                                above >= visTop -> above
                                below + barH.toPx() <= visBottom && below >= visTop -> below
                                else -> visTop + gap.toPx()
                            }
                            androidx.compose.ui.unit.IntOffset(bx.roundToPx(), yy.roundToInt())
                        }.width(barW).height(barH)
                            .onGloballyPositioned { c -> toolbarRect = Rect(c.positionInParent(), androidx.compose.ui.geometry.Size(c.size.width.toFloat(), c.size.height.toFloat())) },
                        shape = CircleShape, color = scheme.surfaceContainerHighest, shadowElevation = 6.dp,
                    ) {
                        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            val d = selected.date
                            IconButton({ onAction(d, heldItem, "done") }, Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.Check, if (heldItem.done) "Not done" else "Done", tint = if (heldItem.done) scheme.primary else scheme.onSurface)
                            }
                            IconButton({ onAction(d, heldItem, "critical") }, Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.Flag, if (heldItem.critical) "Not critical" else "Critical", tint = if (heldItem.critical) scheme.error else scheme.onSurface)
                            }
                            IconButton({ onAction(d, heldItem, "duplicate") }, Modifier.size(48.dp)) { Icon(Icons.Rounded.ContentCopy, "Copy after it") }
                            IconButton({ onAction(d, heldItem, "remove") }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Delete, "Take out", tint = scheme.error) }
                            IconButton({ onAction(d, heldItem, "open") }, Modifier.size(48.dp)) { Icon(Icons.Rounded.MoreHoriz, "More") }
                        }
                    }
                }
            } else if (toolbarRect != null) toolbarRect = null
        }
        denseList?.let { list ->
            DenseSheet(list, rows, denseOrigin, onDismiss = { denseList = null }) { e -> denseList = null; onEntry(e) }
        }
    }
}

/**
 * One tracked entry in the Plan page's tracked lane. Its details show on it: the note's first words when the block
 * is tall and wide enough, else a small dot in its corner. A tap opens the entry on its note and tags.
 */
@Composable
private fun TrackedBlock(e: DayEntry, rows: Map<String, PathRow>, modifier: Modifier, wide: Boolean, label: TimelineLayout.Label, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colour = pathColour(e.shown, rows)
    val has = Details.has(e.note)
    val words = Tags.words(e.note).ifBlank { Tags.inNote(e.note).joinToString(" ") { "#$it" } }
    val shape = RoundedCornerShape(Radius.thumb)
    val said = "Tracked ${leaf(e.shown)}, ${Hm.of(e.start)} to ${if (e.running) "now" else Hm.of(e.until)}" +
        if (has) ", $words" else ", no details"
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier.clip(shape).background(colour.copy(alpha = if (e.running) 0.55f else 0.4f).compositeOver(scheme.surfaceContainer))
            .clickable(onClickLabel = if (has) "Change details" else "Add details", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = said },
    ) {
        val h = maxHeight
        // The name only when it fits (the layout says so), the note only with room for a line of it.
        val roomy = wide && label != TimelineLayout.Label.NONE && maxWidth >= 56.dp
        val noted = roomy && label == TimelineLayout.Label.NAME_AND_NOTE
        if (roomy) Column(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
            Text(leaf(e.shown), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp), color = scheme.onSurface)
            if (has && noted) Text(
                words, maxLines = ((h.value - 16f) / 12f).toInt().coerceIn(1, 4), overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp), color = scheme.onSurfaceVariant,
            )
        }
        // No room for words: a dot in the corner says it has details.
        if (has && !noted && h >= 8.dp) Box(
            Modifier.align(Alignment.TopEnd).padding(2.dp).size(minOf(6.dp, h - 4.dp)).clip(CircleShape).background(scheme.onSurface.copy(alpha = 0.75f)),
        )
    }
}

/** One block placed on the grid, faded while it is being dragged (its new place shows on top). */
@Composable
private fun BlockAt(
    d: String, p: Plan.Item, i: Int, x: Dp, colW: Dp, y: (Int) -> Dp, slotH: Dp, slot: Int, last: Int,
    day: Day?, nowMin: Int, rows: Map<String, PathRow>, full: Boolean, showTracked: Boolean,
    selected: Sel?, drag: GridDrag?,
    onBlock: (String, Plan.Item) -> Unit, onAction: (String, Plan.Item, String) -> Unit,
    onFocus: (Sel, Boolean) -> Unit, focusOf: (Sel) -> FocusRequester, onBounds: (Sel, Rect) -> Unit,
) {
    val k = Sel(d, p.start)
    val dragging = when (drag) {
        is GridDrag.Move -> drag.from == d && drag.item == p
        is GridDrag.Resize -> drag.date == d && drag.item == p
        else -> false
    }
    val actions = buildList {
        add(CustomAccessibilityAction("Move earlier") { onAction(d, p, "earlier"); true })
        add(CustomAccessibilityAction("Move later") { onAction(d, p, "later"); true })
        add(CustomAccessibilityAction("Longer") { onAction(d, p, "longer"); true })
        if (p.end - p.start > slot) add(CustomAccessibilityAction("Shorter") { onAction(d, p, "shorter"); true })
        add(CustomAccessibilityAction("Move to the day before") { onAction(d, p, "prevDay"); true })
        add(CustomAccessibilityAction("Move to the next day") { onAction(d, p, "nextDay"); true })
        add(CustomAccessibilityAction(if (p.done) "Not done" else "Done") { onAction(d, p, "done"); true })
        add(CustomAccessibilityAction(if (p.critical) "Not critical" else "Critical") { onAction(d, p, "critical"); true })
        add(CustomAccessibilityAction("Copy after it") { onAction(d, p, "duplicate"); true })
        add(CustomAccessibilityAction("Take out") { onAction(d, p, "remove"); true })
    }
    // The wake alarm's block (Settings › Alarm) wears a small alarm mark by its time.
    val wake = WakeUi.alarmFor(d, p.start)
    // Today's block with daily tasks under its path: a thin line along its top, 2 of 3 done.
    val ts by (LocalContext.current.applicationContext as ObsiTimeApp).tracker.state.collectAsState()
    val tasks = if (d == ts.today?.date) remember(ts.todayTasks, p.path) { Pyramid.blockProgress(ts.todayTasks, p.path) } else null
    PlanBlock(
        p, day, nowMin, rows, compact = !full, showTracked = showTracked, selected = selected == k, lifted = false, faded = dragging,
        actions = actions, alarm = wake, tasks = tasks,
        modifier = Modifier.offset(x = x, y = y(p.start) + 1.dp).width(colW)
            .height(maxOf(slotH * ((minOf(p.end, last) - p.start) / slot.toFloat()) - 2.dp, 12.dp))
            .onGloballyPositioned { onBounds(k, it.boundsInWindow()) }
            .focusRequester(focusOf(k)).onFocusChanged { onFocus(k, it.isFocused) },
    ) { onBlock(d, p) }
}

/**
 * The grid's own touch handling, on the Initial pass so it sees a press before the slots, the blocks and the page's
 * scroll do. A quick tap passes on to them; a hold (or, on the held block, a drag) becomes a gesture of its own and
 * takes every move until the finger lifts.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.gridGestures(
    latest: androidx.compose.runtime.State<GridInputs>,
    dragNow: androidx.compose.runtime.State<GridDrag?>,
    onDrag: androidx.compose.runtime.State<(GridDrag?) -> Unit>,
    onDrop: androidx.compose.runtime.State<(GridDrag) -> Unit>,
    onSlot: androidx.compose.runtime.State<(String, Int) -> Unit>,
    canCreate: androidx.compose.runtime.State<(String) -> Boolean>,
    onTooFar: androidx.compose.runtime.State<() -> Unit>,
    scroll: ScrollState,
    view: android.view.View,
    ui: kotlinx.coroutines.CoroutineScope,
) {
    val slop = viewConfiguration.touchSlop
    val holdMs = viewConfiguration.longPressTimeoutMillis
    val handleZone = 22.dp.toPx()
    val edge = 64.dp.toPx()
    awaitEachGesture {
        val g = latest.value
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val p0 = down.position
        if (g.toolbar?.contains(p0) == true) return@awaitEachGesture
        if (g.inLane(p0.x, p0.y)) return@awaitEachGesture
        val col = g.col(p0.x) ?: return@awaitEachGesture
        val d = g.dates[col]
        val m0 = g.minute(p0.y)
        val plan = g.plans[d].orEmpty()
        val held = g.selected?.takeIf { it.date == d }?.let { k -> plan.firstOrNull { it.start == k.start } }
        // Only the held block has handles, and only inside it: free time touching its end is always a new block.
        val press = PlanGrid.pressAt(plan, held, g.exactMinute(p0.y), handleZone / g.slotPx * g.slot)
        val hit = when (press) { is PlanGrid.Press.Body -> press.item; is PlanGrid.Press.Edge -> press.item; else -> null }
        val handleTop: Boolean? = (press as? PlanGrid.Press.Edge)?.top
        val immediate = handleTop != null || (hit != null && hit == held)
        if (immediate) {
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                // A second finger is a pinch (the page zooms): no drag.
                if (ev.changes.count { it.pressed } > 1) return@awaitEachGesture
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (!ch.pressed) return@awaitEachGesture // a tap: the block opens as always
                if ((ch.position - p0).getDistance() > slop) { ch.consume(); break }
            }
        } else {
            var tapped = false
            var pinched = false
            val result = withTimeoutOrNull(holdMs) {
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    if (ev.changes.count { it.pressed } > 1) { pinched = true; return@withTimeoutOrNull false }
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                    if (!ch.pressed) { tapped = (ch.position - p0).getDistance() <= slop; return@withTimeoutOrNull false }
                    if ((ch.position - p0).getDistance() > slop) return@withTimeoutOrNull false
                }
                @Suppress("UNREACHABLE_CODE") false
            }
            if (pinched) return@awaitEachGesture
            if (result != null) {
                // Side by side there are no slot targets: a tap on free time plans there.
                if (tapped && !g.dayView && hit == null) onSlot.value(d, PlanGrid.floorTo(m0, g.slot))
                return@awaitEachGesture
            }
        }
        var mode: GridDrag = when {
            handleTop != null && held != null -> GridDrag.Resize(d, held, handleTop, held)
            hit != null -> GridDrag.Move(d, d, hit, grab = m0 - hit.start, start = hit.start)
            else -> {
                if (!canCreate.value(d)) { onTooFar.value(); consumeUntilUp(down.id); return@awaitEachGesture }
                val a = g.exactMinute(p0.y).toInt()
                val r = PlanGrid.createIn(plan, a, a, g.slot)
                if (r == null) { consumeUntilUp(down.id); return@awaitEachGesture }
                GridDrag.Create(d, a, r.first, r.last + 1)
            }
        }
        if (immediate) Haptics.snap(view) else Haptics.hold(view)
        onDrag.value(mode)
        var last = p0
        var scrollAt = scroll.value
        var blocked = false
        fun recompute() {
            val gi = latest.value
            val yEff = last.y + (scroll.value - scrollAt)
            val m = gi.minute(yEff)
            val next: GridDrag = when (val c = mode) {
                is GridDrag.Create -> PlanGrid.createIn(gi.plans[c.date].orEmpty(), c.anchor, m, gi.slot)?.let { r -> c.copy(start = r.first, end = r.last + 1) } ?: c
                is GridDrag.Move -> c.copy(to = gi.dates[gi.colClamped(last.x)], start = PlanGrid.movedStart(c.item, m, c.grab, gi.slot))
                is GridDrag.Resize -> c.copy(now = PlanGrid.resized(c.item, c.top, m, gi.slot))
            }
            // A new block that reaches the next one stops there with a firmer tick, once, so the stop is felt.
            (mode as? GridDrag.Create)?.let { c ->
                val nowBlocked = PlanGrid.createBlocked(gi.plans[c.date].orEmpty(), c.anchor, m, gi.slot)
                if (nowBlocked && !blocked) Haptics.no(view)
                blocked = nowBlocked
            }
            if (next != mode) { mode = next; Haptics.snap(view); onDrag.value(next) }
        }
        // Near the top or bottom of what shows, the page scrolls by itself, faster the closer the finger.
        var job: Job? = null
        job = ui.launch {
            while (isActive) {
                val gi = latest.value
                val yEff = last.y + (scroll.value - scrollAt)
                val inView = gi.gridTop + yEff - scroll.value
                val bottom = gi.viewportH - gi.bottomZonePx
                val speed = when {
                    inView < edge -> -(edge - inView) / edge * 28f
                    inView > bottom - edge && gi.viewportH > 0 -> (inView - (bottom - edge)) / edge * 28f
                    else -> 0f
                }
                if (speed != 0f) { scroll.scrollBy(speed.coerceIn(-40f, 40f)); recompute() }
                delay(16)
            }
        }
        var dropped = false
        try {
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                ev.changes.forEach { it.consume() }
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (!ch.pressed) { dropped = true; break }
                last = ch.position
                scrollAt = scroll.value
                recompute()
            }
        } finally {
            job.cancel()
            if (dropped) onDrop.value(mode) else onDrag.value(null)
        }
    }
}

/** Takes every move of a press until it lifts, so nothing under it acts on a refused hold. */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.consumeUntilUp(id: androidx.compose.ui.input.pointer.PointerId) {
    while (true) {
        val ev = awaitPointerEvent(PointerEventPass.Initial)
        ev.changes.forEach { it.consume() }
        val ch = ev.changes.firstOrNull { it.id == id } ?: return
        if (!ch.pressed) return
    }
}

/** "Good" or "★4", as the rating scale shows it. */
fun ratingWords(r: Int, scale: String): String = if (scale == "faces") faceName(r).orEmpty() else "★$r"

/**
 * One block: its colour down the left, the path and its time, marks for critical and done, and a thin bar of how
 * much of it you tracked. Narrow ([compact], side by side): the colour and the name only. Held: a ring and handles.
 */
@Composable
private fun PlanBlock(
    p: Plan.Item,
    day: Day?,
    nowMin: Int,
    rows: Map<String, PathRow>,
    compact: Boolean,
    showTracked: Boolean,
    selected: Boolean,
    lifted: Boolean,
    modifier: Modifier,
    faded: Boolean = false,
    actions: List<CustomAccessibilityAction> = emptyList(),
    alarm: String? = null,
    tasks: Pair<Int, Int>? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // A ring when the keyboard is on it, so J, K and Tab show where they landed.
    var focused by remember { mutableStateOf(false) }
    val colour = pathColour(p.path, rows).let { c -> if (OffClock.current.isOff(p.path)) c.copy(alpha = OffClock.QUIET).compositeOver(scheme.surfaceContainer) else c }
    val len = p.end - p.start
    val kept = minOf(len, Plan.doneMinutes(p, day))
    val past = nowMin >= 0 && p.end <= nowMin
    val time = if (day != null && (past || kept > 0)) "${span(p)} · ${TimeDates.duration(kept)} of ${TimeDates.duration(len)}" else "${span(p)} · ${TimeDates.duration(len)}"
    val said = "${leaf(p.path)}, $time" + (if (p.critical) ", critical" else "") + (if (p.done) ", done" else "") + (alarm?.let { ", alarm at $it" } ?: "") +
        (tasks?.let { (a, b) -> ", $a of $b daily tasks done" } ?: "") +
        (if (selected) ". Drag to move, drag the top or bottom edge to change the time" else ". Hold and drag to move")
    val shape = RoundedCornerShape(Radius.thumb)
    Box(modifier.graphicsLayer { alpha = if (faded) 0.35f else 1f }) {
        Row(
            Modifier.fillMaxSize().onFocusChanged { focused = it.isFocused }
                .then(if (lifted) Modifier.shadow(8.dp, shape) else Modifier)
                .clip(shape)
                .then(
                    when {
                        focused || selected -> Modifier.border(2.dp, scheme.primary, shape)
                        // Side by side there is no room for the flag: a critical block wears a red edge instead.
                        compact && p.critical -> Modifier.border(1.5.dp, scheme.error, shape)
                        else -> Modifier
                    },
                )
                .background(colour.copy(alpha = if (lifted) 0.4f else if (past || p.done) 0.12f else 0.22f).compositeOver(scheme.surfaceContainer))
                .clickable(onClickLabel = "Change ${leaf(p.path)}", onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = said; if (actions.isNotEmpty()) customActions = actions },
            verticalAlignment = if (compact) Alignment.Top else Alignment.CenterVertically,
        ) {
            Box(Modifier.width(if (compact) 3.dp else 4.dp).fillMaxHeight().background(colour))
            if (compact) {
                Column(Modifier.weight(1f).padding(horizontal = 3.dp, vertical = 2.dp)) {
                    Text(
                        leaf(p.path), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp), color = if (p.done) scheme.onSurfaceVariant else scheme.onSurface,
                    )
                    if (len > 30) Row(verticalAlignment = Alignment.CenterVertically) {
                        if (alarm != null) AlarmMark(10.dp)
                        Text(
                            Hm.of(p.start), maxLines = 1,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp, fontFeatureSettings = Tabular), color = scheme.onSurfaceVariant,
                        )
                    } else if (alarm != null) AlarmMark(10.dp)
                }
            } else {
                Column(Modifier.weight(1f).padding(horizontal = Space.m, vertical = 2.dp)) {
                    // One line when two would not fit: a short block, or an hour at a big font.
                    if (len <= 30 || (len < 60 && LocalDensity.current.fontScale > 1.3f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (alarm != null) AlarmMark(14.dp)
                            Text(
                                "${leaf(p.path)} · ${Hm.of(p.start)}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall, color = if (p.done) scheme.onSurfaceVariant else scheme.onSurface,
                            )
                        }
                    } else {
                        Text(leaf(p.path), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium), color = if (p.done) scheme.onSurfaceVariant else scheme.onSurface)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (alarm != null) AlarmMark(14.dp)
                            Text((alarm?.let { "Alarm $it · " } ?: "") + time, maxLines = 1, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = Tabular), color = scheme.onSurfaceVariant)
                        }
                    }
                }
                if (p.critical) Icon(Icons.Rounded.Flag, null, Modifier.padding(end = Space.s).size(18.dp), tint = scheme.error)
                if (p.done) Icon(Icons.Rounded.Check, null, Modifier.padding(end = Space.m).size(18.dp), tint = scheme.primary)
            }
        }
        // Its daily tasks, along the top edge: thin, so it never competes with the tracked bar below.
        if (tasks != null && tasks.second > 0) {
            Box(
                Modifier.align(Alignment.TopStart).padding(start = 4.dp, end = 2.dp, top = 1.dp)
                    .fillMaxWidth(tasks.first / tasks.second.toFloat()).height(2.dp).clip(CircleShape).background(scheme.primary),
            )
        }
        // How much of it you tracked, along the bottom edge.
        if (showTracked && day != null && kept > 0 && len > 0) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(start = 4.dp, end = 2.dp, bottom = 2.dp)
                    .fillMaxWidth(kept / len.toFloat()).height(3.dp).clip(CircleShape).background(colour),
            )
        }
        // The held block's handles, inside its edges (where a press grabs them): the top one moves its start, the bottom its end.
        if (selected && !lifted) {
            Box(
                Modifier.align(Alignment.TopCenter).offset(y = 2.dp).size(width = 28.dp, height = 12.dp).clip(CircleShape)
                    .background(scheme.surface).border(2.dp, scheme.primary, CircleShape),
            )
            Box(
                Modifier.align(Alignment.BottomCenter).offset(y = (-2).dp).size(width = 28.dp, height = 12.dp).clip(CircleShape)
                    .background(scheme.surface).border(2.dp, scheme.primary, CircleShape),
            )
        }
    }
}

/** A block's sheet: Done, Critical and Start as tiles; its start time, length and path; copy it; take it out. */
@Composable
private fun BlockSheet(
    p: Plan.Item,
    canStart: Boolean,
    /** "Goal 1h a day · 30m more to plan": how the day's plan covers this path's goal. */
    goalLine: String? = null,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
    onCritical: () -> Unit,
    onStart: () -> Unit,
    onStartAt: (Int) -> Unit,
    onLength: (Int) -> Unit,
    onDuplicate: () -> Unit,
    onPath: () -> Unit,
    onRemove: () -> Unit,
) {
    val len = p.end - p.start
    HoldSheet(
        title = leaf(p.path),
        subtitle = "${span(p)} · ${TimeDates.duration(len)}" + (goalLine?.let { "\n$it" } ?: ""),
        tiles = listOfNotNull(
            HoldTile("Done", Icons.Rounded.Check, on = p.done, run = onDone),
            HoldTile("Critical", Icons.Rounded.Flag, on = p.critical, run = onCritical),
            if (canStart) HoldTile("Start", Icons.Rounded.PlayArrow, run = onStart) else null,
        ),
        rows = listOf(
            HoldRow("Start time", Icons.Rounded.Schedule, value = Hm.of(p.start), step = "start"),
            HoldRow("Length", Icons.Rounded.Timelapse, value = TimeDates.duration(len), step = "length"),
            HoldRow("Change path", Icons.Rounded.Edit, run = onPath),
            HoldRow("Copy after it", Icons.Rounded.ContentCopy, run = onDuplicate),
            HoldRow("Take out of the plan", Icons.Rounded.Delete, danger = true, run = onRemove),
        ),
        onDismiss = onDismiss,
        steps = { step, back, close ->
            when (step) {
                "start" -> ClockStep("Start time", p.start, onBack = back, caption = leaf(p.path)) { m, _ -> onStartAt(m); close() }
                "length" -> Column(Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    SheetHeader("Length", subtitle = leaf(p.path), onBack = back)
                    GroupCard {
                        (PlanGrid.LENGTHS + listOf(150, 180, 240) + len).distinct().sorted().forEach { l ->
                            ListRow(
                                TimeDates.duration(l), value = "until ${Hm.of(p.start + l)}",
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
    // Today's time goals, as in Hours' Today pane: one tap from being worked on.
    val week = rememberWeekSoFar(s.today)
    val goals = remember(s.rows, s.today, week, s.counts) { GoalNow.all(s.rows, s.today, week, s.counts).filter { !it.count } }
    // The pyramid's part: the one thing (asked in the morning), funnel counts and today's daily tasks.
    val pyramid = s.oneThing.isSet || Pyramid.asksOneThing(nowMinute, s.aims.size, s.tasks.size, s.yesterdayThing.isSet, false) || s.tryNext.isNotBlank() || s.funnels.isNotEmpty() || s.todayTasks.isNotEmpty()
    if (s.plan.isEmpty() && s.counts.isEmpty() && goals.isEmpty() && !rateDue && !pyramid) return
    GroupCard(Modifier.padding(vertical = Space.xs)) {
        OneThingRows(say, nowMinute)
        if (s.plan.isNotEmpty()) {
            val at = Plan.at(s.plan, nowMinute)
            val sc = Plan.score(s.plan, s.today)
            ListRow(
                "Plan",
                subtitle = when {
                    at == null && s.plan.all { it.done } -> "Every block ticked. Tap to plan more"
                    at == null -> "Nothing more planned. Tap to add more"
                    at.second -> "Now ${leaf(at.first.path)} until ${Hm.of(at.first.end)}"
                    else -> "Next ${Hm.of(at.first.start)} ${leaf(at.first.path)}"
                },
                icon = Icons.Rounded.Schedule,
                value = if (sc.done > 0) "${sc.percent}% kept" else TimeDates.duration(sc.planned),
                onClick = { PlanNav.plan() },
            )
        }
        GoalRows(goals, s.running?.shown, say)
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
        FunnelRows(say)
        TodayTaskRows(say, nowMinute)
        if (rateDue) {
            val r = s.rating
            ListRow(
                if (r == null) "Review the day" else "Day rated", icon = Icons.Rounded.Star,
                value = r?.let { ratingWords(it.rating, s.shared.rating) },
                onClick = { PlanNav.rate(today) },
            )
        }
    }
}
