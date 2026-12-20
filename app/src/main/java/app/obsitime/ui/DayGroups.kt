package app.obsitime.ui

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
import androidx.compose.foundation.gestures.detectTapGestures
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
import app.obsi.core.ui.selectedFill
import app.obsitime.data.DayStrip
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
    return day.total - run.min + liveMinutes(startMs, nowMs)
}

/** The minute of today it is now, for strips that grow. */
fun minuteNow(nowMs: Long): Int = java.time.Instant.ofEpochMilli(nowMs).atZone(java.time.ZoneId.systemDefault()).let { it.hour * 60 + it.minute }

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
) {
    val segs = DayStrip.segments(day, nowMin, gaps)
    val colours = segs.mapNotNull { it.entry }.associate { it.id to pathColour(it.shown, rows) }
    // On a group card the lighter track vanishes; the small strip uses the outline tone so the 24 hours read.
    val track = if (gaps) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val dash = MaterialTheme.colorScheme.outline
    val tracked = TimeDates.duration(segs.filter { it.entry != null }.sumOf { it.minutes })
    Canvas(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = "The day as a strip, $tracked tracked" }
            .then(
                if (onTap == null) Modifier else Modifier.pointerInput(segs) {
                    detectTapGestures { o ->
                        val minute = (o.x / size.width * DayStrip.DAY).toInt()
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
) {
    val turn by animateFloatAsState(if (open) 180f else 0f, LocalSpring.current.spec(), label = "fold")
    val isToday = day.date == today
    val live = day.entries.any { it.running }
    val sorted = remember(entries) { entries.sortedByDescending { it.start } }
    GroupCard(modifier) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = if (open) "Fold" else "Open", onClick = onToggle)
                    .padding(start = Space.l, end = Space.l, top = Space.s)
                    .semantics { stateDescription = if (open) "Open" else "Folded" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(24.dp).rotate(turn), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(Space.m))
                Text(dayTitle(day.date, today), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (total != null) { if (total > 0) RowValue(TimeDates.duration(total)) }
                else if (live) LiveTotal(day, nowMs, runningStartMs)
                else if (day.total > 0) RowValue(TimeDates.duration(day.total))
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
                    sorted.forEach { e ->
                        androidx.compose.runtime.key(e.date, e.id) { EntryRow(
                            e, rows,
                            live = if (e.running) ({ liveDuration(nowMs() - runningStartMs) }) else null,
                            picked = if (picked.isEmpty()) null else key(e) in picked,
                            onClick = { onEntry(e) }, onHold = { onEntryHold(e) },
                        ) }
                    }
                }
            }
        }
    }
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
fun EntryRow(e: DayEntry, rows: Map<String, PathRow>, live: (() -> String)?, picked: Boolean?, onClick: () -> Unit, onHold: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colour = pathColour(e.shown, rows)
    val face = faceName(e.rating)
    val words = Tags.words(e.note)
    val tags = Tags.inNote(e.note)
    val time = "${TimeDates.hhmm(e.start)}–${if (e.running) "now" else TimeDates.hhmm(e.until)}"
    val line = listOfNotNull(time, face, tags.takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" }, words.ifBlank { null }).joinToString(" · ")
    val spoken = listOfNotNull(
        TimePaths.segments(e.shown).joinToString(", "),
        "${TimeDates.hhmm(e.start)} to ${if (e.running) "now" else TimeDates.hhmm(e.until)}",
        face, if (e.running) "running" else null, if (picked == true) "picked" else null,
    ).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().groupGap().height(IntrinsicSize.Min)
            .then(if (picked == true) Modifier.background(selectedFill()) else Modifier)
            .holdable(onHold, holdLabel = "More for this entry", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(if (e.running) 6.dp else 4.dp).fillMaxHeight().background(colour))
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
            Text("${TimeDates.hhmm(s.start)}–${TimeDates.hhmm(s.end)}", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        if (guess != null && onGuess != null) RowAction("${TimePaths.leafOf(guess)}?", onGuess)
        RowValue(TimeDates.duration(s.minutes))
        Spacer(Modifier.width(Space.l))
    }
}

private fun dashColour(c: Color) = c.copy(alpha = 0.8f)

/** Today's date in the form the store uses. */
fun todayYmd(): String = TimeDates.ymd(LocalDate.now())
