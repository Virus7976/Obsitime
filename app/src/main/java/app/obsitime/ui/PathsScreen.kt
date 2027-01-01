package app.obsitime.ui

import app.obsi.core.ui.GroupLabel
import app.obsi.core.time.Aim
import app.obsi.core.time.Aims
import app.obsi.core.time.DailyTask
import app.obsi.core.time.DailyTasks
import app.obsitime.data.Pyramid
import app.obsitime.data.PyramidOffers
import app.obsitime.data.OfferDay
import app.obsitime.data.SetupOffer
import app.obsi.core.ui.rememberSheetOrigin
import app.obsi.core.ui.sheetOrigin
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import app.obsitime.data.GoalCell
import app.obsitime.data.GoalNow
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CallMerge
import app.obsi.core.ui.RowAction
import app.obsitime.data.CountsFor
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.EmptyState
import app.obsi.core.ui.GroupCard
import app.obsitime.data.Details
import androidx.compose.material.icons.automirrored.rounded.Notes
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PathDot
import app.obsi.core.ui.SearchField
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SheetPages
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.TextStep
import app.obsi.core.ui.pathColour
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Ranges
import app.obsitime.data.Money
import app.obsitime.data.Alongside
import app.obsitime.data.Rounding
import androidx.compose.material.icons.rounded.Payments
import app.obsitime.system.Shortcuts

/** The colours offered for a path. The same set the plugin offers. */
val PALETTE = listOf("#4c7bd9", "#2fa36b", "#d9534f", "#e0a030", "#8e6bd9", "#2aa5b8", "#d96bb0", "#7a8594")

/**
 * Paths (design §8), as the goal pyramid: each aim on top with its ring (how steadily its paths were kept over four
 * weeks) and how long is left, the paths that serve it under it, and under a path (its chevron) the daily tasks that
 * make up the bottom. Paths under no aim follow as "Other paths", as the tree always was, with this week's time,
 * colours and favourites. Hold and drag a path onto an aim to put it there, or a daily task onto another path.
 * Search looks at every level. ⋮ adds an aim or a daily task.
 */
