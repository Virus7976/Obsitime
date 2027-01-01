package app.obsitime.ui

import app.obsitime.data.Alongside
import app.obsitime.data.GoalNow
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.EmptyState
import app.obsi.core.ui.MenuChip
import app.obsi.core.ui.MenuChoice
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PickItem
import app.obsi.core.ui.QuickPick
import app.obsi.core.ui.RoundIconButton
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.Section
import app.obsi.core.ui.Space
import app.obsi.core.ui.Tabular
import app.obsi.core.ui.ValueRing
import app.obsi.core.ui.pageSlide
import app.obsi.core.ui.ObsiSnackbar
import app.obsi.core.ui.glideToTop
import app.obsi.core.ui.reduceMotion
import app.obsi.core.ui.rememberSheetOrigin
import app.obsi.core.ui.sheetOrigin
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DateSpan
import app.obsitime.data.Faces
import app.obsitime.data.LogFilter
import app.obsitime.data.Range
import app.obsitime.data.Ranges
import app.obsitime.data.ReviewMath
import app.obsitime.data.Compare
import app.obsitime.data.Goals
import app.obsitime.data.YearMath
import app.obsi.core.ui.pathColour
import app.obsitime.data.Streaks
import app.obsitime.data.WeekRules
import app.obsitime.data.Money
import app.obsitime.data.Rounding

/**
 * Review (brief "Review"): was the time worth it? A range you step or swipe (day, week, month, year or your own
 * dates), then where it went (tap to go down a level), worth it as a ring, by tag, when in the day it goes well,
 * the gaps, and the year as one cell a day. Every number opens the log filtered to exactly those entries.
 */
