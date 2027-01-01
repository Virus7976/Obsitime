package app.obsitime.ui

import app.obsitime.data.Hm
import app.obsitime.data.OffClock
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.PathText
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.text.drawText
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Check
import app.obsi.core.ui.SwipeAction
import app.obsi.core.ui.SwipeRow
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsitime.data.GoalNowItem
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.LocalSpring
import app.obsi.core.ui.RowValue
import app.obsi.core.ui.Space
import app.obsi.core.ui.Tabular
import app.obsi.core.ui.groupGap
import app.obsi.core.ui.pathColour
import androidx.compose.ui.graphics.compositeOver
import app.obsi.core.ui.selectedFill
import app.obsitime.data.DayStrip
import app.obsitime.data.Overlaps
import app.obsitime.data.Seg
import app.obsitime.data.Tags
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "Today", "Yesterday", "Sat, Dec 13", with the year when it is not this year. */
fun dayTitle(date: String, today: String): String {
    if (date == today) return "Today"
    if (date == TimeDates.addDays(today, -1)) return "Yesterday"
    if (date == TimeDates.addDays(today, 1)) return "Tomorrow"
    val d = TimeDates.parseYmd(date) ?: return date
    val sameYear = date.take(4) == today.take(4)
    return d.format(DateTimeFormatter.ofPattern(if (sameYear) "EEE, MMM d" else "EEE, MMM d, yyyy", Locale.getDefault()))
}

/** The running entry's live minutes, from its start time in ms. */
fun liveMinutes(startMs: Long, nowMs: Long): Int = maxOf(0, ((nowMs - startMs) / 60_000L).toInt())

/** A day's total with the running entry counted up to now. */
fun liveTotal(day: Day, nowMs: Long, startMs: Long): Int {
    val run = day.entries.firstOrNull { it.running } ?: return day.total
    // Off the clock: it is not in the total, so it does not count up either.
    if (OffClock.current.isOff(run)) return day.total
    return day.total - run.min + liveMinutes(startMs, nowMs)
}

/**
 * The minute of today it is now, for strips that grow. With a day start (Day starts at 04:00) the small hours are
 * still the day before, so 01:30 is minute 1530 of it.
 */
fun minuteNow(nowMs: Long): Int = java.time.Instant.ofEpochMilli(nowMs).atZone(java.time.ZoneId.systemDefault()).let {
    val m = it.hour * 60 + it.minute
    if (m < app.obsitime.data.DayStart.current) m + DayStrip.DAY else m
}

/**
 * The thin 24-hour strip under a day (the reference's day strip): each entry a segment in its path colour at its
 * time of day, gaps empty. [nowMin] makes a running entry grow. With [gaps] true, untracked stretches show as
 * dashed outlines (the day view). [onTap] makes segments tappable, with room for a finger on short ones.
 */
