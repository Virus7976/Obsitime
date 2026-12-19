package app.obsitime.ui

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
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PathDot
import app.obsi.core.ui.SearchField
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.TextStep
import app.obsi.core.ui.pathColour
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Ranges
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
    var week by remember { mutableStateOf<List<Day>>(emptyList()) }
    LaunchedEffect(s.today) {
        val r = Ranges.of("week", s.today?.date ?: TimeDates.ymd(java.time.LocalDate.now()))
        week = runCatching { app.tracker.days(r.from, minOf(r.to, s.today?.date ?: r.to)) }.getOrDefault(emptyList())
    }
    val totals = remember(week) { HashMap<String, Int>().also { m -> week.forEach { d -> d.rolled.forEach { (k, v) -> m[k] = (m[k] ?: 0) + v } } } }
    val all = remember(s.known, s.rows) {
        (s.known + s.rows.values.map { it.path }).flatMap { TimePaths.ancestors(it) }.distinctBy { TimePaths.keyOf(it) }.sortedBy { it.lowercase() }
    }
    val shown = if (query.isBlank()) all else all.filter { TimePaths.matchPath(query, it, s.rows[TimePaths.keyOf(it)]?.let { r -> r.keywords + r.aliases }.orEmpty()) > 0 }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        SheetHeader("Paths", onBack = onBack)
        SearchField(query, { query = it }, "Search paths", Modifier.padding(horizontal = Space.gutter, vertical = Space.s))
        if (all.isEmpty()) EmptyState(Icons.Rounded.AccountTree, "No paths yet", "Start one from Today. Type a path like School/Math to make it.")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, bottom = 40.dp)) {
            items(shown, key = { TimePaths.keyOf(it) }) { p ->
                val row = s.rows[TimePaths.keyOf(p)]
                val depth = if (query.isBlank()) TimePaths.segments(p).size - 1 else 0
                Row(
                    Modifier.fillMaxWidth().clip(CircleShape).clickable { open = p }.heightIn(min = 48.dp).padding(start = (depth * 20).dp + Space.s, end = Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PathDot(pathColour(p, s.rows), size = 10)
                    Spacer(Modifier.width(Space.m))
                    Text(if (query.isBlank()) TimePaths.leafOf(p) else p, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                        color = if (row?.archived == true) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    if (phone.favourites.any { TimePaths.keyOf(it) == TimePaths.keyOf(p) }) Text("★ ", color = MaterialTheme.colorScheme.primary)
                    totals[TimePaths.keyOf(p)]?.let { Text(TimeDates.duration(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
    open?.let { p -> PathSheet(p, s.rows[TimePaths.keyOf(p)] ?: PathRow.empty(p), say, onClose = { open = null }) }
}

private enum class PPage { Main, Rename, Keywords, Colour }

@Composable
private fun PathSheet(path: String, row: PathRow, say: Say, onClose: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var page by remember { mutableStateOf(PPage.Main) }
    val fav = phone.favourites.any { TimePaths.keyOf(it) == TimePaths.keyOf(path) }
    SmoothSheet(onDismissRequest = onClose, sheetState = sheet) {
        AnimatedContent(page, label = "path") { p ->
            when (p) {
                PPage.Main -> Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l)) {
                    SheetHeader(path, subtitle = row.aliases.takeIf { it.isNotEmpty() }?.let { "Also: " + it.joinToString(", ") })
                    GroupCard {
                        ListRow("Start", icon = Icons.Rounded.PlayArrow, onClick = { app.tracker.start(path); onClose() })
                        ListRow(if (fav) "Favourite" else "Add to favourites", icon = if (fav) Icons.Rounded.Star else Icons.Rounded.StarBorder, onClick = {
                            app.phone.update { ph -> ph.copy(favourites = if (fav) ph.favourites.filterNot { TimePaths.keyOf(it) == TimePaths.keyOf(path) } else ph.favourites + path) }
                            app.tracker.refresh()
                        })
                        ListRow("Colour", icon = Icons.Rounded.Palette, onClick = { page = PPage.Colour }, trailing = { PathDot(pathColour(path, s.rows), Modifier.padding(end = Space.s), size = 14) })
                        ListRow("Keywords", subtitle = row.keywords.joinToString(", ").ifBlank { "Words in a note that mean this path" }, icon = Icons.Rounded.Key, onClick = { page = PPage.Keywords })
                        ListRow("Rename or merge", icon = Icons.Rounded.DriveFileRenameOutline, onClick = { page = PPage.Rename })
                        ListRow(if (row.archived) "Bring back" else "Archive", subtitle = if (row.archived) null else "Hidden from the picker; its time stays", icon = if (row.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive, onClick = {
                            app.tracker.saveRow(row.copy(path = path, archived = !row.archived)); onClose()
                            say.show(if (row.archived) "Back in the picker" else "Archived $path")
                        })
                        if (Shortcuts.canPin(app)) ListRow("Add to home screen", icon = Icons.Rounded.AddToHomeScreen, onClick = { Shortcuts.pin(app, path); onClose() })
                    }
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
                PPage.Colour -> Column(Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.xl)) {
                    SheetHeader("Colour", onBack = { page = PPage.Main })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                        PALETTE.forEach { hex ->
                            val c = Color(android.graphics.Color.parseColor(hex))
                            val picked = row.colour.equals(hex, true)
                            Box(
                                Modifier.size(44.dp).clip(CircleShape).background(c)
                                    .then(if (picked) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                    .clickable { app.tracker.saveRow(row.copy(path = path, colour = hex)); page = PPage.Main },
                            )
                        }
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable { app.tracker.saveRow(row.copy(path = path, colour = "")); page = PPage.Main },
                            contentAlignment = Alignment.Center,
                        ) { Text("None", style = MaterialTheme.typography.labelSmall) }
                    }
                    Text("Paths under it take its colour, unless they have their own.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.l))
                }
            }
        }
    }
}
