package app.obsitime.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.obsi.core.time.TimeDates
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PathDot
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.pathColour
import app.obsi.core.ui.rememberSheetOrigin
import app.obsi.core.ui.sheetOrigin
import app.obsitime.ObsiTimeApp
import app.obsitime.data.EntryMath
import app.obsitime.data.Overlap
import app.obsitime.data.Overlaps
import app.obsitime.data.Tracker
import kotlinx.coroutines.launch

/**
 * A day's overlapping entries (two phones tracking at once, synced later), shown only on a day that has some:
 * one row each, "School and Reading, 9:00 to 9:40", the minutes counted twice under it. The same path twice
 * gets Join right on the row; a tap opens the choice: keep one whole (the other gives way exactly as the entry
 * sheet would trim it), or join the two. Every fix has Undo.
 */
@Composable
fun OverlapRows(overlaps: List<Overlap>, say: Say, modifier: Modifier = Modifier) {
    if (overlaps.isEmpty()) return
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    // The tracker's scope on the main thread: this list goes away as soon as the fix lands, and Undo must still show.
    val scope = remember { kotlinx.coroutines.CoroutineScope(app.tracker.scope.coroutineContext + kotlinx.coroutines.Dispatchers.Main) }
    var fixing by remember { mutableStateOf<Overlap?>(null) }
    val origin = rememberSheetOrigin()
    fun done(text: String, u: Tracker.FixUndo) {
        u.refused?.let { say.show(it); return }
        // Undo shows whenever anything landed, a fix that failed half way included.
        if (u.failed) {
            if (u.landed) say.show("Only part of it changed", "Undo") { app.tracker.undoFix(u) } else say.show("Could not change it")
            return
        }
        if (!u.landed) { say.show("Already changed. Look again"); return }
        say.show(text, "Undo") { app.tracker.undoFix(u) }
    }
    Column(modifier) {
        GroupLabel(if (overlaps.size == 1) "Times overlap" else "${overlaps.size} times overlap")
        GroupCard(Modifier.sheetOrigin(origin)) {
            overlaps.forEach { o ->
                ListRow(
                    Overlaps.words(o),
                    subtitle = listOfNotNull(Overlaps.devices(o), "${TimeDates.duration(o.minutes)} counted twice").joinToString(" · "),
                    onClick = { fixing = o },
                    trailing = if (o.samePath) ({
                        RowAction("Join", {
                            scope.launch {
                                runCatching { app.tracker.joinOverlap(o.a, o.b) }
                                    .onSuccess { done("Joined ${Overlaps.name(Overlaps.join(o.a, o.b).keep)}", it) }
                                    .onFailure { say.show("Could not join them") }
                            }
                        })
                    }) else null,
                )
            }
        }
    }
    fixing?.let { o -> OverlapSheet(o, origin = origin, onClose = { fixing = null }, onDone = ::done, onFail = { say.show(it) }) }
}

/** "Which one is right?": keep either one whole, or join them. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun OverlapSheet(
    o: Overlap,
    origin: app.obsi.core.ui.SheetOrigin,
    onClose: () -> Unit,
    onDone: (String, Tracker.FixUndo) -> Unit,
    onFail: (String) -> Unit,
) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val scope = remember { kotlinx.coroutines.CoroutineScope(app.tracker.scope.coroutineContext + kotlinx.coroutines.Dispatchers.Main) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val joined = remember(o) { Overlaps.join(o.a, o.b) }
    val joinWords = "One entry, ${TimeDates.hhmm(joined.start)} to " + (joined.end?.let { TimeDates.hhmm(it) } ?: "now")
    fun join() {
        onClose()
        scope.launch {
            runCatching { app.tracker.joinOverlap(o.a, o.b) }
                .onSuccess { onDone("Joined ${Overlaps.name(joined.keep)}", it) }
                .onFailure { onFail("Could not join them") }
        }
    }
    SmoothSheet(onDismissRequest = onClose, sheetState = sheet, origin = origin) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            SheetHeader("Which is right?", subtitle = "${TimeDates.hhmm(o.from)} to ${TimeDates.hhmm(o.to)} is in both")
            GroupCard {
                if (o.samePath) ListRow("Join them", subtitle = joinWords, icon = Icons.Rounded.CallMerge, onClick = ::join)
                listOf(o.a to o.b, o.b to o.a).forEach { (keep, other) ->
                    val trims = remember(keep, other) { Overlaps.keep(keep, other) }
                    ListRow(
                        "Keep ${Overlaps.name(keep)}",
                        subtitle = trims.joinToString("; ") { EntryMath.words(it) }.ifEmpty { null },
                        onClick = {
                            onClose()
                            scope.launch {
                                runCatching { app.tracker.keepWhole(trims) }
                                    .onSuccess { onDone("Kept ${Overlaps.name(keep)}", it) }
                                    .onFailure { onFail("Could not change it") }
                            }
                        },
                        trailing = { PathDot(pathColour(keep.shown, s.rows), Modifier.padding(end = Space.s), size = 12) },
                    )
                }
                if (!o.samePath) ListRow("Join them", subtitle = "$joinWords, as ${Overlaps.name(joined.keep)}", icon = Icons.Rounded.CallMerge, onClick = ::join)
            }
        }
    }
}
