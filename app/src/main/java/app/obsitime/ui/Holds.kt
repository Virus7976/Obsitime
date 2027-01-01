package app.obsitime.ui

import app.obsi.core.ui.SmoothSheet
import app.obsi.core.time.PathRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.obsi.core.time.DayEntry
import app.obsi.core.time.Edit
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.Caption
import app.obsi.core.ui.CapsLabel
import app.obsi.core.ui.ChoiceCards
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.Space
import app.obsi.core.ui.Wheel
import app.obsitime.ObsiTimeApp
import app.obsitime.data.EntryMath
import app.obsitime.data.GoalCell
import app.obsitime.data.GoalNow
import app.obsitime.data.Goals
import app.obsitime.data.OffClock
import app.obsitime.data.StopResult
import app.obsitime.data.Streaks
import app.obsitime.data.Tags
import app.obsitime.data.WeekRules
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * The hold menu of an entry (brief "Obsi rules": tap = entry sheet, hold = this). Continue, Split and Delete on
 * top, how it went, then Edit, Add tag, Pick more, and the path's goal and colour. The running entry gets Stop,
 * Stop at… and Discard on top instead.
 */
@Composable
fun EntryHoldSheet(
    e: DayEntry,
    say: Say,
    onDismiss: () -> Unit,
    onEdit: (DayEntry) -> Unit,
    onStopped: (StopResult) -> Unit,
    onPickMore: ((DayEntry) -> Unit)? = null,
) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val scope = rememberCoroutineScope()
    val name = TimePaths.leafOf(e.shown).ifEmpty { e.shown }
    val row = s.rows[TimePaths.keyOf(e.shown)]
    val cell = GoalCell.parse(row?.goal)
    val goal = (cell as? GoalCell.Time)?.goal
    // The goal's run of days in a row, from the last four months in memory, said beside the goal.
    val today = s.today?.date ?: todayYmd()
    val history = if (goal != null) rememberDays(TimeDates.addDays(today, -120), today) else null
    val streak = remember(history, goal, e.shown, today, s.shared.weekStart, s.shared.daysOff) { if (goal != null && history != null) Streaks.words(goal, Streaks.of(goal, e.shown, history, today)) else null }
    // Continue ends what runs: Undo puts that back running. On the tracker's scope, since this sheet closes at once.
    val keep = remember { kotlinx.coroutines.CoroutineScope(app.tracker.scope.coroutineContext + kotlinx.coroutines.Dispatchers.Main) }
    val tiles = if (e.running) runningTiles(e, say, onStopped = onStopped) else listOf(
        HoldTile("Continue", Icons.Rounded.PlayArrow) {
            keep.launch {
                runCatching { app.tracker.startWithUndo(e.shown) }
                    .onSuccess { u -> if (u != null) say.show("Started $name", "Undo") { app.tracker.undoStart(u) } else say.show("$name is already running") }
                    .onFailure { say.show("Could not start it") }
            }
        },
        HoldTile("Split", Icons.Rounded.ContentCut, step = if (e.min >= 2) "split" else null) { say.show("Too short to split") },
        HoldTile("Delete", Icons.Rounded.Delete) {
            scope.launch {
                val gone = app.tracker.removeNow(e.date, e.id) ?: return@launch
                say.show("Deleted $name", "Undo") { app.tracker.restore(e.date, gone) }
            }
        },
    )
    val rows = listOfNotNull(
        HoldRow("Add tag", Icons.Rounded.Sell, step = "tag"),
        onPickMore?.let { pm -> HoldRow("Pick more", Icons.Rounded.CheckCircle) { pm(e) } },
        HoldRow(if (goal?.atLeast == false) "Limit" else "Goal", Icons.Rounded.Flag, value = cell?.let { c -> listOfNotNull(c.words, streak).joinToString(" · ") } ?: "Set a goal", step = "goal"),
        HoldRow("Colour", Icons.Rounded.Palette, step = "colour"),
        HoldRow(if (row?.archived == true) "Bring back to the picker" else "Archive path", Icons.Rounded.Archive) {
            val r = row ?: PathRow.empty(e.shown)
            app.tracker.saveRow(r.copy(archived = !r.archived))
            say.show(if (r.archived) "Back in the picker" else "Archived ${r.path}")
        },
        // Off the clock: the whole path (Sleep), or this one entry when it has #off.
        s.clock.isOff(e.shown).let { off ->
            HoldRow("Off the clock", Icons.Rounded.Bedtime, value = if (off) "Yes" else if (Tags.has(e.note, OffClock.TAG)) "This entry" else "No") {
                app.tracker.setOffClock(e.shown, s.clock.switchFor(e.shown, !off))
                say.show(if (off) "$name counts again" else "$name is off the clock")
            }
        },
    )
    HoldSheet(
        title = breadcrumb(e.shown),
        subtitle = "${TimeDates.hhmm(e.start)}–${if (e.running) "now" else TimeDates.hhmm(e.until)}" + if (e.running) "" else " · ${TimeDates.duration(e.min)}",
        tiles = tiles, rows = rows, onDismiss = onDismiss,
        extra = if (s.shared.rating == "off") null else ({
            RatingRow(e.rating, { r -> app.tracker.rate(e.date, e.id, r); onDismiss(); say.show(faceName(r)?.let { "Rated $it" } ?: "Rating cleared") })
        }),
        steps = { step, back, close ->
            when (step) {
                "split" -> ClockStep("Split at", EntryMath.middle(e.start, e.until), onBack = back, saveLabel = "Split", caption = "${TimeDates.hhmm(e.start)}–${TimeDates.hhmm(e.until)}") { m, _ ->
                    val at = EntryMath.splitAt(e.start, e.until, m)
                    if (at == null) say.show("Pick a time inside the entry") else { app.tracker.split(e.date, e, at); close(); say.show("Split at ${TimeDates.hhmm(m)}") }
                }
                "stopAt" -> ClockStep("Stop at", minuteNow(System.currentTimeMillis()), onBack = back, saveLabel = "Stop", caption = "Started ${TimeDates.hhmm(e.start)}") { m, _ ->
                    close()
                    scope.launch { onStopped(app.tracker.stopInApp(stopTime(e, m))) }
                }
                "tag" -> TagPickPanel(s.tagsFor(e.shown), onPick = { t ->
                    app.tracker.edit(e.date, e.id, Edit(note = Tags.add(e.note, t))); close(); say.show("Tagged #$t")
                }, onBack = back)
                "goal" -> GoalEditor(e.shown, cell, onBack = back) { c -> saveGoal(app, say, e.shown, cell, c); close() }
                "colour" -> ColourStep(e.shown, row?.colour.orEmpty(), onBack = back) { hex ->
                    val r = row ?: PathRow.empty(e.shown)
                    app.tracker.saveRow(r.copy(colour = hex)); close()
                }
            }
        },
    )
}

