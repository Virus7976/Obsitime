package app.obsitime.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PathDot
import app.obsi.core.ui.Section
import app.obsi.core.ui.Space
import app.obsi.core.ui.pathColour
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Ranges

/**
 * Review (design §9): was the time worth it? Good hours against hours tracked, the average rating per top path,
 * where the time went (tap a path to open its level), and the gaps.
 */
@Composable
fun ReviewScreen() {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val today = s.today?.date ?: TimeDates.ymd(java.time.LocalDate.now())
    var kind by rememberSaveable { mutableStateOf("week") }
    var anchor by rememberSaveable { mutableStateOf(today) }
    var open by rememberSaveable { mutableStateOf("") }
    var days by remember { mutableStateOf<List<Day>>(emptyList()) }
    val range = Ranges.of(kind, anchor)
    LaunchedEffect(range, s.today) {
        days = runCatching { app.tracker.days(range.from, minOf(range.to, today)) }.getOrDefault(emptyList())
    }
    val (good, total) = Ranges.worth(days)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 120.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            listOf("week" to "Week", "month" to "Month").forEach { (k, label) -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(label) }) }
            Box(Modifier.weight(1f))
            IconButton(onClick = { anchor = Ranges.step(range, -1).from }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Earlier") }
            IconButton(onClick = { anchor = Ranges.step(range, 1).from }, enabled = range.to < today) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Later") }
        }
        Text(range.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = Space.gutter, vertical = Space.s))

        Section("Worth it", footer = if (days.none { it.rated > 0 }) "Rate entries Bad, OK or Good when you stop, and this fills in." else null) {
            Column(Modifier.padding(Space.l)) {
                Text(
                    if (total == 0) "Nothing tracked" else "${TimeDates.duration(good)} good of ${TimeDates.duration(total)}",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(Modifier.height(Space.m))
                Bars(days)
                val r = Ranges.ratings(days).take(5)
                if (r.isNotEmpty()) Text(
                    r.joinToString(" · ") { (p, v) -> "$p ★${"%.1f".format(v)}" },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Space.m),
                )
            }
        }

        val where = Ranges.whereItWent(days, open)
        Section(if (open.isEmpty()) "Where it went" else open) {
            if (open.isNotEmpty()) ListRow("Back to ${TimePaths.parentOf(open).ifEmpty { "all" }}", onClick = { open = TimePaths.parentOf(open) })
            if (where.isEmpty()) ListRow("Nothing here yet")
            val max = where.maxOfOrNull { it.second } ?: 1
            where.forEach { (p, min) ->
                val hasKids = s.known.any { TimePaths.isUnder(it, p) && TimePaths.keyOf(it) != TimePaths.keyOf(p) }
                ListRow(
                    title = TimePaths.leafOf(p),
                    subtitle = "${(min * 100 / maxOf(1, total))}% of the time",
                    value = TimeDates.duration(min),
                    onClick = if (hasKids) ({ open = p }) else null,
                    trailing = { Share(min.toFloat() / max, pathColour(p, s.rows)) },
                )
            }
        }

        Section("Not tracked") {
            val gaps = days.filter { it.untracked > 0 }
            if (gaps.isEmpty()) ListRow("No gaps")
            gaps.reversed().forEach { d -> ListRow(Ranges.of("day", d.date).title, value = TimeDates.duration(d.untracked)) }
        }
    }
}

/** Good (filled) against tracked (soft) per day. */
@Composable
private fun Bars(days: List<Day>) {
    val good = MaterialTheme.colorScheme.primary
    val soft = MaterialTheme.colorScheme.surfaceContainerHighest
    val max = maxOf(60, days.maxOfOrNull { it.total } ?: 60)
    Canvas(Modifier.fillMaxWidth().height(72.dp)) {
        if (days.isEmpty()) return@Canvas
        val slot = size.width / days.size
        val w = (slot * 0.6f).coerceAtMost(28.dp.toPx())
        days.forEachIndexed { i, d ->
            val x = i * slot + (slot - w) / 2
            val ht = size.height * d.total / max
            val hg = size.height * d.good / max
            drawRoundRect(soft, Offset(x, size.height - ht), Size(w, ht), CornerRadius(6f))
            if (hg > 0) drawRoundRect(good, Offset(x, size.height - hg), Size(w, hg), CornerRadius(6f))
        }
    }
}

/** A short bar for a path's share. */
@Composable
private fun Share(f: Float, colour: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PathDot(colour, size = 8)
        Spacer(Modifier.width(6.dp))
        Canvas(Modifier.width(48.dp).height(6.dp)) {
            drawRoundRect(colour.copy(alpha = 0.25f), size = size, cornerRadius = CornerRadius(size.height / 2))
            drawRoundRect(colour, size = Size(size.width * f.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2))
        }
    }
}