@Composable
fun PathsScreen(say: Say, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    val todayStr = s.today?.date ?: TimeDates.ymd(java.time.LocalDate.now())
    val weekRange = Ranges.of("week", todayStr)
    val week = rememberDays(weekRange.from, minOf(weekRange.to, s.today?.date ?: weekRange.to)).orEmpty()
    val totals = remember(week) { HashMap<String, Int>().also { m -> week.forEach { d -> d.rolled.forEach { (k, v) -> m[k] = (m[k] ?: 0) + v } } } }
    val all = remember(s.known, s.rows, s.aims, s.tasks) {
        (s.known + s.rows.values.map { it.path } + s.aims.flatMap { it.paths } + s.tasks.map { it.path }.filter { it.isNotEmpty() })
            .flatMap { TimePaths.ancestors(it) }.distinctBy { TimePaths.keyOf(it) }.sortedBy { it.lowercase() }
    }
    val tree = remember(s.aims, all, s.tasks) { Pyramid.tree(s.aims, all, s.tasks) }
    val q = query.trim()
    fun extra(p: String) = s.rows[TimePaths.keyOf(p)]?.let { r -> r.keywords + r.aliases }.orEmpty()
    fun taskHit(t: DailyTask) = Pyramid.matches(q, t.name)
    fun pathHit(p: String) = q.isEmpty() || TimePaths.matchPath(q, p, extra(p)) > 0 || tree.tasksByPath[TimePaths.keyOf(p)].orEmpty().any(::taskHit)
    // The aims' rings: four weeks of days, read once.
    val month = rememberDays(TimeDates.addDays(todayStr, -(Pyramid.STRENGTH_DAYS - 1)), todayStr).orEmpty()
    val byDate = remember(month) { month.associateBy { it.date } }
    val today = java.time.LocalDate.parse(todayStr)
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var taskSheet by remember { mutableStateOf<Pair<DailyTask?, String>?>(null) }
    var aimSheet by remember { mutableStateOf<Aim?>(null) }
    var newAim by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val drag = remember { PyrDrag() }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val menuOrigin = rememberSheetOrigin()

    fun dropPath(p: String, target: String) {
        val to = when {
            target.startsWith("aim:") -> target.removePrefix("aim:")
            target == "other" -> null
            else -> return
        }
        val was = Aims.aimOf(s.aims, p)?.name
        if (was != null && to != null && Aims.key(was) == Aims.key(to)) return
        app.tracker.scope.launch {
            runCatching { app.tracker.movePathToAim(p, to) }
                .onSuccess { say.show(if (to == null) "${TimePaths.leafOf(p)} is under no aim" else "${TimePaths.leafOf(p)} serves $to", "Undo") { app.tracker.scope.launch { runCatching { app.tracker.movePathToAim(p, was) } } } }
                .onFailure { say.show(it.message?.takeIf { m -> m.length < 120 } ?: "Not moved") }
        }
    }
    fun dropTask(t: DailyTask, target: String) {
        val to = when {
            target.startsWith("path:") -> all.firstOrNull { TimePaths.keyOf(it) == target.removePrefix("path:") } ?: return
            target == "loose" -> ""
            else -> return
        }
        if (TimePaths.keyOf(to) == TimePaths.keyOf(t.path)) return
        app.tracker.scope.launch {
            runCatching { app.tracker.saveTask(t.copy(path = to, minutes = if (to.isEmpty()) 0 else t.minutes)) }
                .onSuccess { say.show(if (to.isEmpty()) "${t.name} has no path" else "${t.name} is under ${TimePaths.leafOf(to)}", "Undo") { app.tracker.scope.launch { runCatching { app.tracker.saveTask(t) } } } }
                .onFailure { say.show(it.message?.takeIf { m -> m.length < 120 } ?: "Not moved") }
        }
    }

    @Composable
    fun PathLine(p: String, depth: Int) {
        val row = s.rows[TimePaths.keyOf(p)]
        val key = TimePaths.keyOf(p)
        val tasks = tree.tasksByPath[key].orEmpty()
        val show = key in expanded || (q.isNotEmpty() && tasks.any(::taskHit))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(dropTint(drag.over == "path:$key" && drag.item is DailyTask))
                .dropTarget(drag, "path:$key")
                .dragSource(drag, p, TimePaths.leafOf(p)) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) }
                .clickable { open = p }.heightIn(min = 48.dp).padding(end = Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IndentGuides(depth)
            Spacer(Modifier.width(Space.s))
            PathDot(pathColour(p, s.rows), size = 10)
            Spacer(Modifier.width(Space.m))
            // Under the name, what is set on it: its goal, or that it is archived.
            val sub = listOfNotNull(GoalCell.parse(row?.goal)?.words, if (s.clock.isOff(p)) "Off the clock" else null, if (row?.archived == true) "Archived" else null).joinToString(" · ")
            Column(Modifier.weight(1f).padding(vertical = Space.xs)) {
                Text(if (q.isEmpty()) TimePaths.leafOf(p) else p, style = MaterialTheme.typography.bodyLarge,
                    color = if (row?.archived == true) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (phone.favourites.any { TimePaths.keyOf(it) == key }) Text("★ ", color = MaterialTheme.colorScheme.primary)
            totals[key]?.let { Text(TimeDates.duration(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            // The chevron: its daily tasks, only on a path that has some (add one from the path's page).
            if (tasks.isNotEmpty()) IconButton(onClick = { expanded = expanded.toggle(key) }, modifier = Modifier.size(48.dp)) {
                Icon(
                    if (show) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    if (show) "Hide daily tasks" else if (tasks.size == 1) "1 daily task" else "${tasks.size} daily tasks",
                    tint = MaterialTheme.colorScheme.primary,
                )
            } else Spacer(Modifier.width(48.dp))
        }
        if (show) {
            tasks.filter { q.isEmpty() || taskHit(it) || TimePaths.matchPath(q, p, extra(p)) > 0 }.forEach { t -> TaskLine(t, depth + 1, drag, onOpen = { taskSheet = t to p }) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) } }
            GhostAdd("Daily task", depth + 1) { taskSheet = null to p }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
            SheetHeader("Paths", onBack = onBack, modifier = Modifier.padding(end = 4.dp), trailing = {
                Box(Modifier.sheetOrigin(menuOrigin)) {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.MoreVert, "More") }
                    androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        androidx.compose.material3.DropdownMenuItem(text = { Text("Add an aim") }, onClick = { menu = false; newAim = true })
                        androidx.compose.material3.DropdownMenuItem(text = { Text("Add a daily task") }, onClick = { menu = false; taskSheet = null to "" })
                    }
                }
            })
            SearchField(query, { query = it }, "Search aims, paths and tasks", Modifier.padding(horizontal = Space.gutter, vertical = Space.s))
            if (all.isEmpty() && s.aims.isEmpty() && s.tasks.isEmpty()) EmptyState(Icons.Rounded.AccountTree, "No paths yet", "Start one from the Time log. Type a path like School/Math to make it.")
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, bottom = 40.dp)) {
                // When to ask for an entry's note and tags. Shared with Hours (ask-details in the settings note).
                if (q.isEmpty()) item("ask") {
                    GroupCard(Modifier.padding(bottom = Space.s)) {
                        ChoiceRow(
                            "Ask for details", Details.Mode.entries.map { it.id to it.label }, s.askDetails.id,
                            subtitle = "A note and tags for each entry",
                        ) { id -> app.tracker.setAskDetails(Details.Mode.of(id)) }
                        // Learned setup on or off, one row: the app offering a change it saw in your days.
                        SwitchRow("Setup tips", "Offer a setting when your days show a pattern", phone.setupTips) { on ->
                            app.phone.update { it.copy(setupTips = on) }
                        }
                    }
                }
                // The top of the pyramid: each aim, then its paths and their daily tasks.
                tree.aims.forEach { node ->
                    val a = node.aim
                    val paths = node.paths.filter(::pathHit)
                    if (q.isNotEmpty() && paths.isEmpty() && !Pyramid.matches(q, a.name, a.becoming)) return@forEach
                    item("aim:" + Aims.key(a.name)) {
                        val strength = remember(a, byDate, s.tasks) { Pyramid.strength(a, byDate, today, { s.shared.isDayOff(it) }) }
                        AimHeader(a, strength, today, drag.over == "aim:${a.name}" && drag.item is String, Modifier.dropTarget(drag, "aim:${a.name}")) { aimSheet = a }
                    }
                    items(paths, key = { "a:" + Aims.key(a.name) + ":" + TimePaths.keyOf(it) }) { p -> PathLine(p, if (q.isEmpty()) Pyramid.depthUnder(a, p) + 1 else 1) }
                }
                if (q.isEmpty() && s.aims.isEmpty() && s.vault) item("add-aim") { GhostAdd("Aim: what your paths are for", 0) { newAim = true } }
                val other = tree.other.filter(::pathHit)
                if (other.isNotEmpty() || drag.item is String) item("other-head") {
                    GroupLabel(
                        if (tree.aims.isEmpty()) (if (other.size == 1) "1 path" else "${other.size} paths") else "Other paths",
                        Modifier.clip(RoundedCornerShape(12.dp)).background(dropTint(drag.over == "other" && drag.item is String)).dropTarget(drag, "other"),
                        trailing = if (totals.isNotEmpty()) "This week" else null,
                    )
                }
                items(other, key = { "o:" + TimePaths.keyOf(it) }) { p -> PathLine(p, if (q.isEmpty()) TimePaths.segments(p).size - 1 else 0) }
                // Daily tasks on no path (or on one not shown): the bottom, on their own.
                val loose = tree.loose.filter { q.isEmpty() || taskHit(it) }
                if (loose.isNotEmpty() || drag.item is DailyTask) item("loose-head") {
                    GroupLabel("Daily tasks", Modifier.clip(RoundedCornerShape(12.dp)).background(dropTint(drag.over == "loose" && drag.item is DailyTask)).dropTarget(drag, "loose"))
                }
                items(loose, key = { "t:" + DailyTasks.key(it.name) }) { t -> TaskLine(t, 0, drag, onOpen = { taskSheet = t to t.path }) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) } }
                if (q.isEmpty() && s.vault && (s.tasks.isEmpty() || loose.isNotEmpty())) item("add-task") { GhostAdd("Daily task", 0) { taskSheet = null to "" } }
            }
        }
        // What a drag carries, under the finger.
        drag.item?.let {
            var root by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
            Box(Modifier.fillMaxSize().onGloballyPositioned { c -> root = c.positionInWindow() }) {
                Text(
                    drag.label,
                    Modifier.offset { IntOffset((drag.at.x - root.x).roundToInt() - 40, (drag.at.y - root.y).roundToInt() - 90) }
                        .clip(CircleShape).background(MaterialTheme.colorScheme.inverseSurface).padding(horizontal = Space.m, vertical = Space.s),
                    color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
    drag.onDrop = { item, target -> when (item) { is String -> dropPath(item, target); is DailyTask -> dropTask(item, target) } }
    open?.let { p -> PathSheet(p, s.rows[TimePaths.keyOf(p)] ?: PathRow.empty(p), say, onClose = { open = null }) }
    taskSheet?.let { (t, p) -> TaskSheet(t, p, say, onClose = { taskSheet = null }) }
    aimSheet?.let { a -> AimSheet(a, say, onClose = { aimSheet = null }) }
    if (newAim) AimSheet(null, say, onClose = { newAim = false }, origin = menuOrigin)
}

/** A hold-and-drag in the tree: what is carried, where the finger is, and the rows it can land on. */
class PyrDrag {
    var item by mutableStateOf<Any?>(null)
    var label by mutableStateOf("")
    var at by mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)
    val targets = HashMap<String, androidx.compose.ui.geometry.Rect>()
    var onDrop: (Any, String) -> Unit = { _, _ -> }
    val over: String? get() = if (item == null) null else at.let { p -> targets.entries.firstOrNull { it.value.contains(p) }?.key }
}

/** Where a drag can land: its bounds are kept by [key] ("aim:Name", "path:key", "other", "loose"). */
fun Modifier.dropTarget(drag: PyrDrag, key: String): Modifier = this.onGloballyPositioned { drag.targets[key] = it.boundsInWindow() }

/** Hold, then drag: carries [item] with [label] under the finger; lets go on the row under it. */
@Composable
fun Modifier.dragSource(drag: PyrDrag, item: Any, label: String, onStart: () -> Unit = {}): Modifier {
    val origin = remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    return this.onGloballyPositioned { origin.value = it.positionInWindow() }.pointerInput(item) {
        detectDragGesturesAfterLongPress(
            onDragStart = { o -> drag.item = item; drag.label = label; drag.at = origin.value + o; onStart() },
            onDrag = { ch, d -> ch.consume(); drag.at += d },
            onDragEnd = { val t = drag.over; val it = drag.item; drag.item = null; if (t != null && it != null) drag.onDrop(it, t) },
            onDragCancel = { drag.item = null },
        )
    }
}

/** An aim at the top of its branch: its ring, its name, how long is left and its next step, who it makes you. */
@Composable
private fun AimHeader(a: Aim, strength: Double, today: java.time.LocalDate, lit: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    Row(
        modifier.fillMaxWidth().padding(top = Space.m).clip(RoundedCornerShape(16.dp)).background(dropTint(lit)).clickable(onClick = onOpen)
            .heightIn(min = 56.dp).padding(horizontal = Space.s, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AimRing(strength)
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text(a.name, style = MaterialTheme.typography.titleMedium, maxLines = 2)
            val line = listOfNotNull(Pyramid.timeLeft(a.byDate, today), Pyramid.stepLine(a)).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            if (a.becoming.isNotBlank()) Text(a.becoming, style = MaterialTheme.typography.bodySmall.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** A daily task in the tree, under its path with indent guides: tap to change it, hold and drag to move it. */
@Composable
private fun TaskLine(t: DailyTask, depth: Int, drag: PyrDrag, onOpen: () -> Unit, onStart: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).dragSource(drag, t, t.name, onStart).clickable(onClick = onOpen).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IndentGuides(depth)
        Spacer(Modifier.width(Space.s))
        Box(Modifier.size(14.dp).clip(CircleShape).border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape))
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f).padding(vertical = Space.xs)) {
            Text(t.name, style = MaterialTheme.typography.bodyLarge, color = if (t.paused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            Text(
                listOfNotNull(repeatWords(t.repeat), if (t.minutes > 0) "ticks after ${app.obsi.core.time.DailyTasks.formatMinutes(t.minutes)}" else null, if (t.paused) "Paused" else null, if (depth == 0 && t.path.isNotEmpty()) TimePaths.leafOf(t.path) else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The quiet "+ Daily task" row at the end of a branch. */
@Composable
private fun GhostAdd(label: String, depth: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(onClickLabel = "Add $label", onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IndentGuides(depth)
        Spacer(Modifier.width(Space.s))
        Icon(Icons.Rounded.Add, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
        Spacer(Modifier.width(Space.m))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
    }
}

private enum class PPage { Main, Rename, Keywords, Colour, Goal, Rate, Aim, Steps }

/**
 * A path's details on its page: Always ask for details (this path asks as it stops, whatever Settings › Paths
 * says), then its last four weeks by tag ("3h, of which #algebra 1h 40m") and its latest notes. Nothing shows for
 * tags or notes you have not written yet; the row says what writing them gives you.
 */
@Composable
private fun PathDetails(path: String, asks: Boolean, offClock: Boolean, onAsk: (Boolean) -> Unit) {
    val s by (LocalContext.current.applicationContext as ObsiTimeApp).tracker.state.collectAsState()
    val today = s.today?.date ?: TimeDates.ymd(java.time.LocalDate.now())
    val days = rememberDays(TimeDates.addDays(today, -27), today).orEmpty()
    val total = remember(days, path) { days.sumOf { it.rolled[TimePaths.keyOf(path)] ?: 0 } }
    // Round times (when it covers Review and path pages) and money, when this path or one under it has a rate.
    val step = Rounding.step(s.shared, Rounding.REVIEW)
    val earned = remember(days, path, s.rows) {
        if (!Money.any(s.rows)) null else Money.under(Money.byPath(days), path).takeIf { u -> u.keys.any { Money.rateOf(it, s.rows) != null } }?.let { Money.amount(it, s.rows, step) }
    }
    val tags = remember(days, path) { Details.tagTotals(days, path) }
    val notes = remember(days, path) { Details.recentNotes(days, path) }
    GroupLabel("Details", trailing = if (total > 0) "4 weeks" else null)
    GroupCard {
        if (!offClock) SwitchRow("Always ask for details", "Ask for a note and tags each time it stops", asks, onAsk)
        if (earned != null && total > 0) ListRow(Money.format(earned) + " · " + Rounding.duration(total, step), subtitle = "In the last 4 weeks, at your rates")
        if (tags.isEmpty()) ListRow("By tag", subtitle = "Add #tags to entries to see where this time went")
        else {
            ListRow(Rounding.duration(total, step), subtitle = "of which " + tags.take(3).joinToString(", ") { (t, m) -> "#$t ${TimeDates.duration(m)}" })
            tags.drop(3).take(5).forEach { (t, m) -> ListRow("#$t", value = TimeDates.duration(m)) }
        }
        notes.forEach { n -> ListRow(n, icon = Icons.AutoMirrored.Rounded.Notes) }
    }
}

@Composable
private fun PathSheet(path: String, row: PathRow, say: Say, onClose: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var page by remember { mutableStateOf(PPage.Main) }
    val week = rememberWeekSoFar(s.today)
    val fav = phone.favourites.any { TimePaths.keyOf(it) == TimePaths.keyOf(path) }
    var pickCounts by remember { mutableStateOf(false) }
    var taskSheet by remember { mutableStateOf<Pair<DailyTask?, Boolean>?>(null) }
    var newAim by remember { mutableStateOf<String?>(null) }
    SmoothSheet(onDismissRequest = onClose, sheetState = sheet) {
        // Steps slide in the same sheet, like every Obsi sheet (core's SheetPages).
        SheetPages(if (page == PPage.Main) null else page, onBack = { page = PPage.Main }) { at ->
            when (at ?: PPage.Main) {
                PPage.Main -> Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l)) {
                    SheetHeader(path, subtitle = row.aliases.takeIf { it.isNotEmpty() }?.let { "Also: " + it.joinToString(", ") })
                    GroupCard {
                        ListRow("Start", icon = Icons.Rounded.PlayArrow, onClick = { app.tracker.start(path); onClose() })
                        ListRow(if (fav) "Favourite" else "Add to favourites", icon = if (fav) Icons.Rounded.Star else Icons.Rounded.StarBorder, onClick = {
                            app.phone.update { ph -> ph.copy(favourites = if (fav) ph.favourites.filterNot { TimePaths.keyOf(it) == TimePaths.keyOf(path) } else ph.favourites + path) }
                            app.tracker.refresh()
                        })
                        ListRow("Colour", icon = Icons.Rounded.Palette, onClick = { page = PPage.Colour }, trailing = { PathDot(pathColour(path, s.rows), Modifier.padding(end = Space.s), size = 14) })
                        // Its goal, with how far along it is now; a path under a goal says whose goal counts it.
                        val cell = GoalCell.parse(row.goal)
                        val inherited = if (cell == null) GoalNow.goalFor(path, s.rows) else null
                        val now = GoalNow.forPath(path, s.rows, s.today, week)?.takeIf { cell != null }
                        ListRow(
                            "Goal", icon = Icons.Rounded.Flag, onClick = { page = PPage.Goal },
                            subtitle = cell?.words ?: inherited?.let { (p, g) -> "Counts toward ${TimePaths.leafOf(p)}: ${g.words}" } ?: "Time or a count, by the day or week",
                            value = now?.value,
                            trailing = now?.let { { GoalRing(it, Modifier.padding(start = Space.s, end = Space.s)) } },
                        )
                        // Counts for: plan blocks this path also fills (Cleaning in a Daily tasks block keeps it).
                        ListRow(
                            "Counts for", icon = Icons.Rounded.CallMerge, onClick = { pickCounts = true },
                            subtitle = if (row.countsFor.isEmpty()) "Plan blocks this also fills, like Daily tasks" else "Tap to add another plan block",
                        )
                        row.countsFor.forEach { b ->
                            ListRow(TimePaths.leafOf(b).ifEmpty { b }, subtitle = b.takeIf { it.contains('/') }, trailing = {
                                RowAction("Remove", {
                                    app.tracker.saveRow(CountsFor.toggled(row.copy(path = path), b, false))
                                    say.show("${TimePaths.leafOf(path)} no longer counts for ${TimePaths.leafOf(b).ifEmpty { b }}")
                                })
                            })
                        }
                        ListRow("Keywords", subtitle = row.keywords.joinToString(", ").ifBlank { "Words in a note that mean this path" }, icon = Icons.Rounded.Key, onClick = { page = PPage.Keywords })
                        ListRow("Rename or merge", icon = Icons.Rounded.DriveFileRenameOutline, onClick = { page = PPage.Rename })
                        ListRow(if (row.archived) "Bring back" else "Archive", subtitle = if (row.archived) null else "Hidden from the picker; its time stays", icon = if (row.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive, onClick = {
                            app.tracker.saveRow(row.copy(path = path, archived = !row.archived)); onClose()
                            say.show(if (row.archived) "Back in the picker" else "Archived $path")
                        })
                        if (Shortcuts.canPin(app)) ListRow("Add to home screen", icon = Icons.Rounded.AddToHomeScreen, onClick = { Shortcuts.pin(app, path); onClose() })
                        // Sleep and naps: on the day, never in the totals.
                        val off = s.clock.isOff(path)
                        SwitchRow("Off the clock", "Fills the day but never counts in totals, goals or reviews", on = off) { on ->
                            app.tracker.setOffClock(path, s.clock.switchFor(path, on))
                            say.show(if (on) "${TimePaths.leafOf(path)} is off the clock" else "${TimePaths.leafOf(path)} counts again")
                        }
                        // A podcast or a commute: runs at the same time as other paths instead of stopping them.
                        val along = Alongside.isOn(path, s.rows)
                        val byParent = along && !row.alongside
                        SwitchRow(
                            "Runs alongside",
                            if (byParent) "From the path above it" else "Starts without stopping what runs; both count",
                            on = along,
                        ) { on ->
                            if (!byParent) {
                                app.tracker.setAlongside(path, on)
                                say.show(if (on) "${TimePaths.leafOf(path)} runs alongside" else "${TimePaths.leafOf(path)} stops what runs again")
                            }
                        }
                        // Rate: money per hour, passed down to the paths under it. Never guessed.
                        val from = if (row.rate == null) Money.rateFor(path, s.rows) else null
                        ListRow(
                            "Rate", icon = Icons.Rounded.Payments, onClick = { page = PPage.Rate },
                            subtitle = when {
                                row.rate != null -> null
                                from != null -> "From ${TimePaths.leafOf(from.first)}"
                                else -> "Money per hour, for billing"
                            },
                            value = (row.rate ?: from?.second)?.let { Money.rateWords(it) },
                        )
                    }
                    // Its place in the pyramid: the aim above it, the daily tasks under it, its steps and floor.
                    PathPyramid(path, say, onAim = { page = PPage.Aim }, onSteps = { page = PPage.Steps }, onTask = { t -> taskSheet = t to true })
                    // Details pay off here: this path's time by tag, and what you wrote lately.
                    PathDetails(path, s.asks(path), s.offClock(path), onAsk = { on -> app.tracker.setAsk(path, on) })
                    // Learned setup, at the foot of the page: an offer about this path only, when one may show today.
                    LearnedOfferRow(OfferSurface.PATH, say, path = path, modifier = Modifier.padding(top = Space.m))
                }
                PPage.Rename -> TextStep("Rename or merge", initial = path, placeholder = "New path", saveLabel = "Rename", onBack = { page = PPage.Main }) { t ->
                    val to = TimePaths.cleanPath(t)
                    if (to.isNotEmpty() && TimePaths.keyOf(to) != TimePaths.keyOf(path)) {
                        val merge = s.known.any { TimePaths.keyOf(it) == TimePaths.keyOf(to) }
                        app.tracker.rename(path, to)
                        say.show(if (merge) "Merged into $to" else "Renamed to $to")
                    }
                    onClose()
                }
                PPage.Keywords -> TextStep("Keywords", initial = row.keywords.joinToString(", "), placeholder = "eat, food, lunch", onBack = { page = PPage.Main }) { t ->
                    app.tracker.saveRow(row.copy(path = path, keywords = t.split(',').map { it.trim() }.filter { it.isNotEmpty() })); page = PPage.Main
                }
                PPage.Goal -> GoalCell.parse(row.goal).let { before ->
                    GoalEditor(path, before, onBack = { page = PPage.Main }) { c -> saveGoal(app, say, path, before, c); page = PPage.Main }
                }
                PPage.Rate -> RateStep(path, row.rate, Money.rateFor(TimePaths.parentOf(path), s.rows)?.takeIf { TimePaths.parentOf(path).isNotEmpty() }, onBack = { page = PPage.Main }) { r ->
                    app.tracker.saveRow(row.copy(path = path, rate = r)); page = PPage.Main
                    say.show(if (r == null) "No rate on ${TimePaths.leafOf(path)}" else "${TimePaths.leafOf(path)}: ${Money.rateWords(r)}")
                }
                PPage.Aim -> AimPickStep(s.aims, Aims.aimOf(s.aims, path)?.name, onBack = { page = PPage.Main }, onPick = { to ->
                    val was = Aims.aimOf(s.aims, path)?.name
                    page = PPage.Main
                    app.tracker.scope.launch {
                        runCatching { app.tracker.movePathToAim(path, to) }
                            .onSuccess { say.show(if (to == null) "${TimePaths.leafOf(path)} is under no aim" else "${TimePaths.leafOf(path)} serves $to", "Undo") { app.tracker.scope.launch { runCatching { app.tracker.movePathToAim(path, was) } } } }
                            .onFailure { say.show(it.message?.takeIf { m -> m.length < 120 } ?: "Not saved") }
                    }
                }, onNew = { n -> page = PPage.Main; newAim = n })
                PPage.Steps -> StepsStep(path, s.funnels[TimePaths.keyOf(path)], onBack = { page = PPage.Main }) { list ->
                    app.tracker.setSteps(path, list); page = PPage.Main
                    say.show(if (list.isEmpty()) "No steps on ${TimePaths.leafOf(path)}" else "Steps: " + list.joinToString(" › "))
                }
                PPage.Colour -> ColourStep(path, row.colour, onBack = { page = PPage.Main }) { hex ->
                    app.tracker.saveRow(row.copy(path = path, colour = hex)); page = PPage.Main
                }
            }
        }
    }
    taskSheet?.let { (t, _) -> TaskSheet(t, path, say, onClose = { taskSheet = null }) }
    newAim?.let { n -> AimSheet(null, say, onClose = { newAim = null }, firstPath = path, firstName = n) }
    if (pickCounts) PathPickerSheet(
        title = "Counts for", known = s.known, recents = s.recents, rows = s.rows,
        onDismiss = { pickCounts = false },
        onPick = { p, _ ->
            pickCounts = false
            val b = TimePaths.cleanPath(p)
            // Itself, a path under it or above it already counts: nothing to add.
            if (b.isEmpty() || TimePaths.isUnder(path, b) || TimePaths.isUnder(b, path)) say.show("${TimePaths.leafOf(path)} already fills ${TimePaths.leafOf(b).ifEmpty { b }} blocks")
            else {
                app.tracker.saveRow(CountsFor.toggled(row.copy(path = path), b, true))
                say.show("${TimePaths.leafOf(path)} now counts for ${TimePaths.leafOf(b)}")
            }
        },
    )
}