/** The moment for "Stop at" a time of day: today, or the day before when that time has not come yet today. */
fun stopTime(run: DayEntry, minute: Int): LocalDateTime {
    val now = LocalDateTime.now()
    var t = now.toLocalDate().atStartOfDay().plusMinutes(minute.toLong())
    if (t.isAfter(now)) t = t.minusDays(1)
    return t
}

@Composable
private fun runningTiles(e: DayEntry, say: Say, stopLabel: String = "Stop", onStopped: (StopResult) -> Unit): List<HoldTile> {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val scope = rememberCoroutineScope()
    val name = TimePaths.leafOf(e.shown).ifEmpty { e.shown }
    return listOf(
        HoldTile(stopLabel, Icons.Rounded.Stop) { scope.launch { onStopped(app.tracker.stopInApp()) } },
        HoldTile("Stop at…", Icons.Rounded.Schedule, step = "stopAt"),
        HoldTile("Discard", Icons.Rounded.Delete) {
            scope.launch {
                val gone = app.tracker.discardRunning() ?: return@launch
                say.show("Discarded $name", "Undo") { app.tracker.restore(gone.first, gone.second) }
            }
        },
    )
}

/**
 * The hold menu of Stop: stop without being asked, stop at an earlier time, or discard the run as a mis-tap.
 * Then the entry's own things. (Switch task has its own button beside Stop.)
 */
