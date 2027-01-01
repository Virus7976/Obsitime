package app.obsitime.ui

import app.obsi.core.time.TimeDates
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LabelOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.StarHalf
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.obsi.core.time.Edit
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.BulkWords
import app.obsi.core.ui.Caption
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.QuickPickPanel
import app.obsi.core.ui.PickItem
import app.obsi.core.ui.awaitOpen
import app.obsi.core.ui.SelectAction
import app.obsi.core.ui.SelectBar
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
import app.obsitime.data.BulkShift
import app.obsitime.data.Tags
import kotlinx.coroutines.launch

/** "date|id" keys back into (date, id). */
fun keysToPairs(keys: Collection<String>): List<Pair<String, String>> = keys.mapNotNull { k -> k.indexOf('|').takeIf { it > 0 }?.let { k.substring(0, it) to k.substring(it + 1) } }

/** The words of a bulk notice. One entry reads like the single one. */
object TimeBulkWords {
    fun moved(n: Int, path: String) = if (n == 1) "Moved to $path" else "$n moved to $path"
    fun rated(n: Int, face: String) = if (n == 1) "Rated $face" else "$n rated $face"
    fun cleared(n: Int) = if (n == 1) "Rating cleared" else "$n ratings cleared"
    fun deleted(n: Int) = if (n == 1) "Deleted" else "$n deleted"
}

/**
 * The pick bar while you pick many entries, like the other Obsi apps (core [SelectBar]): how many, then Change
 * path, Add tag and Set rating on top, Select all and Delete in ⋮. Every change is one notice with one Undo
 * where it removes something.
 */
@Composable
fun EntryPickBar(picked: Set<String>, onPicked: (Set<String>) -> Unit, all: () -> Set<String>, say: Say, modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<String?>(null) }
    val keys = keysToPairs(picked)
    fun done() { onPicked(emptySet()); step = null }

    SelectBar(
        picking = picked.isNotEmpty(),
        count = picked.size,
        onCancel = { onPicked(emptySet()) },
        actions = listOf(
            SelectAction(Icons.Rounded.Route, "Change path", main = true) { step = "path" },
            SelectAction(Icons.Rounded.Sell, "Add tag", main = true) { step = "tag" },
            SelectAction(Icons.Rounded.StarHalf, "Set rating", main = true) { step = "rate" },
            SelectAction(Icons.Rounded.Schedule, "Shift times") { step = "shift" },
            SelectAction(Icons.Rounded.LabelOff, "Remove tag") { step = "untag" },
            SelectAction(Icons.Rounded.SelectAll, "Select all") { onPicked(all()) },
            SelectAction(Icons.Rounded.Delete, "Delete") {
                scope.launch {
                    val gone = app.tracker.removeMany(keys)
                    done()
                    if (gone.isNotEmpty()) say.show(TimeBulkWords.deleted(gone.size), "Undo") { app.tracker.restoreMany(gone) }
                }
            },
        ),
        modifier = modifier,
    )

    val page = step ?: return
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    SmoothSheet(onDismissRequest = { step = null }, sheetState = sheet) {
        when (page) {
            "path" -> TimePathPicker(
                known = s.known, recents = s.recents, rows = s.rows, title = "Change path", ready = { sheet.awaitOpen() },
                onPick = { p, _ ->
                    val path = TimePaths.cleanPath(p)
                    val n = keys.size
                    scope.launch { val was = app.tracker.editMany(keys) { Edit(path = path) }; say.show(TimeBulkWords.moved(n, path), "Undo") { app.tracker.revertMany(was) } }
                    done()
                },
            )
            "tag" -> TagPickPanel(s.recentTags, onPick = { t ->
                val n = keys.size
                scope.launch {
                    val was = app.tracker.editMany(keys) { e -> Tags.add(e.note, t).takeIf { it != e.note }?.let { Edit(note = it) } }
                    say.show(BulkWords.tagged(n, t), "Undo") { app.tracker.revertMany(was) }
                }
                done()
            }, onBack = { step = null })
            "shift" -> Column(Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                SheetHeader("Shift times", subtitle = if (keys.size == 1) "1 entry" else "${keys.size} entries")
                // Earlier on the first row, later on the second, nearest the middle: the small moves are the common ones.
                BulkShift.STEPS.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        row.forEach { by ->
                            PillButton(BulkShift.label(by), {
                                val n = keys.size
                                // The calendar day and minute: shifting works on the entries as they are in the notes.
                                val today = TimeDates.ymd(java.time.LocalDate.now())
                                val nowMin = clockNow()
                                scope.launch {
                                    val (was, closed) = app.tracker.shiftMany(keys, by, today, nowMin)
                                    say.show(BulkShift.words(was.size, by, n - was.size), if (was.isNotEmpty()) "Undo" else null) { app.tracker.revertMany(was, closed) }
                                }
                                done()
                            }, Modifier.weight(1f), tone = PillTone.Quiet)
                        }
                    }
                }
                Caption("Each entry keeps its length. One that would leave its day, or go past now, stays where it is.")
            }
            "untag" -> {
                // The tags the picked entries have, most common first.
                val tags = remember(picked, s.today) {
                    keys.mapNotNull { (d, id) -> app.tracker.cachedEntry(d, id) }
                        .flatMap { Tags.inNote(it.note) }.groupingBy { it.lowercase() }.eachCount().entries
                        .sortedByDescending { it.value }.map { it.key }
                }
                QuickPickPanel(
                    "Remove tag", tags.map { PickItem(it, "#$it") }, null,
                    onPick = { t ->
                        val n = keys.size
                        scope.launch {
                            val was = app.tracker.editMany(keys) { e -> Tags.remove(e.note, t.id).takeIf { it != e.note }?.let { Edit(note = it) } }
                            say.show(if (was.size == 1) "Removed #${t.id}" else "#${t.id} removed from ${was.size}", if (was.isNotEmpty()) "Undo" else null) { app.tracker.revertMany(was) }
                        }
                        done()
                    },
                    empty = "None of these entries has a tag.",
                    onBack = { step = null },
                    ready = { sheet.awaitOpen() },
                )
            }
            else -> Column(Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                SheetHeader("Set rating", subtitle = if (keys.size == 1) "1 entry" else "${keys.size} entries")
                RatingRow(null, { r ->
                    val n = keys.size
                    scope.launch {
                        val was = app.tracker.editMany(keys) { if (r == null) Edit(clearRating = true) else Edit(rating = r) }
                        say.show(if (r == null) TimeBulkWords.cleared(n) else TimeBulkWords.rated(n, faceName(r).orEmpty()), "Undo") { app.tracker.revertMany(was) }
                    }
                    done()
                })
                Caption("Applies to every picked entry.")
            }
        }
    }
}