@Composable
fun DayStripBar(
    day: Day,
    rows: Map<String, PathRow>,
    modifier: Modifier = Modifier,
    nowMin: Int? = null,
    height: Dp = 4.dp,
    gaps: Boolean = false,
    onTap: ((Seg) -> Unit)? = null,
    /** Drag the line where one entry ends and the next starts: both move together. Gets the two and the new minute. */
    onBoundary: ((left: DayEntry, right: DayEntry, minute: Int) -> Unit)? = null,
) {
    val raw = DayStrip.segments(day, nowMin, gaps)
    // Lines you can drag: where one entry ends exactly as the next one starts.
    val joins = remember(raw, onBoundary) { if (onBoundary == null) emptyList() else DayStrip.joins(raw) }
    var drag by remember { androidx.compose.runtime.mutableStateOf<Pair<DayStrip.Join, Int>?>(null) }
    val segs = drag?.let { (j, m) -> DayStrip.moved(raw, j, m) } ?: raw
    // Off the clock (sleep): the same colour, quieter, so a night does not shout over the day.
    val clock = OffClock.current
    val colours = segs.mapNotNull { it.entry }.associate { it.id to pathColour(it.shown, rows).let { c -> if (clock.isOff(it)) c.copy(alpha = OffClock.QUIET) else c } }
    // On a group card the lighter track vanishes; the small strip uses the outline tone so the 24 hours read.
    val track = if (gaps) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val dash = MaterialTheme.colorScheme.outline
    val tracked = TimeDates.duration(segs.filter { it.entry != null }.sumOf { it.minutes })
    val handle = MaterialTheme.colorScheme.surface
    val bubbleBg = MaterialTheme.colorScheme.inverseSurface
    val bubbleFg = MaterialTheme.colorScheme.inverseOnSurface
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val bubbleStyle = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = Tabular, color = bubbleFg)
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Canvas(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = "The day as a strip, $tracked tracked" + if (joins.isNotEmpty()) ". Drag a line between two entries to move both" else "" }
            .then(
                if (onBoundary == null || joins.isEmpty()) Modifier else Modifier.pointerInput(joins) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val reach = 16.dp.toPx()
                        val j = joins.minByOrNull { kotlin.math.abs(DayStrip.x(it.at, size.width.toFloat()) - down.position.x) }
                            ?.takeIf { kotlin.math.abs(DayStrip.x(it.at, size.width.toFloat()) - down.position.x) <= reach } ?: return@awaitEachGesture
                        var startX = down.position.x
                        val first = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume() } ?: return@awaitEachGesture
                        startX = first.position.x
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        fun minuteAt(x: Float) = DayStrip.snap(j, DayStrip.minuteAt(x, size.width.toFloat()) - j.off)
                        drag = j to minuteAt(startX)
                        var last = drag!!.second
                        // finally: a restart mid-drag (the entries changed) must not leave the preview on screen.
                        val ok = try {
                            horizontalDrag(first.id) { c ->
                                c.consume()
                                val m = minuteAt(c.position.x)
                                if (m != last) { last = m; drag = j to m; if (m % 15 == 0) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
                            }
                        } finally { drag = null }
                        if (ok && last != j.minute) onBoundary(j.left, j.right, last)
                    }
                },
            )
            .then(
                if (onTap == null) Modifier else Modifier.pointerInput(segs) {
                    detectTapGestures { o ->
                        val minute = DayStrip.minuteAt(o.x, size.width.toFloat())
                        // A finger is about 24dp: that many minutes either side still finds a short entry.
                        val slop = (24.dp.toPx() / size.width * DayStrip.DAY).toInt()
                        DayStrip.hit(segs, minute, slop)?.let(onTap)
                    }
                },
            ),
    ) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(minOf(h / 2, 8.dp.toPx()))
        drawRoundRect(track, size = size, cornerRadius = r)
        for (s in segs) {
            val a = DayStrip.x(s.start, w)
            val b = maxOf(DayStrip.x(s.end, w), a + 2.dp.toPx())
            val e = s.entry
            if (e != null) drawRoundRect(colours[e.id] ?: dash, Offset(a, 0f), Size(b - a, h), r)
            else if (b - a > 3f) drawRoundRect(
                dash, Offset(a + 1f, 1f), Size(b - a - 2f, h - 2f), r,
                style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
            )
        }
        // A small grip on each line you can drag, so the strip says it can be moved.
        val d = drag
        for (j in joins) {
            val m = if (d != null && d.first == j) d.second else j.minute
            val x = DayStrip.x(m + j.off, w)
            val live = d?.first == j
            drawLine(handle, Offset(x, h * (if (live) 0.1f else 0.3f)), Offset(x, h * (if (live) 0.9f else 0.7f)), (if (live) 3.dp else 2.dp).toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
        if (d != null) {
            val label = measurer.measure(Hm.of(d.second), bubbleStyle)
            val pad = 6.dp.toPx()
            val bw = label.size.width + pad * 2
            val bh = label.size.height + pad
            val x = (DayStrip.x(d.second + d.first.off, w) - bw / 2).coerceIn(0f, w - bw)
            val y = (h - bh) / 2
            drawRoundRect(bubbleBg, Offset(x, y), Size(bw, bh), CornerRadius(bh / 2))
            drawText(label, topLeft = Offset(x + pad, y + pad / 2))
        }
    }
}

/**
 * One day of the time log, like the reference: a group with the date at the left and the total at the right, the
 * day strip under the date, and the entries under that when the day is open. A tap on the header folds it; a
 * tap on the strip opens the day view.
 */
