package app.obsitime.ui

import app.obsi.core.ui.GroupLabel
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
 * Paths (design §8): the tree with this week's time, colours, favourites; rename or merge (the old name stays
 * as an alias, so old entries count under the new one), keywords for the background tagger, archive, and a
 * home-screen shortcut.
 */
@Composable
fun PathsScreen(say: Say, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    val weekRange = Ranges.of("week", s.today?.date ?: TimeDates.ymd(java.time.LocalDate.now()))
    val week = rememberDays(weekRange.from, minOf(weekRange.to, s.today?.date ?: weekRange.to)).orEmpty()
    val totals = remember(week) { HashMap<String, Int>().also { m -> week.forEach { d -> d.rolled.forEach { (k, v) -> m[k] = (m[k] ?: 0) + v } } } }
    val all = remember(s.known, s.rows) {
        (s.known + s.rows.values.map { it.path }).flatMap { TimePaths.ancestors(it) }.distinctBy { TimePaths.keyOf(it) }.sortedBy { it.lowercase() }
    }
    val shown = if (query.isBlank()) all else all.filter { TimePaths.matchPath(query, it, s.rows[TimePaths.keyOf(it)]?.let { r -> r.keywords + r.aliases }.orEmpty()) > 0 }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Paths", onBack)
        SearchField(query, { query = it }, "Search paths", Modifier.padding(horizontal = Space.gutter, vertical = Space.s))
        if (all.isEmpty()) EmptyState(Icons.Rounded.AccountTree, "No paths yet", "Start one from the Time log. Type a path like School/Math to make it.")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, bottom = 40.dp)) {
            // When to ask for an entry's note and tags. Shared with Hours (ask-details in the settings note).
            if (query.isBlank()) item("ask") {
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
            // The times at the right are this week's: the header says so once.
            if (shown.isNotEmpty()) item("head") {
                GroupLabel(if (shown.size == 1) "1 path" else "${shown.size} paths", trailing = if (totals.isNotEmpty()) "This week" else null)
            }
            items(shown, key = { TimePaths.keyOf(it) }) { p ->
                val row = s.rows[TimePaths.keyOf(p)]
                val depth = if (query.isBlank()) TimePaths.segments(p).size - 1 else 0
                Row(
                    Modifier.fillMaxWidth().clip(CircleShape).clickable { open = p }.heightIn(min = 48.dp).padding(start = (depth * 20).dp + Space.s, end = Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PathDot(pathColour(p, s.rows), size = 10)
                    Spacer(Modifier.width(Space.m))
                    // Under the name, what is set on it: its goal, or that it is archived.
                    val sub = listOfNotNull(GoalCell.parse(row?.goal)?.words, if (s.clock.isOff(p)) "Off the clock" else null, if (row?.archived == true) "Archived" else null).joinToString(" · ")
                    Column(Modifier.weight(1f).padding(vertical = Space.xs)) {
                        Text(if (query.isBlank()) TimePaths.leafOf(p) else p, style = MaterialTheme.typography.bodyLarge,
                            color = if (row?.archived == true) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (phone.favourites.any { TimePaths.keyOf(it) == TimePaths.keyOf(p) }) Text("★ ", color = MaterialTheme.colorScheme.primary)
                    totals[TimePaths.keyOf(p)]?.let { Text(TimeDates.duration(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
    open?.let { p -> PathSheet(p, s.rows[TimePaths.keyOf(p)] ?: PathRow.empty(p), say, onClose = { open = null }) }
}

private enum class PPage { Main, Rename, Keywords, Colour, Goal, Rate }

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
                PPage.Colour -> ColourStep(path, row.colour, onBack = { page = PPage.Main }) { hex ->
                    app.tracker.saveRow(row.copy(path = path, colour = hex)); page = PPage.Main
                }
            }
        }
    }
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