@Composable
fun ReviewScreen() {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val today = s.today?.date ?: todayYmd()
    var kind by rememberSaveable { mutableStateOf("week") }
    var anchor by rememberSaveable { mutableStateOf(today) }
    // Past midnight, a Review left on "now" moves on with the day; one you stepped back keeps its place.
    var seenToday by rememberSaveable { mutableStateOf(today) }
    if (seenToday != today) { if (anchor == seenToday) anchor = today; seenToday = today }
    var custom by remember { mutableStateOf<Range?>(null) }
    val range = if (kind == "custom") custom ?: Ranges.custom(TimeDates.addDays(today, -13), today) else Ranges.of(kind, anchor)
    var logFor by remember { mutableStateOf<LogFilter?>(null) }
    var dayFor by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<EntryDraft?>(null) }
    var holding by remember { mutableStateOf<DayEntry?>(null) }
    // A path's goal, from holding its row in Where it went.
    var goalFor by remember { mutableStateOf<String?>(null) }
    var choose by remember { mutableStateOf<String?>(null) }
    var pickedFrom by remember { mutableStateOf<String?>(null) }
    // Save and share for a range: the report, CSV, calendar and the files, from the row at the end of the range.
    var exporting by remember { mutableStateOf<Range?>(null) }
    val exportOrigin = rememberSheetOrigin()
    val say = rememberReviewSay()
    val density = LocalDensity.current
    val swipe = remember { mutableFloatStateOf(0f) }
    fun step(by: Int) {
        val next = Ranges.step(range, by)
        if (next.from > today) return
        if (kind == "custom") custom = next else anchor = next.from
    }

    // Where the last finger went down, so a day opens out of the bar or row you tapped and goes back into it.
    var tapAt by remember { mutableStateOf(Offset.Unspecified) }
    var boxSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val dayOrigin = if (tapAt.isSpecified && boxSize.width > 0 && boxSize.height > 0)
        androidx.compose.ui.graphics.TransformOrigin(tapAt.x / boxSize.width, tapAt.y / boxSize.height)
    else androidx.compose.ui.graphics.TransformOrigin.Center
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (dayFor == null) tapAt = d.position
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            // One chip for the kind of range (core's rule: one chip that opens its choices, not a row of buttons),
            // the range itself, and the arrows to step it.
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                MenuChip(
                    listOf(MenuChoice("week", "Week"), MenuChoice("day", "Day"), MenuChoice("month", "Month"), MenuChoice("year", "Year"), MenuChoice("custom", "Your dates")),
                    kind, { k -> if (k == "custom") choose = "from" else kind = k },
                )
                Spacer(Modifier.width(Space.m))
                // Stepped back in time: a tap on the range goes back to now (this week, today, this month).
                val away = kind != "custom" && range.to < today
                Text(range.title, Modifier.weight(1f).then(if (away) Modifier.clip(CircleShape).clickable(onClickLabel = "Back to now") { anchor = today } else Modifier).padding(vertical = Space.s), style = MaterialTheme.typography.titleMedium, color = if (away) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Unspecified, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                RoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Earlier", { step(-1) })
                Spacer(Modifier.width(Space.s))
                if (range.to < today) RoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Later", { step(1) })
            }
            AnimatedContent(
                range,
                transitionSpec = { pageSlide(deeper = targetState.from > initialState.from) },
                modifier = Modifier.fillMaxSize().pointerInput(range) {
                    detectHorizontalDragGestures(
                        onDragStart = { swipe.floatValue = 0f },
                        onDragEnd = {
                            val line = with(density) { 96.dp.toPx() }
                            if (swipe.floatValue > line) step(-1) else if (swipe.floatValue < -line) step(1)
                        },
                    ) { _, dx -> swipe.floatValue += dx }
                },
                label = "range",
            ) { r ->
                RangeReview(r, today, onLog = { logFor = it }, onDay = { dayFor = it }, onExport = { exporting = r }, exportModifier = Modifier.sheetOrigin(exportOrigin), onGoal = { goalFor = it })
            }
        }

        AnimatedVisibility(logFor != null, enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut()) {
            val shownLog = remember { mutableStateOf<LogFilter?>(null) }
            if (logFor != null) shownLog.value = logFor
            shownLog.value?.let { f ->
                androidx.activity.compose.BackHandler { logFor = null }
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) { LogScreen(say, f, onBack = { logFor = null }) }
            }
        }
        AnimatedVisibility(
            dayFor != null,
            enter = scaleIn(tween(280, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)), initialScale = 0.3f, transformOrigin = dayOrigin) + fadeIn(tween(160)),
            exit = scaleOut(tween(220), targetScale = 0.3f, transformOrigin = dayOrigin) + fadeOut(tween(180)),
        ) {
            val shownDay = remember { mutableStateOf<String?>(null) }
            if (dayFor != null) shownDay.value = dayFor
            shownDay.value?.let { d -> DayView(d, say, onBack = { dayFor = null }, onEntry = { editing = draftOf(it) }, onEntryHold = { holding = it }, onAdd = { editing = it }) }
        }
        // Review's own notices (Undo after an edit made from here), above the tab bar like the app's.
        androidx.compose.material3.SnackbarHost(
            ReviewSnack.host,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 76.dp),
        ) { ObsiSnackbar(it) }
    }

    // Your own dates: pick the first day, then the last, from an Omni-style list of days you can type into.
    when (choose) {
        "from", "to" -> {
            val first = pickedFrom
            val days = (0..730).map { TimeDates.addDays(today, -it) }.filter { choose == "from" || first == null || it >= first }
            QuickPick(
                if (choose == "from") "From" else "To",
                days.map { PickItem(it, dayTitle(it, today), subtitle = it) }, null,
                onPick = { p ->
                    if (choose == "from") { pickedFrom = p.id; choose = "to" }
                    else { custom = Ranges.custom(first ?: p.id, p.id); kind = "custom"; choose = null; pickedFrom = null }
                },
                onDismiss = { choose = null; pickedFrom = null },
                placeholder = "Type a date, like dec 3",
            )
        }
    }
    exporting?.let { r ->
        // The range as it shows, but never past today: a week still running reports up to now.
        TimeExportSheet(DateSpan(r.from, minOf(r.to, today)), r.title, onDismiss = { exporting = null }, origin = exportOrigin)
    }
    editing?.let { d -> EntrySheet(d, say, onClose = { editing = null }) }
    goalFor?.let { p -> GoalSheet(p, say, onDismiss = { goalFor = null }) }
    holding?.let { e -> EntryHoldSheet(e, say, onDismiss = { holding = null }, onEdit = { editing = draftOf(it) }, onStopped = {}) }
}