@Composable
fun StopHoldSheet(run: DayEntry, say: Say, onDismiss: () -> Unit, onEdit: (DayEntry) -> Unit, onStopped: (StopResult) -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val scope = rememberCoroutineScope()
    HoldSheet(
        title = breadcrumb(run.shown),
        subtitle = "Since ${startedAt(run.date, run.start)}",
        tiles = runningTiles(run, say, stopLabel = if (app.tracker.asksAfterStop()) "Stop, no rating" else "Stop") { r -> onStopped(if (r is StopResult.Ended) StopResult.NotRunning.also { say.show("Stopped") } else r) },
        rows = listOf(
            HoldRow("Add tag", Icons.Rounded.Sell, step = "tag"),
            HoldRow("Colour", Icons.Rounded.Palette, step = "colour"),
        ),
        onDismiss = onDismiss,
        steps = { step, back, close ->
            when (step) {
                "stopAt" -> ClockStep("Stop at", minuteNow(System.currentTimeMillis()), onBack = back, saveLabel = "Stop", caption = "Started ${TimeDates.hhmm(run.start)}") { m, _ ->
                    close()
                    scope.launch { onStopped(app.tracker.stopInApp(stopTime(run, m))) }
                }
                "tag" -> TagPickPanel(s.tagsFor(run.shown), onPick = { t -> app.tracker.edit(run.date, run.id, Edit(note = Tags.add(run.note, t))); close(); say.show("Tagged #$t") }, onBack = back)
                "colour" -> {
                    val row = s.rows[TimePaths.keyOf(run.shown)]
                    ColourStep(run.shown, row?.colour.orEmpty(), onBack = back) { hex ->
                        app.tracker.saveRow((row ?: PathRow.empty(run.shown)).copy(colour = hex)); close()
                    }
                }
            }
        },
    )
}

/**
 * The hold menu of Start: start a few minutes back, or start with a focus ping ("Start for 25 min": one ping
 * when the time is up, the entry keeps running). Every choice then opens the path picker. Then the two things
 * about the day itself: add a past entry, and day off.
 */
@Composable
fun StartHoldSheet(
    dayOff: Boolean, onDismiss: () -> Unit, onPick: (minutesAgo: Int, focus: Int) -> Unit, onAddPast: () -> Unit, onDayOff: (Boolean) -> Unit,
    today: String = todayYmd(), offUntil: String? = null, onDayOffUntil: ((String) -> Unit)? = null,
) {
    // Day off, held: days off until a date, as one range. Its value says how long the days off run.
    val until = offUntil?.takeIf { dayOff && it > today }
    HoldSheet(
        title = "Start",
        subtitle = null,
        tiles = listOf(5, 15, 30).map { m -> HoldTile("$m min ago", Icons.Rounded.History) { onPick(m, 0) } },
        rows = listOf(
            HoldRow("Start for 25 min", Icons.Rounded.Timer) { onPick(0, 25) },
            HoldRow("Start for 50 min", Icons.Rounded.Timer) { onPick(0, 50) },
            HoldRow("Start for…", Icons.Rounded.Timer, step = "focus"),
            HoldRow("Add past entry", Icons.AutoMirrored.Rounded.Undo) { onAddPast() },
            HoldRow(
                "Day off", Icons.Rounded.BeachAccess, value = if (until != null) "Until ${WeekRules.dayWords(today, until)}" else if (dayOff) "On" else null,
                hold = if (onDayOffUntil != null) "until" else null, holdLabel = "Day off until a date",
            ) { onDayOff(!dayOff) },
        ),
        onDismiss = onDismiss,
        steps = { step, back, close ->
            if (step == "focus") MinutesStep("Start for", 45, onBack = back) { m -> close(); onPick(0, m) }
            if (step == "until" && onDayOffUntil != null) UntilStep(today, until ?: WeekRules.weekEnd(today, WeekRules.current), onBack = back) { d -> close(); onDayOffUntil(d) }
        },
    )
}

