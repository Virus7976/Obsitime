package app.obsitime.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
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
import app.obsi.core.ui.awaitOpen
import app.obsi.core.ui.SelectAction
import app.obsi.core.ui.SelectBar
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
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