@Composable
fun DayGroup(
    day: Day,
    entries: List<DayEntry>,
    today: String,
    open: Boolean,
    rows: Map<String, PathRow>,
    /** The clock; read only by the live parts (the running row, today's strip and total), so the rest stays still. */
    nowMs: () -> Long,
    runningStartMs: Long,
    picked: Set<String>,
    onToggle: () -> Unit,
    onStrip: () -> Unit,
    onEntry: (DayEntry) -> Unit,
    onEntryHold: (DayEntry) -> Unit,
    modifier: Modifier = Modifier,
    total: Int? = null,
    /** Untracked stretches to show among the entries (today's, 15 minutes or more), each one tap from filled. */
    gaps: List<Seg> = emptyList(),
    gapGuess: (Seg) -> String? = { null },
    onGap: (Seg) -> Unit = {},
    onGuess: (Seg, String) -> Unit = { _, _ -> },
    onTotalHold: (() -> Unit)? = null,
    /** Swipe an entry right: start it again. Off while picking. */
    onEntryContinue: ((DayEntry) -> Unit)? = null,
    /** Swipe an entry left: delete it (the caller offers Undo). */
    onEntryDelete: ((DayEntry) -> Unit)? = null,
    /** Swipe the running entry left: stop it. */
    onEntryStop: ((DayEntry) -> Unit)? = null,
    /** Hold the day's header: open this day and fold the others. */
    onOnly: (() -> Unit)? = null,
    /** The day's times overlap: a tap on the red line under its date (where the fix is). Null: the line only says so. */
    onOverlap: (() -> Unit)? = null,
    /** An entry's goal now: its coloured edge fills toward it. */
    goalOf: (DayEntry) -> GoalNowItem? = { null },
) {
    val turn by animateFloatAsState(if (open) 180f else 0f, LocalSpring.current.spec(), label = "fold")
    val isToday = day.date == today
    val live = day.entries.any { it.running }
    val sorted = remember(entries) { entries.sortedByDescending { it.start } }
    // Entries and gaps in one list, newest first; a gap sits where it happened.
    val mixed: List<Any> = remember(sorted, gaps) {
        if (gaps.isEmpty()) sorted else (sorted.map { it.start to it } + gaps.map { it.start to it }).sortedByDescending { it.first }.map { it.second }
    }
    GroupCard(modifier) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .combinedClickable(
                        onClickLabel = if (open) "Fold" else "Open", onClick = onToggle,
                        onLongClickLabel = if (onOnly != null) "Open only this day" else null,
                        onLongClick = onOnly,
                    )
                    .padding(start = Space.l, end = Space.l, top = Space.s)
                    .semantics { stateDescription = if (open) "Open" else "Folded" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(24.dp).rotate(turn), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(Space.m))
                Column(Modifier.weight(1f)) {
                    Text(dayTitle(day.date, today), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    // Folded, the day says what it held, so you need not open it to know. Two entries claiming the
                    // same minutes say so first, in red, open or folded: a tap there goes to the fix.
                    val over = remember(day) { Overlaps.find(day).isNotEmpty() }
                    val summary = remember(entries, over) { daySummary(entries, over) }
                    val line = if (!open) summary else if (over) (if (onOverlap != null) "Times overlap · Tap to fix" else "Times overlap") else null
                    if (line != null) Text(
                        line, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = if (over && onOverlap != null) Modifier.clickable(onClickLabel = "Fix the times", onClick = onOverlap).padding(vertical = 2.dp) else Modifier,
                    )
                }
                // Hold the total: open this day's note in Obsidian, where the time lives.
                Box(if (onTotalHold == null) Modifier else Modifier.holdable(onTotalHold, holdLabel = "Open the day's note", onClick = onToggle)) {
                    if (total != null) { if (total > 0) RowValue(TimeDates.duration(total)) }
                    else if (live) LiveTotal(day, nowMs, runningStartMs)
                    else if (day.total > 0) RowValue(TimeDates.duration(day.total))
                }
            }
            // The strip: a larger target than it looks, so a thumb can open the day view.
            Box(
                Modifier.fillMaxWidth().height(20.dp).clickable(onClickLabel = "Open the day", onClick = onStrip)
                    .padding(start = Space.l + 24.dp + Space.m, end = Space.l, top = 4.dp, bottom = 12.dp),
            ) { if (isToday) TodayStrip(day, rows, nowMs) else DayStripBar(day, rows) }
            AnimatedVisibility(
                open && entries.isNotEmpty(),
                enter = expandVertically(LocalSpring.current.spec()) + fadeIn(),
                exit = shrinkVertically(LocalSpring.current.spec()) + fadeOut(),
            ) {
                Column {
                    mixed.forEach { item ->
                        if (item is DayEntry) androidx.compose.runtime.key(item.date, item.id) {
                            // Swipe right to start it again, left to delete it (the running one: left to stop).
                            val name = TimePaths.leafOf(item.shown).ifEmpty { item.shown }
                            val right = if (item.running) null else onEntryContinue?.let { c -> SwipeAction("Start $name again", Icons.Rounded.PlayArrow) { c(item) } }
                            val left = if (item.running) onEntryStop?.let { st -> SwipeAction("Stop", Icons.Rounded.Stop) { st(item) } }
                                else onEntryDelete?.let { d -> SwipeAction("Delete", Icons.Rounded.Delete) { d(item) } }
                            SwipeRow(right, left, enabled = picked.isEmpty(), background = MaterialTheme.colorScheme.surfaceContainer, hint = MaterialTheme.colorScheme.surfaceContainerHighest) {
                                EntryRow(
                                    item, rows,
                                    live = if (item.running) ({ liveDuration(nowMs() - runningStartMs) }) else null,
                                    picked = if (picked.isEmpty()) null else key(item) in picked,
                                    onClick = { onEntry(item) }, onHold = { onEntryHold(item) },
                                    goal = goalOf(item),
                                )
                            }
                        } else if (item is Seg) androidx.compose.runtime.key("gap", item.start) {
                            val g = gapGuess(item)
                            // Swipe a gap right to fill it with the guess, the same as its "Math?" button.
                            val fillWith = g?.let { p -> SwipeAction("Fill with ${TimePaths.leafOf(p).ifEmpty { p }}", Icons.Rounded.Check) { onGuess(item, p) } }
                            SwipeRow(fillWith, null, background = MaterialTheme.colorScheme.surfaceContainer, hint = MaterialTheme.colorScheme.surfaceContainerHighest) {
                                GapRow(item, g, onFill = { onGap(item) }, onGuess = g?.let { p -> { onGuess(item, p) } })
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The line under a folded day: "5 entries · mostly School", or "3 entries · all Work". With entries that claim
 * the same minutes ([over]) it says the times overlap first, since that total cannot be right.
 */
internal fun daySummary(entries: List<DayEntry>, over: Boolean): String? {
    if (entries.isEmpty()) return null
    val n = entries.size
    val byPath = entries.groupBy { it.path }
    val top = byPath.maxByOrNull { (_, l) -> l.sumOf { it.min } }?.value?.first()?.shown.orEmpty()
    val name = TimePaths.leafOf(top).ifEmpty { top }
    val count = "$n ${if (n == 1) "entry" else "entries"}"
    val what = when {
        name.isBlank() -> null
        byPath.size == 1 -> "all $name"
        else -> "mostly $name"
    }
    // More than a day's minutes with no overlap: a run went on past midnight and counts on the day it started.
    val past = !over && entries.sumOf { it.min } > 24 * 60
    return listOfNotNull(if (over) "Times overlap" else null, if (past) "A run went past midnight" else null, count, what).joinToString(" · ")
}

/** A day total that counts the running entry up to now. Only this redraws as the clock ticks. */
@Composable
private fun LiveTotal(day: Day, nowMs: () -> Long, startMs: Long) {
    val sum = liveTotal(day, nowMs(), startMs)
    if (sum > 0) RowValue(TimeDates.duration(sum))
}

/** Today's strip, growing with the running entry: it redraws when the minute changes, not every second. */
@Composable
private fun TodayStrip(day: Day, rows: Map<String, PathRow>, nowMs: () -> Long) {
    val clock by androidx.compose.runtime.rememberUpdatedState(nowMs)
    val minute by remember { androidx.compose.runtime.derivedStateOf { minuteNow(clock()) } }
    DayStripBar(day, rows, nowMin = minute)
}

/** The ticking duration of the running row. Only this redraws each second. */
@Composable
private fun LiveDuration(live: () -> String, modifier: Modifier = Modifier) {
    RollingText(live(), MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = Tabular), modifier, color = MaterialTheme.colorScheme.onSurface)
}

/** The key of an entry in a pick: "date|id". */
fun key(e: DayEntry): String = e.date + "|" + e.id

/**
 * One entry, like the reference: a coloured edge in the path's colour, the path, the duration at the right.
 * The grey line under it says when, how it went and the note's words. The running entry ticks with a timer mark.
 * [picked] non-null shows the pick state (picking many).
 */
@Composable
fun EntryRow(e: DayEntry, rows: Map<String, PathRow>, live: (() -> String)?, picked: Boolean?, onClick: () -> Unit, onHold: () -> Unit, goal: GoalNowItem? = null) {
    val scheme = MaterialTheme.colorScheme
    val colour = pathColour(e.shown, rows).let { c -> if (OffClock.current.isOff(e)) c.copy(alpha = OffClock.QUIET).compositeOver(scheme.surface) else c }
    val face = faceName(e.rating)
    val words = Tags.words(e.note)
    val tags = Tags.inNote(e.note)
    val time = "${Hm.of(e.start)}–${if (e.running) "now" else Hm.of(e.until)}"
    val line = listOfNotNull(time, face, tags.takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" }, words.ifBlank { null }).joinToString(" · ")
    val spoken = listOfNotNull(
        TimePaths.segments(e.shown).joinToString(", "),
        "${Hm.of(e.start)} to ${if (e.running) "now" else Hm.of(e.until)}",
        face, if (e.running) "running" else null,
        goal?.let { "goal ${it.value}" + if (it.per == "week") " this week" else " that day" },
        if (picked == true) "picked" else null,
    ).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().groupGap().height(IntrinsicSize.Min)
            .then(if (picked == true) Modifier.background(selectedFill()) else Modifier)
            .holdable(onHold, holdLabel = "More for this entry", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The coloured edge, filled from the bottom toward the path's goal: full once it is reached, red past a limit.
        val edge = Modifier.width(if (e.running) 6.dp else 4.dp).fillMaxHeight()
        if (goal == null) Box(edge.background(colour))
        else Box(edge.background(colour.copy(alpha = 0.28f))) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(goal.fill)
                    .background(if (goal.over) scheme.error else colour),
            )
        }
        Column(Modifier.weight(1f).heightIn(min = 56.dp).padding(start = Space.l, top = 10.dp, bottom = 10.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            PathText(e.shown, strong = e.running)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (live != null) {
            LiveDuration(live, Modifier.padding(start = Space.m))
            Icon(Icons.Rounded.Timer, null, Modifier.padding(start = Space.s).size(22.dp), tint = scheme.primary)
        } else RowValue(TimeDates.duration(e.min))
        if (picked == true) Icon(Icons.Rounded.CheckCircle, null, Modifier.padding(start = Space.s).size(22.dp), tint = scheme.primary)
        Spacer(Modifier.width(Space.l))
    }
}

/** An untracked stretch in the day view: a dashed edge, "Untracked", its length, and one tap to fill it. */
@Composable
fun GapRow(s: Seg, guess: String?, onFill: () -> Unit, onGuess: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().groupGap().heightIn(min = 56.dp).clickable(onClickLabel = "Fill it", onClick = onFill)
            .semantics(mergeDescendants = true) { contentDescription = DayStrip.spoken(s) { null } + ", tap to fill" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.width(4.dp).height(40.dp)) {
            drawLine(dashColour(scheme.outline), Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        }
        Column(Modifier.weight(1f).padding(start = Space.l, top = 10.dp, bottom = 10.dp)) {
            Text("Untracked", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
            Text("${Hm.of(s.start)}–${Hm.of(s.end)}", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        if (guess != null && onGuess != null) RowAction("${TimePaths.leafOf(guess)}?", onGuess)
        RowValue(TimeDates.duration(s.minutes))
        Spacer(Modifier.width(Space.l))
    }
}

private fun dashColour(c: Color) = c.copy(alpha = 0.8f)

/** The wall clock's minute of its own calendar day, for times picked on a clock (Stop at, Switched at). */
fun clockNow(nowMs: Long = System.currentTimeMillis()): Int = java.time.Instant.ofEpochMilli(nowMs).atZone(java.time.ZoneId.systemDefault()).let { it.hour * 60 + it.minute }

/** Today's date in the form the store uses: the day as you see it (Day starts at). */
fun todayYmd(): String = app.obsitime.data.DayStart.today(java.time.LocalDateTime.now())

/**
 * "22:04" for a start today, "yesterday 22:04" or "Mon 22:04" for an earlier day, so a timer left running
 * overnight says so instead of looking like it started this evening.
 */
fun startedAt(date: String, minute: Int): String {
    val d = TimeDates.parseYmd(date) ?: return Hm.of(minute)
    val days = java.time.temporal.ChronoUnit.DAYS.between(d, LocalDate.now())
    val day = when {
        days <= 0L -> ""
        days == 1L -> "yesterday "
        days < 7L -> d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) + " "
        else -> d.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) + " " + d.dayOfMonth + " "
    }
    return day + Hm.of(minute)
}