/**
 * Day off until a date: the phone's own calendar, today and later only, opening on [initial] (the end of the week, or
 * where the days off end now). Save marks every day from today to the one picked as one range.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun UntilStep(today: String, initial: String, onBack: () -> Unit, onSave: (String) -> Unit) {
    fun utc(d: String) = TimeDates.parseYmd(d)?.atStartOfDay(java.time.ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    fun ymd(ms: Long) = TimeDates.ymd(java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneOffset.UTC).toLocalDate())
    val st = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = utc(maxOf(initial, today)),
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = ymd(utcTimeMillis) >= today
        },
    )
    val picked = st.selectedDateMillis?.let { ymd(it) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SheetHeader("Day off until", onBack = onBack)
        androidx.compose.material3.DatePicker(st, title = null, headline = null, showModeToggle = false)
        PillButton(if (picked == null || picked == today) "Day off today" else "Day off until ${WeekRules.dayWords(today, picked)}", { onSave(picked ?: today) })
        Caption("No reminders on those days, and goals and streaks wait for you.")
    }
}

/**
 * Holding the running task: "I switched a while ago". 5, 15 or 30 minutes back, or a time on the wheel, then the
 * picker; what ran ends at that moment and the new one starts there.
 */
@Composable
fun SwitchBackSheet(onDismiss: () -> Unit, onPick: (minutesAgo: Int) -> Unit) {
    HoldSheet(
        title = "Switched earlier",
        subtitle = "What runs now ends then",
        tiles = listOf(5, 15, 30).map { m -> HoldTile("$m min ago", Icons.Rounded.History) { onPick(m) } },
        rows = listOf(HoldRow("At a time…", Icons.Rounded.Schedule, step = "at")),
        onDismiss = onDismiss,
        steps = { step, back, close ->
            if (step == "at") ClockStep("Switched at", minuteNow(System.currentTimeMillis()), onBack = back, saveLabel = "Next") { m, _ ->
                val ago = minuteNow(System.currentTimeMillis()) - m
                if (ago <= 0 || ago > 24 * 60) return@ClockStep
                close(); onPick(ago)
            }
        },
    )
}

/** Picks a length in minutes, 5 to 240 in steps of 5, on one core wheel. */
@Composable
fun MinutesStep(title: String, minutes: Int, onBack: () -> Unit, onSave: (Int) -> Unit) {
    var i by remember { mutableIntStateOf((minutes / 5 - 1).coerceIn(0, 47)) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SheetHeader(title, onBack = onBack)
        Box(Modifier.fillMaxWidth().height(184.dp)) { Wheel(48, i, { i = it }, Modifier.fillMaxWidth()) { TimeDates.duration((it + 1) * 5) } }
        PillButton("Next", { onSave((i + 1) * 5) })
        Caption("One ping when the time is up. It keeps running until you stop it.")
    }
}

/**
 * Opens a path's colour from anywhere in the app (a held path in the picker, Review, the running block, "Colour"
 * after a new path starts). The app frame shows [PathColourSheet] while [ask] holds a path.
 */
object PathColour {
    val ask = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    fun open(path: String) { if (path.isNotBlank()) ask.value = TimePaths.cleanPath(path) }
}

/** [ColourStep] in a sheet of its own. A pick saves at once and shows everywhere: log, day strip, widget, picker. */
@Composable
fun PathColourSheet(path: String, onDismiss: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val sheet = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val row = s.rows[TimePaths.keyOf(path)]
    SmoothSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        ColourStep(path, row?.colour.orEmpty(), onBack = null) { hex ->
            app.tracker.saveRow((row ?: PathRow.empty(path)).copy(colour = hex))
            onDismiss()
        }
    }
}

/** A path's colour from the plugin's set; None lets it take its parent's. */
@Composable
fun ColourStep(path: String, current: String, onBack: (() -> Unit)?, onSave: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SheetHeader("Colour", subtitle = breadcrumb(path), onBack = onBack)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            PALETTE.forEach { hex ->
                val c = Color(android.graphics.Color.parseColor(hex))
                val picked = current.equals(hex, true)
                Box(
                    Modifier.size(48.dp).background(c, CircleShape)
                        .then(if (picked) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                        .clickable(onClickLabel = "Use this colour") { onSave(hex) }
                        .semantics { contentDescription = if (picked) "Colour $hex, picked" else "Colour $hex" },
                )
            }
            Box(
                Modifier.size(48.dp).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).clickable { onSave("") },
                contentAlignment = Alignment.Center,
            ) { Text("None", style = MaterialTheme.typography.labelSmall) }
        }
        Caption("Paths under it take its colour, unless they have their own.")
    }
}
