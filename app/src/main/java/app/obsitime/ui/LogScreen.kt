package app.obsitime.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimeDates
import app.obsi.core.ui.EmptyState
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.SearchField
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Range
import app.obsitime.data.Ranges
import kotlinx.coroutines.delay

/**
 * Log: the diary (design §9). Each day reads like a journal: the times, the path, how it felt and your note.
 * Day, week or month; search across it ("march", "math good").
 */
@Composable
fun LogScreen(say: Say) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val today = s.today?.date ?: TimeDates.ymd(java.time.LocalDate.now())
    var kind by rememberSaveable { mutableStateOf("week") }
    var anchor by rememberSaveable { mutableStateOf(today) }
    var query by rememberSaveable { mutableStateOf("") }
    var days by remember { mutableStateOf<List<Day>?>(null) }
    var editing by remember { mutableStateOf<Pair<DayEntry, Day>?>(null) }
    val named = Ranges.monthIn(query, today)
    val range: Range = named ?: Ranges.of(kind, anchor)
    val words = Ranges.wordsOf(query, today)

    LaunchedEffect(range, s.today) {
        delay(120)
        days = runCatching { app.tracker.days(range.from, minOf(range.to, today)) }.getOrNull().orEmpty()
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, bottom = 120.dp)) {
        item("search") { SearchField(query, { query = it }, "Search your time", Modifier.padding(vertical = Space.s)) }
        item("range") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                listOf("day" to "Day", "week" to "Week", "month" to "Month").forEach { (k, label) ->
                    FilterChip(selected = named == null && kind == k, onClick = { kind = k; query = query.takeIf { named == null }.orEmpty() }, label = { Text(label) })
                }
                Box(Modifier.weight(1f))
                IconButton(onClick = { anchor = Ranges.step(range, -1).from }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Earlier") }
                IconButton(onClick = { anchor = Ranges.step(range, 1).from }, enabled = range.to < today) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Later") }
            }
            Text(range.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = Space.s))
        }
        val shown = days.orEmpty().reversed().map { d -> d to d.entries.filter { Ranges.matches(it, words) } }.filter { it.second.isNotEmpty() }
        if (days != null && shown.isEmpty()) item("empty") {
            EmptyState(Icons.Rounded.CalendarMonth, if (words.isEmpty()) "Nothing tracked here" else "Nothing found", if (words.isEmpty()) "Days you track show here like a diary." else "Try other words, or a month like \"march\".")
        }
        shown.forEach { (d, list) ->
            item("d:" + d.date) {
                val good = if (d.rated > 0) " · ${TimeDates.duration(d.good)} good" else ""
                GroupLabel(Ranges.of("day", d.date).title, Modifier.padding(top = Space.l), trailing = TimeDates.duration(d.total) + good)
            }
            items(list.reversed(), key = { "e:" + d.date + it.device + it.id }) { e ->
                EntryLine(e, s.rows, null, onClick = { editing = e to d })
            }
        }
    }
    editing?.let { (e, d) -> EntrySheet(e, d, say, onClose = { editing = null }) }
}
