package app.obsitime.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.EmptyState
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PathPicker
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
import app.obsitime.data.StopResult
import app.obsitime.system.Haptics
import app.obsitime.system.Shortcuts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** What the path picker on the time log starts: a plain start, a start some minutes back, or with a focus ping. */
private data class PickFor(val title: String, val ago: Int = 0, val focus: Int = 0)

/**
 * Asks the time log for something from outside it (the top bar's ⋮, which lives in App): open Add past entry.
 * App can call [TimeLogNav.addPast]; the time log opens the sheet and clears the ask.
 */
object TimeLogNav {
    val askAddPast = MutableStateFlow(false)
    fun addPast() { askAddPast.value = true }
}

/**
 * Home: the time log (brief "The reference"). Days as groups, newest first, each with its total and its day
 * strip; today open, older days folded. The running entry is today's top row, ticking. Big Start or Stop at the
 * bottom right, in thumb reach. Nothing else lives here.
 *
 * Tap a row: the entry sheet. Hold a row: its hold menu. Tap a strip: that day full screen.
 * Stop opens the Stop sheet (unless "Ask how it went" is Never); hold Stop for Stop at…, Discard.
 * Start opens the picker; hold Start to start minutes back or with a focus ping.
 */
@Composable
fun TodayScreen(
    say: Say,
    focus: Pair<String, String>?,
    onFocused: () -> Unit,
    showGaps: Boolean,
    onGapsShown: () -> Unit,
    @Suppress("UNUSED_PARAMETER") openSettings: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val scope = rememberCoroutineScope()
    val today = s.today?.date ?: todayYmd()
    val list = rememberLazyListState()

    // The days below today, read in windows as you scroll; a long empty stretch ends the reading.
    var span by rememberSaveable { mutableIntStateOf(45) }
    var older by remember { mutableStateOf<List<Day>>(emptyList()) }
    var exhausted by remember { mutableStateOf(false) }
    LaunchedEffect(s.today, span) {
        val from = TimeDates.addDays(today, -span)
        val got = runCatching { app.tracker.days(from, TimeDates.addDays(today, -1)) }.getOrNull() ?: return@LaunchedEffect
        older = got
        val oldestWindow = TimeDates.addDays(from, 90)
        exhausted = span >= 180 && got.none { it.date < oldestWindow && it.entries.isNotEmpty() }
    }
    val todayDay = s.today
    val days = listOfNotNull(todayDay?.takeIf { it.entries.isNotEmpty() }) + older.asReversed().filter { it.entries.isNotEmpty() }

    val open = remember { mutableStateMapOf<String, Boolean>() }
    fun isOpen(d: String) = open[d] ?: (d == today)
    var picked by remember { mutableStateOf(setOf<String>()) }
    var editing by remember { mutableStateOf<EntryDraft?>(null) }
    var holding by remember { mutableStateOf<DayEntry?>(null) }
    var stopSheet by remember { mutableStateOf<DayEntry?>(null) }
    var stopHold by remember { mutableStateOf(false) }
    var startHold by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf<PickFor?>(null) }
    var dayView by rememberSaveable { mutableStateOf<String?>(null) }
    val nowMs = rememberTick(if (s.running != null) 1000L else 60_000L)
    val view = LocalView.current

    fun onStopped(r: StopResult) {
        // A light tick on stop, from wherever it was stopped on this screen; a refusal when nothing ran.
        if (r == StopResult.NotRunning) Haptics.no(view) else Haptics.stop(view)
        when (r) {
            is StopResult.Ended -> if (app.tracker.asksAfterStop()) stopSheet = r.entry else say.show("Stopped ${TimePaths.leafOf(r.entry.shown)}")
            is StopResult.Short -> say.show("Under a minute, not kept", "Keep") { app.tracker.keepShort(r.run) }
            StopResult.NotRunning -> {}
        }
    }
    fun addPast(at: String = today) {
        val end = if (at == today) (minuteNow(System.currentTimeMillis()) / 5) * 5 else 10 * 60
        editing = EntryDraft(at, "", maxOf(0, end - 60), maxOf(1, end))
    }
    fun entryTap(e: DayEntry) { if (picked.isNotEmpty()) picked = picked.toggle(key(e)) else editing = draftOf(e) }
    fun entryHold(e: DayEntry) { if (picked.isNotEmpty()) picked = picked.toggle(key(e)) else holding = e }

    // A notification's "open this entry", and the evening check's "show the gaps".
    LaunchedEffect(focus, todayDay) {
        val f = focus ?: return@LaunchedEffect
        val e = todayDay?.entries?.firstOrNull { it.id == f.second && it.date == f.first }
            ?: runCatching { app.tracker.days(f.first, f.first).firstOrNull()?.entries?.firstOrNull { it.id == f.second } }.getOrNull()
        if (e != null) editing = draftOf(e)
        onFocused()
    }
    LaunchedEffect(showGaps) { if (showGaps) { dayView = today; onGapsShown() } }
    val askAdd by TimeLogNav.askAddPast.collectAsState()
    LaunchedEffect(askAdd) { if (askAdd) { TimeLogNav.askAddPast.value = false; addPast() } }

    val link = rememberVaultLink()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), state = list,
            contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, top = Space.s, bottom = 200.dp),
        ) {
            // No vault: tracking works the same, kept on the phone. One calm line, never a blocking screen.
            if (s.loaded && (!s.vault || s.onPhone > 0)) item("phone") {
                NotInVault(
                    text = if (!s.vault) "Not saved to Obsidian yet" else "${s.onPhone} not in Obsidian yet",
                    action = if (!s.vault) "Link vault" else "Try again",
                    onAction = { if (!s.vault) link.launch(link.other != null) else scope.launch { runCatching { app.tracker.load() } } },
                )
            }
            // What the background changed, with Undo: only while there is something to undo.
            if (s.changes.isNotEmpty()) item("changes") {
                Column {
                    GroupLabel("Changed for you")
                    GroupCard(Modifier.padding(bottom = Space.s)) {
                        s.changes.forEach { c ->
                            ListRow(c.text, trailing = {
                                RowAction("Undo", { app.tracker.undo(c) })
                                RowAction("OK", { app.tracker.dismissChange(c) })
                            })
                        }
                    }
                }
            }
            if (s.loaded && days.isEmpty()) item("empty") {
                // Until the first entry: one quiet line on where it will go, so the first tap holds no surprise.
                val goes = when {
                    !s.vault -> "Your first entry stays on this phone until you link a vault."
                    s.shared.storage == StorageMode.DailyNote -> "Your first entry goes into today's daily note."
                    else -> "Your first entry goes into ${s.shared.folder.trimEnd('/')}."
                }
                EmptyState(
                    Icons.Rounded.Timer, "Nothing tracked yet", "Tap Start and pick what you are doing. $goes",
                    action = "Add past entry", onAction = { addPast() },
                )
            }
            items(days, key = { it.date }) { d ->
                DayGroup(
                    day = d, entries = d.entries, today = today, open = isOpen(d.date), rows = s.rows,
                    nowMs = nowMs, runningStartMs = s.runningStartMs, picked = picked,
                    onToggle = { open[d.date] = !isOpen(d.date) },
                    onStrip = { dayView = d.date },
                    onEntry = ::entryTap, onEntryHold = ::entryHold,
                    modifier = Modifier.padding(vertical = Space.xs).animateItem(),
                )
            }
            if (days.isNotEmpty() && !exhausted && span < 3650) item("more") {
                // At the bottom: read the next window once the last one is in (keyed on the result, so it never runs away).
                LaunchedEffect(older) { span += 90 }
            }
            if (s.waiting > 0) item("waiting") {
                Text(
                    "${s.waiting} waiting for their daily note. They move in by themselves when it exists.",
                    Modifier.padding(top = Space.l), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Start or Stop, bottom right, where the thumb is. The pair changes with a soft scale, from the button itself.
        AnimatedContent(
            s.running != null,
            transitionSpec = { (scaleIn(initialScale = 0.8f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.8f) + fadeOut()) },
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = Space.gutter, bottom = 88.dp),
            label = "controls",
        ) { running ->
            if (running) Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.Bottom) {
                BigControl(Icons.Rounded.SwapHoriz, "Switch", main = false, onClick = { pick = PickFor("Switch") }, onHold = null, holdLabel = "", size = 56.dp)
                BigControl(
                    Icons.Rounded.Stop, "Stop", main = true,
                    onClick = { scope.launch { onStopped(app.tracker.stopInApp()) } },
                    onHold = { stopHold = true }, holdLabel = "Stop at a time, or discard",
                )
            } else BigControl(
                Icons.Rounded.PlayArrow, "Start", main = true,
                onClick = { pick = PickFor("Start") },
                onHold = { startHold = true }, holdLabel = "Start earlier, or for a set time",
            )
        }

        EntryPickBar(picked, { picked = it }, { days.flatMap { d -> d.entries.map(::key) }.toSet() }, say, Modifier.align(Alignment.TopCenter))

        AnimatedVisibility(
            dayView != null,
            enter = scaleIn(initialScale = 0.94f) + fadeIn(),
            exit = scaleOut(targetScale = 0.94f) + fadeOut(),
        ) {
            // Keeps the last day on screen while the view closes, so it shrinks away instead of going blank.
            val last = remember { mutableStateOf<String?>(null) }
            if (dayView != null) last.value = dayView
            last.value?.let { d ->
                DayView(d, say, onBack = { dayView = null }, onEntry = { editing = draftOf(it) }, onEntryHold = { holding = it }, onAdd = { editing = it })
            }
        }
    }

    pick?.let { p ->
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        SmoothSheet(onDismissRequest = { pick = null }, sheetState = sheet) {
            PathPicker(
                // What usually comes at this hour and weekday first, then the rest of the recents.
                known = s.known, recents = (s.next + s.recents).distinct(), rows = s.rows,
                title = when { p.focus > 0 -> "Start for ${TimeDates.duration(p.focus)}"; p.ago > 0 -> "Started ${p.ago} min ago"; else -> p.title },
                today = todayDay?.rolled.orEmpty(), running = s.running?.shown,
                onPick = { path, ago ->
                    val clean = TimePaths.cleanPath(path)
                    if (p.focus > 0) app.tracker.startFor(clean, p.focus) else app.tracker.start(clean, if (ago > 0) ago else p.ago)
                    Haptics.start(view)
                    Shortcuts.used(app, clean)
                    pick = null
                },
            )
        }
    }
    if (startHold) StartHoldSheet(
        onDismiss = { startHold = false },
        onPick = { ago, f -> startHold = false; pick = PickFor("Start", ago, f) },
        onAddPast = { startHold = false; addPast() },
    )
    if (stopHold) s.running?.let { r ->
        StopHoldSheet(r, say, onDismiss = { stopHold = false }, onEdit = { editing = draftOf(it) }, onSwitch = { pick = PickFor("Switch") }, onStopped = ::onStopped)
    }
    holding?.let { e ->
        EntryHoldSheet(
            e, say, onDismiss = { holding = null }, onEdit = { editing = draftOf(it) }, onStopped = ::onStopped,
            onPickMore = { picked = setOf(key(it)) },
        )
    }
    editing?.let { d -> EntrySheet(d, say, onClose = { editing = null }) }
    stopSheet?.let { e -> StopSheet(e, say, onClose = { stopSheet = null }) }
}

/** A set with [k] added, or taken out when it is there. */
fun Set<String>.toggle(k: String): Set<String> = if (k in this) this - k else this + k

/** "Not saved to Obsidian yet · Link vault": small and quiet, the action one tap. */
@Composable
private fun NotInVault(text: String, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Text("$text · ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            action,
            Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = Space.xs, vertical = Space.m),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.primary,
        )
    }
}
