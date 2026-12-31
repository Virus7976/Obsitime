package app.obsitime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.AddRow
import app.obsi.core.ui.Caption
import app.obsi.core.ui.CapsLabel
import app.obsi.core.ui.EmptyState
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.Section
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.ValueRing
import app.obsi.core.ui.Wheel
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Goal
import app.obsitime.data.GoalCell
import app.obsitime.data.GoalNow
import app.obsitime.data.GoalNowItem
import app.obsitime.data.Goals
import app.obsitime.data.Plan
import app.obsitime.data.SettingChoices
import app.obsitime.system.GoalNudge
import app.obsitime.system.RunAlarms
import java.time.DayOfWeek
import kotlinx.coroutines.launch

private val WEEK = listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

/** A pick-one row of short choices, like Clock's repeat days: the segmented row Material uses for this. */
@Composable
private fun <T> Segments(choices: List<Pair<T, String>>, picked: T, onPick: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        choices.forEachIndexed { i, (v, label) ->
            SegmentedButton(selected = v == picked, onClick = { onPick(v) }, shape = SegmentedButtonDefaults.itemShape(i, choices.size)) { Text(label) }
        }
    }
}

/**
 * Sets a path's goal, written into the Goal column of ObsiTime.md the way Hours writes it, so the desktop shows
 * the same goal: time ("≥ 1h day Mon-Fri", "≤ 30m day", "≥ 10h week") or a count ("5 times a day"). A count is
 * per day, as Hours counts it; a count's weekly step, when Hours set one, is kept.
 */
@Composable
fun GoalEditor(path: String, current: GoalCell?, onBack: (() -> Unit)?, onSave: (GoalCell?) -> Unit) {
    val time = (current as? GoalCell.Time)?.goal
    val count = (current as? GoalCell.Count)?.goal
    var kind by remember { mutableStateOf(if (count != null) "count" else "time") }
    var atLeast by remember { mutableStateOf(time?.atLeast ?: true) }
    // Day, week or month, as Hours has them: a month goal set on the computer opens as a month goal.
    var per by remember { mutableStateOf(time?.per?.takeIf { it == "week" || it == "month" } ?: "day") }
    val start = time?.minutes ?: 60
    val h0 = (start / 60).coerceIn(0, Goals.maxHours(per))
    val m0 = (start % 60) / 5
    var h by remember { mutableIntStateOf(h0) }
    var m by remember { mutableIntStateOf(m0) }
    // Every day is all seven picked; the cell then says no days at all.
    var days by remember { mutableStateOf(time?.days?.takeIf { it.isNotEmpty() } ?: WEEK.toSet()) }
    var times by remember { mutableIntStateOf(((count?.base ?: 3) - 1).coerceIn(0, 49)) }
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        SheetHeader("Goal", subtitle = breadcrumb(path), onBack = onBack)
        Segments(listOf("time" to "Time", "count" to "Times done"), kind) { kind = it }
        if (kind == "time") {
            Segments(listOf(true to "At least", false to "At most"), atLeast) { atLeast = it }
            CapsLabel(if (atLeast) "How long" else "No more than")
            Row(Modifier.fillMaxWidth().height(168.dp), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                // A new wheel when the range changes (a day has 24 hours, a week or month up to 168).
                androidx.compose.runtime.key(per == "day") {
                    Wheel(Goals.maxHours(per) + 1, h, { h = it }, Modifier.weight(1f)) { "${it}h" }
                }
                Wheel(12, m, { m = it }, Modifier.weight(1f)) { "${it * 5}m" }
            }
            CapsLabel("Every")
            Segments(listOf("day" to "Day", "week" to "Week", "month" to "Month"), per) { per = it; h = h.coerceAtMost(Goals.maxHours(it)) }
            if (per == "day") {
                CapsLabel("On")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    WEEK.forEach { d ->
                        val on = d in days
                        FilterChip(
                            selected = on,
                            // The last day picked stays: a goal on no day is no goal.
                            onClick = { days = if (on) (days - d).ifEmpty { days } else days + d },
                            label = { Text(d.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)) },
                            leadingIcon = if (on) ({ androidx.compose.material3.Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null,
                        )
                    }
                }
            }
            val minutes = Goals.wheelMinutes(time?.minutes, h0, m0, h, m)
            val goal = Goal(atLeast, minutes, per, if (per == "day" && days.size < 7) days else emptySet())
            Caption(if (minutes > 0) goal.words + "." else "Pick how long.")
            PillButton("Save", { onSave(GoalCell.Time(goal)) }, Modifier.padding(top = Space.s), enabled = minutes > 0)
        } else {
            CapsLabel("Times a day")
            Row(Modifier.fillMaxWidth().height(168.dp)) { Wheel(50, times, { times = it }, Modifier.weight(1f)) { "${it + 1}" } }
            val g = Plan.CountGoal(times + 1, count?.step ?: 0, count?.since)
            Caption("${GoalNow.countWords(g)}. Count with +1 on today's card, here or in Hours.")
            PillButton("Save", { onSave(GoalCell.Count(g)) }, Modifier.padding(top = Space.s))
        }
        if (current != null) PillButton("Remove goal", { onSave(null) }, tone = PillTone.Quiet)
    }
}

/** Saves [cell] as [path]'s goal and says so, with Undo back to what it was. Nothing changed: nothing is written. */
fun saveGoal(app: ObsiTimeApp, say: Say, path: String, before: GoalCell?, cell: GoalCell?) {
    if (!GoalNow.changed(before, cell)) return
    app.tracker.setGoalCell(path, cell)
    val name = TimePaths.leafOf(path).ifEmpty { path }
    say.show(if (cell != null) "$name: ${cell.words}" else "Goal removed from $name", "Undo") { app.tracker.setGoalCell(path, before) }
}