/** Review's notices: App does not hand Review its snackbar, so Review shows its own, in the same place. */
@Composable
private fun rememberReviewSay(): Say {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    return remember { Say(ReviewSnack.host, scope) }
}

/** The Review tab tapped while on it: back to the top of the range. */
object ReviewNav {
    val askTop = kotlinx.coroutines.flow.MutableStateFlow(false)
    fun toTop() { askTop.value = true }
}

/** The host Review's notices go to. */
object ReviewSnack {
    val host = androidx.compose.material3.SnackbarHostState()
}

/** One range's review. */
@Composable
private fun RangeReview(r: Range, today: String, onLog: (LogFilter) -> Unit, onDay: (String) -> Unit, onExport: () -> Unit = {}, exportModifier: Modifier = Modifier, onGoal: ((String) -> Unit)? = null) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    // From the tracker's memory, so stepping ranges and switching tabs draw at once.
    val list = rememberDays(r.from, minOf(r.to, today)) ?: return
    var open by rememberSaveable(r) { mutableStateOf("") }
    val (good, total) = remember(list) { ReviewMath.worth(list) }
    val rated = remember(list) { ReviewMath.rated(list) }
    // Against the range before, fairly: a week still running is held against last week up to this weekday and time.
    val prior = remember(r, today) { Compare.prior(r, today, 0).first }
    val priorDays = rememberDays(prior.from, prior.to)?.takeIf { it.firstOrNull()?.date == prior.from }
    val cmp = remember(list, priorDays, r, today) { priorDays?.let { Compare.compare(r, list, it, today, minuteNow(System.currentTimeMillis())) } }
    val cmpWords = cmp?.let { Compare.words(it, r, today) }
    // Each path's minutes now and in the range before, for the "+2h vs last week" under its row.
    val nowBy = remember(list) { Compare.byPath(list) }
    // Round times (when it covers Review) and money (only when some path has a rate). Entries stay exact.
    val step = Rounding.step(s.shared, Rounding.REVIEW)
    val money = Money.any(s.rows)
    val byFull = remember(list, money) { if (money) Money.byPath(list) else emptyMap() }
    fun moneyUnder(p: String): Double? {
        if (!money) return null
        val under = Money.under(byFull, p)
        if (under.keys.none { Money.rateOf(it, s.rows) != null }) return null
        return Money.amount(under, s.rows, step)
    }
    fun shown(p: String, m: Int): String = Rounding.duration(m, step).let { d -> moneyUnder(p)?.let { Money.format(it) + " · " + d } ?: d }
    val wasBy = remember(priorDays, r, today) { priorDays?.let { Compare.priorByPath(r, it, today, minuteNow(System.currentTimeMillis())) } }

    val scroll = rememberScrollState()
    val still = reduceMotion()
    val askTop by ReviewNav.askTop.collectAsState()
    LaunchedEffect(askTop) { if (askTop) { ReviewNav.askTop.value = false; scroll.glideToTop(still) } }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 120.dp)) {
        if (today in r.from..r.to) ReviewDayRow(Modifier.padding(horizontal = Space.gutter, vertical = Space.xs))
        if (total == 0) {
            EmptyState(Icons.Rounded.Insights, "Nothing tracked here", "Track a few days and this fills in. Step back with the arrow or a swipe.")
            GoalsSection(r, today, list, s.rows, onLog)
            YearOfWorth(r, today, onDay, open)
            return@Column
        }
        // The one number, and the ring that says how much of it was good.
        // Tap: the entries behind the number. Hold: save and share the range.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.s)
                .combinedClickable(onClickLabel = "Show the entries", onLongClickLabel = "Save and share", onLongClick = onExport) { onLog(LogFilter(range = r)) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(Rounding.duration(total, step), style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = Tabular))
                val earned = moneyUnder("")?.let { Money.format(it) + " · " }.orEmpty()
                Text(earned + if (cmpWords != null) "tracked · " + cmpWords.replaceFirstChar { it.lowercase() } else "tracked", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Alongside paths count in full, beside what ran with them: their time on its own line.
                val along = remember(list, s.rows) { Alongside.line(list) { p -> Alongside.isOn(p, s.rows) } }
                if (along != null) Text(along, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // The ring says what it counts: the share of rated time that was good.
            if (rated > 0) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ValueRing(
                    "${ReviewMath.percent(good, rated)}%", good.toFloat() / rated, size = 64.dp,
                    label = "${ReviewMath.percent(good, rated)} percent of rated time was good",
                )
                Text("good", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        val where = remember(list, open) { ReviewMath.where(list, open) }
        Section(
            if (open.isEmpty()) "Where it went" else breadcrumb(open),
            action = if (open.isEmpty()) null else ({ RowAction("Up", { open = TimePaths.parentOf(open) }) }),
        ) {
            val sum = (if (open.isEmpty()) total else list.sumOf { it.rolled[TimePaths.keyOf(open)] ?: 0 }).coerceAtLeast(1)
            if (open.isNotEmpty()) ListRow("All of ${TimePaths.leafOf(open)}", value = shown(open, sum), onClick = { onLog(LogFilter(path = open, range = r)) })
            where.forEach { p ->
                val change = wasBy?.takeIf { it.isNotEmpty() }?.let { w -> Compare.pathWords(Compare.under(nowBy, p.path), Compare.under(w, p.path), r, today) }
                PathShareRow(p.path, p.minutes, sum, list, s.rows, onClick = { if (p.hasKids) open = p.path else onLog(LogFilter(path = p.path, range = r)) }, onColour = { PathColour.open(p.path) }, change = change, onGoal = onGoal?.let { g -> { g(p.path) } }, valueText = shown(p.path, p.minutes))
            }
        }

        // What moved most against the range before: only when something moved by half an hour or more.
        val changes = cmp?.changes.orEmpty()
        if (changes.isNotEmpty()) Section("Most changed from ${Compare.priorName(r, today)}") {
            changes.take(5).forEach { c ->
                ListRow(
                    TimePaths.leafOf(c.path).ifEmpty { c.path },
                    subtitle = "${TimeDates.duration(c.now)}, was ${TimeDates.duration(c.before)}",
                    value = Compare.signed(c.delta),
                    onClick = { onLog(LogFilter(path = c.path, range = r)) },
                )
            }
        }

        GoalsSection(r, today, list, s.rows, onLog)

        Section("Worth it", footer = if (rated == 0) "Rate entries Bad, OK or Good when you stop, and this fills in." else null) {
            if (rated > 0) {
                ListRow(
                    "Good", subtitle = "${ReviewMath.percent(good, rated)}% of rated time", value = TimeDates.duration(good),
                    onClick = { onLog(LogFilter(face = Faces.GOOD, range = r)) },
                )
                Ranges.ratings(list).take(6).forEach { (p, v) ->
                    ListRow(TimePaths.leafOf(p).ifEmpty { p }, value = "★" + ReviewMath.stars(v), onClick = { onLog(LogFilter(path = p, range = r)) })
                }
            } else ListRow("Nothing rated yet", value = null)
        }

        val tags = remember(list) { ReviewMath.byTag(list) }
        if (tags.isNotEmpty()) Section("By tag") {
            val max = tags.first().second.coerceAtLeast(1)
            tags.take(8).forEach { (t, m) ->
                ListRow("#$t", value = TimeDates.duration(m), onClick = { onLog(LogFilter(tag = t, range = r)) },
                    trailing = { ShareBar(m.toFloat() / max, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.width(48.dp).padding(start = Space.m)) })
            }
        }

        val hours = remember(list) { ReviewMath.ratingByHour(list) }
        if (hours.any { it != null }) Section("When it goes well", footer = "Each cell is an hour of the day. Brighter is better rated.") {
            HourStrip(hours) { h -> onLog(LogFilter(hour = h, range = r)) }
        }

        val gaps = remember(list) { ReviewMath.gaps(list).filter { it.second >= 5 } }
        if (gaps.isNotEmpty()) Section("Untracked") {
            gaps.take(7).forEach { (d, m) -> ListRow(dayTitle(d, today), value = TimeDates.duration(m), onClick = { onDay(d) }) }
        }

        YearOfWorth(r, today, onDay, open)

        // The way out: one row, at the end, where you finish reading the range.
        Section("Save and share") {
            androidx.compose.foundation.layout.Box(exportModifier) {
                ListRow("Report, spreadsheet, calendar", subtitle = "PDF, Markdown, CSV, ICS and the time files", icon = Icons.Rounded.Share, onClick = onExport)
            }
        }
    }
}

/**
 * Every goal and limit, with how far along it is in this range and its run of days (or weeks) in a row. Shows
 * only when some path has a goal; a goal with nothing tracked still shows, since that is the one to notice.
 * Tap a row for its entries.
 */
@Composable
private fun GoalsSection(r: Range, today: String, list: List<app.obsi.core.time.Day>, rows: Map<String, app.obsi.core.time.PathRow>, onLog: (LogFilter) -> Unit) {
    val goals = remember(rows) {
        rows.values.filter { !it.archived }.mapNotNull { row -> Goals.parse(row.goal)?.let { row.path to it } }.sortedBy { it.first.lowercase() }
    }
    if (goals.isEmpty()) return
    // Runs are counted back from today over the last four months kept in memory; weeks start as the shared
    // week start says, and days off pause a run.
    val history = rememberDays(TimeDates.addDays(today, -120), today)
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as ObsiTimeApp
    val st by app.tracker.state.collectAsState()
    val rules = remember(st.shared.weekStart, st.shared.daysOff) { WeekRules.of(st.shared) }
    val weekStart = rules.weekStart
    Section("Goals") {
        goals.forEach { (path, g) ->
            val prog = remember(list, path, g) { Goals.progress(g, path, list) }
            val streak = remember(history, path, g, today, rules) { history?.let { Streaks.of(g, path, it, today, weekStart, rules::isOff) } ?: 0 }
            // Over a month or more: how many days (or weeks) made it, the report's one line per goal.
            val hits = remember(list, path, g, today, r.kind, rules) { if (r.kind == "day") null else Goals.hits(g, path, list, today, weekStart, rules::isOff)?.takeIf { it.of >= 2 } }
            val (done, target) = prog ?: (0 to 0)
            val over = prog != null && Goals.over(g, done, target)
            ListRow(
                TimePaths.leafOf(path).ifEmpty { path },
                // A range with today in it says what is left today first: the one number to act on.
                subtitle = listOfNotNull(Goals.leftToday(g, path, list.firstOrNull { it.date == today }), g.words, hits?.words, Streaks.words(g, streak)).joinToString(" · "),
                value = if (prog != null) "${TimeDates.duration(done)} of ${TimeDates.duration(target)}" else null,
                onClick = { onLog(LogFilter(path = path, range = r)) },
                trailing = if (prog == null) null else ({
                    ValueRing(
                        goalRingText(done, target, over), Goals.fill(done, target),
                        Modifier.padding(start = Space.s, end = Space.s),
                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        label = "${TimeDates.duration(done)} of ${TimeDates.duration(target)}" + if (over) ", over the limit" else "",
                    )
                }),
            )
        }
    }
}

/** The average rating by hour of day as 24 cells; tap one to see its entries. */
@Composable
private fun HourStrip(hours: List<Double?>, onHour: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(Space.l)) {
        Row(Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            hours.forEachIndexed { h, v ->
                val c = if (v == null) scheme.surfaceContainerHighest else scheme.primary.copy(alpha = (0.15f + 0.85f * ((v - 1) / 4).toFloat()).coerceIn(0.15f, 1f)).compositeOver(scheme.surfaceContainer)
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(4.dp)).background(c)
                        .then(if (v != null) Modifier.clickable { onHour(h) } else Modifier)
                        .semantics { contentDescription = "%02d:00, ".format(h) + (v?.let { "rated " + ReviewMath.stars(it) } ?: "nothing rated") },
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = Space.xs)) {
            listOf("00", "06", "12", "18", "24").forEachIndexed { i, t ->
                Text(t, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                if (i < 4) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * The Year of worth it: one small cell per day of the range's year, brighter for a bigger share of Good minutes,
 * a faint cell for a day tracked but not rated. Tap a cell for that day.
 */
@Composable
private fun YearOfWorth(r: Range, today: String, onDay: (String) -> Unit, open: String = "") {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val st by app.tracker.state.collectAsState()
    // One path's year: follows the path opened in Where it went, or the one picked on the section's own button.
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var choosing by remember { mutableStateOf(false) }
    val path = picked ?: open
    val year = r.from.take(4).toIntOrNull() ?: return
    val yearDays = rememberDays("%04d-01-01".format(year), minOf("%04d-12-31".format(year), today)) ?: return
    val list = remember(yearDays, year, today) { runCatching { ReviewMath.year(yearDays, year, today) }.getOrNull() } ?: return
    if (list.none { it.tracked > 0 }) return
    val goal = remember(path, st.rows) { st.rows[TimePaths.keyOf(path)]?.goal?.let(Goals::parse)?.takeIf { it.per == "day" && it.atLeast } }
    val py = remember(yearDays, year, today, path, goal) { if (path.isEmpty()) null else runCatching { YearMath.pathYear(yearDays, year, today, path, goal?.minutes) }.getOrNull() }
    val tint = if (path.isEmpty()) MaterialTheme.colorScheme.primary else pathColour(path, st.rows)
    val scheme = MaterialTheme.colorScheme
    val goodDays = list.count { (it.good ?: 0f) >= 0.5f }
    if (choosing) QuickPick(
        "A path's year",
        listOf(PickItem("", "All paths", subtitle = "How good each day was")) + st.known.map { PickItem(it, TimePaths.leafOf(it).ifEmpty { it }, subtitle = TimePaths.parentOf(it)) },
        path, onPick = { picked = it.id; choosing = false }, onDismiss = { choosing = false }, placeholder = "Type a path",
    )
    val leaf = TimePaths.leafOf(path).ifEmpty { path }
    Section(
        if (path.isEmpty()) "$year, a cell a day" else "$leaf, $year",
        footer = when {
            py != null -> if (py.days == 0) "Nothing on $leaf this year." else py.words + if (goal != null) " · full cells reached ${TimeDates.duration(goal.minutes)}" else ""
            goodDays > 0 -> "$goodDays days mostly good"
            else -> "Rate entries to colour the days."
        },
        action = { RowAction(if (path.isEmpty()) "All paths" else leaf, { choosing = true }) },
    ) {
        val cells = py?.cells
        val first = TimeDates.parseYmd(list.first().date) ?: return@Section
        val lead = first.dayOfWeek.value - 1
        Canvas(
            Modifier.fillMaxWidth().height(96.dp).padding(Space.l)
                .semantics { contentDescription = if (py != null) "$leaf in $year, one cell a day. ${py.words}" else "$year, one cell a day. $goodDays days mostly good." }
                .pointerInput(list) {
                    detectTapGestures { o ->
                        val cols = (lead + list.size + 6) / 7
                        val cw = size.width / cols.toFloat()
                        val ch = size.height / 7f
                        val i = (o.x / cw).toInt() * 7 + (o.y / ch).toInt() - lead
                        list.getOrNull(i)?.let { onDay(it.date) }
                    }
                },
        ) {
            val cols = (lead + list.size + 6) / 7
            val cw = size.width / cols
            val ch = size.height / 7f
            val gap = minOf(cw, ch) * 0.18f
            list.forEachIndexed { i, c ->
                val k = i + lead
                val col = k / 7
                val row = k % 7
                val pc = cells?.getOrNull(i)
                val colour: Color = when {
                    cells != null -> if (pc != null && pc.minutes > 0) tint.copy(alpha = pc.fill) else scheme.surfaceContainerHighest
                    c.good != null -> scheme.primary.copy(alpha = 0.2f + 0.8f * c.good)
                    c.tracked > 0 -> scheme.onSurfaceVariant.copy(alpha = 0.25f)
                    else -> scheme.surfaceContainerHighest
                }
                drawRoundRect(colour, Offset(col * cw, row * ch), Size(cw - gap, ch - gap), CornerRadius(gap))
            }
        }
    }
}