/** [GoalEditor] in a sheet of its own, from Settings › Goals, today's card or Review. */
@Composable
fun GoalSheet(path: String, say: Say, onDismiss: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val current = GoalCell.parse(s.rows[TimePaths.keyOf(path)]?.goal)
    SmoothSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        GoalEditor(path, current, onBack = null) { cell -> saveGoal(app, say, path, current, cell); onDismiss() }
    }
}

/** This week so far (week start from Settings › Plan) with today's fresh copy; null while it is being read. */
@Composable
fun rememberWeekSoFar(today: Day?): List<Day>? {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    val date = today?.date ?: return null
    val dates = remember(date, phone.planWeekMonday) { GoalNow.weekSoFar(date, GoalNow.weekStart(phone.planWeekMonday)) }
    if (dates.size == 1) return listOf(today)
    val before = rememberDays(dates.first(), TimeDates.addDays(date, -1)) ?: return null
    if (before.size != dates.size - 1) return null
    return remember(before, today) { GoalNow.withToday(before, today) }
}

/** The ring every goal row carries: how far along, a tick once reached, "!" over a limit. */
@Composable
fun GoalRing(g: GoalNowItem, modifier: Modifier = Modifier) {
    ValueRing(
        goalRingText(g.done, g.target, g.over), g.fill, modifier,
        color = if (g.over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        label = g.value + if (g.over) ", over the limit" else "",
    )
}

/**
 * Today's time goals on today's card, as in Hours' Today pane: what is left, and a ring. A tap starts that path,
 * so the goal is one tap from being worked on. Count goals keep their own +1 rows on the card.
 */
@Composable
fun GoalRows(items: List<GoalNowItem>, running: String?, say: Say) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    items.filter { !it.count }.forEach { g ->
        val name = TimePaths.leafOf(g.path).ifEmpty { g.path }
        val runs = running != null && TimePaths.isUnder(running, g.path)
        ListRow(
            name,
            subtitle = listOfNotNull(g.status, if (g.per == "week") "this week" else null, if (runs) "running" else null).joinToString(" · "),
            icon = Icons.Rounded.Flag,
            value = g.value,
            onClick = if (runs) null else ({
                app.tracker.scope.launch {
                    runCatching { app.tracker.startWithUndo(g.path) }
                        .onSuccess { u -> if (u != null) say.show("Started $name", "Undo") { app.tracker.undoStart(u) } }
                        .onFailure { say.show("Could not start it") }
                }
            }),
            trailing = { GoalRing(g, Modifier.padding(start = Space.s, end = Space.s)) },
        )
    }
}

/**
 * Settings › Goals: every goal in one place, with how far along it is now, and the goal notifications. Tap a
 * goal to change or remove it; Add a goal picks a path first. The same goals show on each path's own page, on
 * the time log and in Review.
 */
@Composable
fun GoalsScreen(say: Say, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val ctx = LocalContext.current
    val s by app.tracker.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    val week = rememberWeekSoFar(s.today)
    var open by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var reachedOn by remember { mutableStateOf(RunAlarms.goalOn(ctx)) }
    val now = remember(s.rows, s.today, week, s.counts) { GoalNow.all(s.rows, s.today, week, s.counts) }
    // Every goal set, also those not counting today (a weekday goal on Saturday) or by the month.
    val set = remember(s.rows) {
        s.rows.values.filter { !it.archived }.mapNotNull { r -> GoalCell.parse(r.goal)?.let { r.path to it } }.sortedBy { it.first.lowercase() }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Goals", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            if (set.isEmpty()) EmptyState(Icons.Rounded.Flag, "No goals yet", "A goal is time or a count for a path, by the day or the week. It shows on the timer, the time log, the plan and Review.")
            Section("Your goals", footer = "Saved in ObsiTime.md, so Hours on the computer shows the same goals. A goal counts its path and every path under it.") {
                set.forEach { (path, cell) ->
                    val g = now.firstOrNull { TimePaths.keyOf(it.path) == TimePaths.keyOf(path) }
                    ListRow(
                        TimePaths.leafOf(path).ifEmpty { path },
                        subtitle = listOfNotNull(cell.words, g?.status).joinToString(" · "),
                        value = g?.value,
                        onClick = { open = path },
                        trailing = g?.let { { GoalRing(it, Modifier.padding(start = Space.s, end = Space.s)) } },
                    )
                }
                AddRow("Add a goal") { picking = true }
            }
            Section("Notifications", footer = "Quiet notifications, no sound. The evening one comes once, only on a day a goal is still open.") {
                SwitchRow("Goal reached", "One ping when a path reaches its daily goal or limit", reachedOn) { on ->
                    RunAlarms.setGoalOn(ctx, on); reachedOn = on; app.tracker.refresh()
                }
                SwitchRow("Goals still open", "An evening reminder when a daily goal is behind", phone.goalNudge) { on ->
                    app.phone.update { it.copy(goalNudge = on) }
                    GoalNudge.arm(app)
                }
                if (phone.goalNudge) TextRow("Remind at", phone.goalNudgeAt, "20:00") { v ->
                    SettingChoices.clockOrNull(v)?.let { t -> app.phone.update { it.copy(goalNudgeAt = t) }; GoalNudge.arm(app) }
                }
            }
        }
    }
    if (picking) PathPickerSheet(
        title = "Goal for", known = s.known, recents = s.recents, rows = s.rows,
        onDismiss = { picking = false },
        onPick = { p, _ -> picking = false; TimePaths.cleanPath(p).takeIf { it.isNotEmpty() }?.let { open = it } },
    )
    open?.let { p -> GoalSheet(p, say, onDismiss = { open = null }) }
}
