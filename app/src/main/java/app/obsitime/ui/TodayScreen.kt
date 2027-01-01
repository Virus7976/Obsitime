package app.obsitime.ui

import app.obsitime.data.MinEntry
import app.obsitime.data.Alongside
import app.obsitime.data.Hm
import app.obsitime.data.Pyramid
import app.obsitime.data.OffClock
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.obsi.core.ui.pathColour
import app.obsi.core.ui.Tabular
import app.obsi.core.ui.Radius
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PathText
import app.obsi.core.ui.PathDot
import app.obsi.core.time.Day
import app.obsi.core.time.Gap
import app.obsi.core.time.GapGuess
import app.obsi.core.time.DayEntry
import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.EmptyState
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.rememberGitSyncInfo
import app.obsi.core.obsidian.GitSync
import app.obsitime.ObsiTimeApp
import app.obsitime.data.EntryMath
import app.obsitime.data.DayStart
import app.obsitime.data.StopResult
import app.obsitime.system.Haptics
import app.obsitime.system.Shortcuts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import androidx.compose.animation.expandVertically
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.style.TextOverflow
import app.obsitime.data.WidgetState
import app.obsitime.data.Seg
import app.obsitime.data.Goals
import app.obsitime.data.GoalNow
import app.obsitime.data.GoalNowItem
import app.obsi.core.obsidian.VaultNotes
import app.obsi.core.obsidian.Sender
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import app.obsi.core.ui.SwipeAction
import app.obsi.core.ui.SwipeRow
import app.obsi.core.ui.glideToTop
import app.obsi.core.ui.reduceMotion
import app.obsi.core.ui.sideScrub
import app.obsi.core.ui.swipeAway
import app.obsitime.data.GestureMath
import app.obsitime.data.Overlaps
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.layout.onSizeChanged
import app.obsitime.data.LongRun
import app.obsitime.data.Plan
import app.obsitime.data.SmartPick
import app.obsitime.system.RunAlarms
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.zIndex
import app.obsitime.data.WeekRules

/** What the path picker on the time log starts: a plain start, a start some minutes back, or with a focus ping. */
private data class PickFor(val title: String, val ago: Int = 0, val focus: Int = 0)

/**
 * Asks the time log for something from outside it (the top bar's ⋮, which lives in App): open Add past entry.
 * App can call [TimeLogNav.addPast]; the time log opens the sheet and clears the ask.
 */
object TimeLogNav {
    val askAddPast = MutableStateFlow(false)
    fun addPast() { askAddPast.value = true }

    /** Tap the title, or the Time log tab while on it: back to the top, with today open. */
    val askTop = MutableStateFlow(false)
    fun toTop() { askTop.value = true }

    /** A keyboard shortcut for the time log (see Keys.kt): "start", "stop", "switch", "resume" or "day". */
    val askKey = MutableStateFlow<String?>(null)
    fun key(what: String) { askKey.value = what }

    /**
     * Days of the last two weeks whose times overlap and whose row is out of sight: the count on the Time log
     * tab. Tapping the tab while on it then opens the newest of them, where the fix is ([fixOverlaps]).
     */
    val overlapsAway = MutableStateFlow(0)
    val askFixOverlaps = MutableStateFlow(false)
    fun fixOverlaps() { askFixOverlaps.value = true }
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
    // From the tracker's memory: read once at app start and kept warm, so the list is there in the first frame.
    var span by rememberSaveable { mutableIntStateOf(45) }
    val from = TimeDates.addDays(today, -span)
    val older = rememberDays(from, TimeDates.addDays(today, -1)).orEmpty()
    val exhausted = remember(older, span) {
        val oldestWindow = TimeDates.addDays(from, 90)
        // Judged only on the window just read, not on the last one still on screen while it reads.
        span >= 180 && older.firstOrNull()?.date == from && older.none { it.date < oldestWindow && it.entries.isNotEmpty() }
    }
    val todayDay = s.today
    // This week so far, for week goals on the running card and today's rows (null while it is read).
    val goalWeek = rememberWeekSoFar(todayDay)
    val days = remember(todayDay, older) {
        listOfNotNull(todayDay?.takeIf { it.entries.isNotEmpty() }) + older.asReversed().filter { it.entries.isNotEmpty() }
    }

    // Days of the last two weeks where two entries claim the same minutes, newest first.
    val overlapDays = remember(todayDay, older) {
        (listOfNotNull(todayDay) + older.takeLast(14)).filter { Overlaps.find(it).isNotEmpty() }.map { it.date }.distinct().sortedDescending()
    }
    // The ones whose row is out of sight (scrolled away, or under the running card) count on the Time log tab.
    val overlapsAway by remember(overlapDays) {
        derivedStateOf {
            val info = list.layoutInfo
            // Before the list is laid out nothing is known to be out of sight: no count that flashes and goes.
            if (info.visibleItemsInfo.isEmpty()) return@derivedStateOf emptyList<String>()
            val end = info.viewportEndOffset - info.afterContentPadding
            val seen = info.visibleItemsInfo.filter { it.offset + it.size / 2 < end && it.offset + it.size / 2 > info.viewportStartOffset }.map { it.key }.toSet()
            overlapDays.filter { it !in seen }
        }
    }
    LaunchedEffect(overlapsAway) { TimeLogNav.overlapsAway.value = overlapsAway.size }
    val open = remember { mutableStateMapOf<String, Boolean>() }
    fun isOpen(d: String) = open[d] ?: (d == today)
    var picked by remember { mutableStateOf(setOf<String>()) }
    var editing by remember { mutableStateOf<EntryDraft?>(null) }
    var holding by remember { mutableStateOf<DayEntry?>(null) }
    var stopSheet by remember { mutableStateOf<DayEntry?>(null) }
    var stopHold by remember { mutableStateOf(false) }
    var startHold by remember { mutableStateOf(false) }
    var switchBack by remember { mutableStateOf(false) }
    var startAt by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf<PickFor?>(null) }
    var dayView by rememberSaveable { mutableStateOf<String?>(null) }
    var fill by remember { mutableStateOf<Seg?>(null) }
    val pastDays = rememberPast(today)
    // One-tap guesses, learned from your own days: what you usually start about now (beside Start, and first in
    // its picker), and what usually comes after the task that runs (on the running card, and first in Switch).
    val phoneSet by app.phone.state.collectAsState()
    val usualTick = rememberTickState(60_000L)
    val runShown = s.running?.shown
    // Today's plan (made in Hours) comes first, even with Suggest the usual task off.
    val usualNow by remember(today, todayDay, s.rows, s.plan, phoneSet.usual, phoneSet.usualOff, runShown) {
        derivedStateOf {
            val minute = minuteNow(usualTick.value)
            Plan.due(s.plan, minute, todayDay, runShown)?.path
                ?: if (!phoneSet.usual) null
                else runCatching { SmartPick.usualNow(app.tracker.usualSlots(today), minute, todayDay, runShown) }.getOrNull()
        }
    }
    val follows by remember(runShown, older, todayDay, s.rows, s.plan) {
        derivedStateOf {
            runShown?.let { r ->
                Plan.after(s.plan, minuteNow(usualTick.value), r)?.path
                    ?: runCatching { SmartPick.follower(older.takeLast(42) + listOfNotNull(todayDay), r, s.rows) }.getOrNull()
            }
        }
    }
    // Today's untracked stretches of 15 minutes or more, between the first entry and now, shown in the list.
    // Gap starts being filled: their rows go at once, so a quick second tap cannot add the block twice.
    var filling by remember { mutableStateOf(setOf<Int>()) }
    LaunchedEffect(todayDay) { filling = emptySet() }
    val todayGaps = remember(todayDay) {
        todayDay?.gaps.orEmpty().filter { it.end - it.start >= 15 }.map { Seg(it.start, it.end, null) }
    }
    // Only the live parts read the clock, so the screen itself does not redraw every second.
    val tick = rememberTickState(if (s.running != null) 1000L else 60_000L)
    val nowMs = remember(tick) { { tick.value } }
    val view = LocalView.current

    /** Stops one alongside run; one too short to keep says so, as a normal stop does. */
    fun stopAlong(p: String) {
        Haptics.taskStop(view)
        scope.launch { if (app.tracker.stopAlongside(p) == null) say.show(MinEntry.words(MinEntry.of(s.shared))) }
    }

    fun onStopped(r: StopResult) {
        // A light tick on stop, from wherever it was stopped on this screen; a refusal when nothing ran.
        if (r == StopResult.NotRunning) Haptics.no(view) else Haptics.taskStop(view)
        when (r) {
            // "How was it?" grows up out of Start as the same small card as after a switch: Stop is one tap.
            // Ask for details when it stops: the Stop sheet opens with the note and your tags (its rating row too).
            is StopResult.Ended -> if (app.tracker.asksDetails(r.entry)) {
                app.tracker.markAsked(r.entry.date, r.entry.id)
                app.phone.update { it.copy(lastStop = null) }
                stopSheet = r.entry
            } else if (!app.tracker.asksAfterStop() || app.phone.value.lastStop?.id != r.entry.id) say.show("Stopped ${TimePaths.leafOf(r.entry.shown)}")
            is StopResult.Short -> say.show(MinEntry.words(r.min), "Keep") { app.tracker.keepShort(r.run, r.minutes) }
            StopResult.NotRunning -> {}
        }
    }
    fun addPast(at: String = today) {
        // Today, it starts in the latest untracked stretch (its last hour at most), so the new entry fills a gap
        // instead of cutting into what is there; with no gap, the hour up to now.
        val gap = if (at == today) todayGaps.lastOrNull() else null
        if (gap != null) { editing = EntryDraft(at, "", maxOf(gap.start, gap.end - 60), gap.end); return }
        val end = if (at == today) (minuteNow(System.currentTimeMillis()) / 5) * 5 else 10 * 60
        editing = EntryDraft(at, "", maxOf(0, end - 60), maxOf(1, end))
    }
    // "Since" dragged to a new start: with an entry ending right there, the line between the two moves (as in
    // the day view); else only the start moves, never into an earlier entry. Undo puts it back.
    fun nudgeStart(run: DayEntry, m: Int) {
        val old = run.start
        if (m == old) return
        val touching = s.today?.entries.orEmpty().firstOrNull { !it.running && it.id != run.id && it.until == old && it.start < old }
        scope.launch {
            if (touching != null) app.tracker.moveBoundary(run.date, touching, run, m)
            else app.tracker.saveEntry(run.date, run.id, run.path, m, null, run.rating, run.note, emptyList())
            say.show("Started ${Hm.of(m)}", "Undo") {
                scope.launch {
                    if (touching != null) app.tracker.moveBoundary(run.date, touching, run, old)
                    else app.tracker.saveEntry(run.date, run.id, run.path, old, null, run.rating, run.note, emptyList())
                }
            }
        }
    }
    // The three swipes that start a timer (an entry, Start, the running task) end what runs: Undo takes the new
    // entry out and the old one runs on, as if the swipe never happened.
    fun startWithUndo(p: String, said: String) {
        Haptics.taskStart(view)
        Shortcuts.used(app, p)
        scope.launch {
            runCatching { app.tracker.startWithUndo(p) }
                .onSuccess { u -> if (u != null) say.show(said, "Undo") { app.tracker.undoStart(u) } }
                .onFailure { say.show("Could not start it") }
        }
    }
    fun entryTap(e: DayEntry) { if (picked.isNotEmpty()) picked = picked.toggle(key(e)) else editing = draftOf(e) }
    fun entryHold(e: DayEntry) { if (picked.isNotEmpty()) picked = picked.toggle(key(e)) else holding = e }

    // A notification's "open this entry", and the evening check's "show the gaps".
    LaunchedEffect(focus, todayDay) {
        val f = focus ?: return@LaunchedEffect
        val e = todayDay?.entries?.firstOrNull { it.id == f.second && it.date == f.first }
            ?: runCatching { app.tracker.entry(f.first, f.second) }.getOrNull()
        if (e != null) editing = draftOf(e)
        onFocused()
    }
    LaunchedEffect(showGaps) { if (showGaps) { dayView = today; onGapsShown() } }
    val askAdd by TimeLogNav.askAddPast.collectAsState()
    LaunchedEffect(askAdd) { if (askAdd) { TimeLogNav.askAddPast.value = false; addPast() } }
    val askFix by TimeLogNav.askFixOverlaps.collectAsState()
    LaunchedEffect(askFix) {
        if (!askFix) return@LaunchedEffect
        TimeLogNav.askFixOverlaps.value = false
        (overlapsAway.firstOrNull() ?: overlapDays.firstOrNull())?.let { dayView = it }
    }
    val askTop by TimeLogNav.askTop.collectAsState()
    val still = reduceMotion()
    LaunchedEffect(askTop) {
        if (!askTop) return@LaunchedEffect
        TimeLogNav.askTop.value = false
        open[today] = true
        list.glideToTop(still)
    }

    val link = rememberVaultLink()
    // With GitSync on: one quiet line saying when it last synced, or that it did not (Settings › Sync).
    val coreSettings by app.settings.state.collectAsState()
    val sync = rememberGitSyncInfo(coreSettings)
    val syncLine = sync?.takeIf { it.on }?.short
    val syncBad = sync?.problem == true
    val ctx = LocalContext.current
    // The list ends with room for what floats over it (Start, or the running card with anything above it), so the
    // last day scrolls fully into view. Measured, since the card grows with a question or the "How was it?" card.
    var controlsPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val endRoom = if (controlsPx == 0) (if (s.running != null) RunningRoom else IdleRoom) + navBottom
        else with(density) { controlsPx.toDp() } + ControlsLift + navBottom + Space.l
    // Before the first read, with no copy from last time: quiet cards the shape of days, and no Start yet, so the
    // page never says nothing runs while it is still reading.
    val ready = s.loaded || s.seen
    Box(Modifier.fillMaxSize()) {
        // What runs now, in one block in thumb reach: the task, how long, since when, then Stop and Switch task.
        // With nothing running the same spot holds Start, so the main action never moves.
        val run = s.running
        // After a switch: "How was it?" for the one that ended, right above what runs now, for two minutes. It
        // grows up out of the panel, so the panel and Stop never move.
        val phone by app.phone.state.collectAsState()
        val last = phone.lastStop
        // The running card folds to one slim line (its handle, a swipe down, or Ctrl + H) so the whole day shows,
        // and opens again the same ways. Remembered. Keyboard focus follows the card from one shape to the other.
        var cardFocused by remember { mutableStateOf(false) }
        var refocus by remember { mutableStateOf(false) }
        val fullFocus = remember { FocusRequester() }
        val slimFocus = remember { FocusRequester() }
        fun setFolded(f: Boolean) {
            if (app.phone.value.cardFolded == f) return
            refocus = cardFocused
            app.phone.update { it.copy(cardFolded = f) }
        }
        // The 5-second clock is read only inside this derived value, so the time log itself does not redraw with it.
        val askTick = rememberTickState(5_000L)
        val todayNow by androidx.compose.runtime.rememberUpdatedState(s.today)
        val lastNow by androidx.compose.runtime.rememberUpdatedState(last)
        val runNow by androidx.compose.runtime.rememberUpdatedState(run)
        val ask by remember {
            androidx.compose.runtime.derivedStateOf {
                val l = lastNow
                l != null && WidgetState.showRate(l, maxOf(askTick.value, l.at), todayNow)
            }
        }
        // Resume: within 20 minutes of a stop, Start offers to carry on with what just ended, in one tap.
        val lastEnded = remember(todayDay) { todayDay?.entries?.filter { !it.running }?.maxByOrNull { it.until } }
        val lastEndedNow by androidx.compose.runtime.rememberUpdatedState(lastEnded)
        val resumeTick = rememberTickState(30_000L)
        val resume by remember {
            androidx.compose.runtime.derivedStateOf {
                val e = lastEndedNow
                if (runNow == null && e != null && minuteNow(resumeTick.value) - e.until in 0..ResumeMinutes) e else null
            }
        }
        // Keyboard shortcuts (a tablet or Chromebook keyboard): the same actions as the buttons here.
        val askKey by TimeLogNav.askKey.collectAsState()
        LaunchedEffect(askKey) {
            val k = askKey ?: return@LaunchedEffect
            TimeLogNav.askKey.value = null
            when (k) {
                "start", "switch" -> { pick = PickFor(if (s.running == null) "Start" else "Switch task") }
                "stop" -> { scope.launch { onStopped(app.tracker.stopInApp()) } }
                "resume" -> { val e = resume; if (e != null) scope.launch { app.tracker.resumeNow(e); Haptics.taskStart(view) } else say.show("Nothing to resume") }
                "day" -> { dayView = today }
                "fold" -> {
                    val f = !app.phone.value.cardFolded
                    setFolded(f)
                    if (s.running == null) say.show(if (f) "The timer card will start folded" else "The timer card will start open")
                }
            }
        }
        // A run gone on much longer than that path usually does (or through a night): the card asks, with Keep
        // going, Stop at the usual end and Stop now. Worked out once a minute, not each second.
        var keptRun by remember { mutableStateOf<String?>(null) }
        val minuteTick = rememberTickState(60_000L)
        val longAsk by remember(run?.id, run?.shown, s.runningStartMs, keptRun) {
            derivedStateOf {
                val r = run
                if (r == null || keptRun == r.id) null else longAskFor(ctx, app, r, s.runningStartMs, minuteTick.value)
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).zIndex(1f).navigationBarsPadding().padding(start = Space.gutter, end = Space.gutter, bottom = ControlsLift)
                .onSizeChanged { controlsPx = it.height },
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            AnimatedVisibility(ask, enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(), exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()) {
                if (last != null) AskCard(
                    title = TimePaths.leafOf(last.path).ifEmpty { last.path },
                    onRate = { r -> if (r != null) app.tracker.rate(last.date, last.id, r) },
                    onMore = {
                        val e = todayDay?.entries?.firstOrNull { it.id == last.id && it.date == last.date }
                        if (e != null) stopSheet = e
                    },
                    onClose = {
                        app.phone.update { it.copy(lastStop = null) }
                        app.tracker.dismissCard(last.date, last.id)
                    },
                )
            }
            // Alongside paths running with nothing else: their own small card, each with its Stop.
            if (run == null && s.alongside.isNotEmpty()) AlongCard(s.alongside, s.rows, nowMs) { p -> stopAlong(p) }
            // A long run's question always shows the whole card, folded or not: it needs an answer.
            if (run != null) AnimatedContent(
                phone.cardFolded && longAsk == null,
                Modifier.fillMaxWidth().onFocusChanged { cardFocused = it.hasFocus },
                transitionSpec = {
                    if (still) EnterTransition.None togetherWith ExitTransition.None
                    else (fadeIn() togetherWith fadeOut()).using(SizeTransform(clip = false))
                },
                contentAlignment = Alignment.BottomCenter, label = "runFold",
            ) { slim ->
            LaunchedEffect(Unit) { if (refocus) { refocus = false; runCatching { (if (slim) slimFocus else fullFocus).requestFocus() } } }
            if (slim) SlimRunBar(
                run = run, rows = s.rows, nowMs = nowMs, startMs = s.runningStartMs,
                goal = remember(run.shown, s.rows, todayDay, goalWeek) { dayGoal(run.shown, s.rows, todayDay, goalWeek) },
                onOpen = { setFolded(false) },
                onStop = { scope.launch { onStopped(app.tracker.stopInApp()) } },
                focus = slimFocus,
            ) else Box(
                // A short screen (landscape, a big font): the card scrolls inside itself so Stop is always reachable.
                LocalConfiguration.current.screenHeightDp.let { h ->
                    if (h < 560) Modifier.heightIn(max = (h * 0.62f).dp).verticalScroll(rememberScrollState()) else Modifier
                },
            ) { RunningPanel(
                run = run, startMs = s.runningStartMs, rows = s.rows, nowMs = nowMs,
                backTo = remember(run.shown, todayDay, s.recents) {
                    GestureMath.previousPath(todayDay?.entries.orEmpty().filter { !it.running }.map { it.shown to it.until }, s.recents, run.shown)
                },
                onSwitchBack = { p -> startWithUndo(p, "Switched to ${TimePaths.leafOf(p).ifEmpty { p }}") },
                // A drag on "Since" stays out of earlier entries; only today's run (one from last night uses the wheel).
                sinceFloor = if (run.date == today) remember(run.start, todayDay) {
                    GestureMath.nudgeFloor(run.start, todayDay?.entries.orEmpty().filter { it.id != run.id && !it.running }.map { it.start to it.until })
                } else null,
                onSinceNudge = { m -> nudgeStart(run, m) },
                focusMinutes = if (phone.focusId == run.id) phone.focusMinutes else 0,
                goal = remember(run.shown, s.rows, todayDay, goalWeek) { dayGoal(run.shown, s.rows, todayDay, goalWeek) },
                onOpen = { editing = draftOf(run) },
                onOpenHold = { switchBack = true },
                onSince = { startAt = true },
                onStop = { scope.launch { onStopped(app.tracker.stopInApp()) } },
                onStopHold = { stopHold = true },
                onSwitch = { pick = PickFor("Switch task") },
                then = follows,
                onThen = { p -> startWithUndo(p, "Switched to ${TimePaths.leafOf(p).ifEmpty { p }}") },
                ask = longAsk,
                onKeep = {
                    RunAlarms.keep(ctx, run.id)
                    keptRun = run.id
                },
                onStopAt = { ms ->
                    val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
                    scope.launch { onStopped(app.tracker.stopInApp(at)) }
                },
                onFold = if (longAsk == null) ({ setFolded(true) }) else null,
                foldFocus = fullFocus,
                alongside = s.alongside,
                onStopAlong = { p -> stopAlong(p) },
            ) }
            } else if (ready) {
                val r = resume
                // A day off (or Quiet today on this phone) shows as a small mark on Start itself, not a new line.
                val sharedOff = s.shared.isDayOff(today)
                val dayOffToday = sharedOff || phone.quietDate == today
                // A run of days off says how long it lasts ("Off until Sun"); one day, or Quiet today, says today only.
                val offWords = if (sharedOff) remember(today, s.shared.daysOff, s.shared.weekStart) { WeekRules.offWords(today, WeekRules.of(s.shared)) } else null
                // Start stays in the same spot; soon after a stop, Resume sits beside it like Switch beside Stop.
                // Swipe Start either way: start what you did last again, with no picker.
                val again = lastEnded?.shown ?: s.recents.firstOrNull()
                val againAction = again?.let { p ->
                    SwipeAction("Start ${TimePaths.leafOf(p).ifEmpty { p }} again", Icons.Rounded.PlayArrow) {
                        startWithUndo(p, "Started ${TimePaths.leafOf(p).ifEmpty { p }}")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    SwipeRow(againAction, againAction, Modifier.weight(1f), background = Color.Transparent, hint = MaterialTheme.colorScheme.surfaceContainerHighest, inset = 0.dp, shape = CircleShape) {
                        HoldPill(
                            "Start", onClick = { pick = PickFor("Start") },
                            onHold = { startHold = true }, holdLabel = "Start earlier, for a set time, or add a past entry",
                            lead = if (dayOffToday) Icons.Rounded.BeachAccess else null,
                            stateText = if (dayOffToday) offWords ?: "No reminders today" else null,
                        )
                    }
                    // With nothing to resume, the same spot offers what you usually start about now ("Start School").
                    val u = usualNow
                    AnimatedVisibility(r != null || u != null, Modifier.weight(1f), enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(), exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut()) {
                        // Keeps the last one on screen while it shrinks away. A DayEntry is a Resume, a String a usual path.
                        val keep = remember { mutableStateOf<Any?>(null) }
                        if (r != null) keep.value = r else if (u != null) keep.value = u
                        when (val k = keep.value) {
                            is DayEntry -> PillButton(
                                "Resume ${TimePaths.leafOf(k.shown).ifEmpty { k.shown }}",
                                { scope.launch { app.tracker.resumeNow(k); Haptics.taskStart(view) } },
                                Modifier.fillMaxWidth(), tone = PillTone.Quiet,
                            )
                            is String -> PillButton(
                                "Start ${TimePaths.leafOf(k).ifEmpty { k }}",
                                { startWithUndo(k, "Started ${TimePaths.leafOf(k).ifEmpty { k }}") },
                                Modifier.fillMaxWidth(), tone = PillTone.Quiet,
                            )
                            else -> {}
                        }
                    }
                }
            }
        }

        // Drawn under the controls but after them in this code, so Tab reaches Start or the running card first
        // (right after the top bar) instead of only after the whole endless list. A row that takes keyboard focus
        // scrolls clear of what floats over the list's end, not just into the window behind it.
        val endPx = with(density) { endRoom.toPx() }
        val clearOfControls = remember(endPx) { ClearOfEnd(endPx) }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides clearOfControls) {
            LazyColumn(
                Modifier.fillMaxSize(), state = list,
                contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, top = Space.s, bottom = endRoom),
            ) {
                if (!ready && days.isEmpty()) items(3, key = { "waiting-day-$it" }) {
                    GroupCard(Modifier.padding(vertical = Space.xs)) { Box(Modifier.fillMaxWidth().height(76.dp)) }
                }
                // No vault: tracking works the same, kept on the phone. One calm line, never a blocking screen.
                if (s.loaded && (!s.vault || s.onPhone > 0)) item("phone") {
                    NotInVault(
                        text = if (!s.vault) "Not saved to Obsidian yet" else "${s.onPhone} not in Obsidian yet",
                        action = if (!s.vault) "Link vault" else "Try again",
                        onAction = { if (!s.vault) link.launch(link.other != null) else scope.launch { runCatching { app.tracker.load() } } },
                    )
                } else if (s.loaded && syncLine != null) item("gitsync") {
                    // "Not synced · Sync now" opens GitSync (that wakes it) and asks again; "Synced 2 min ago" just says.
                    NotInVault(
                        text = syncLine,
                        action = if (syncBad) "Sync now" else null,
                        onAction = { GitSync.openAndSync(ctx) },
                    )
                }
                // A new phone on a vault with another phone's settings: one line, asked once.
                if (s.loaded && s.vault) item("new-phone") { NewPhoneOffer(say) }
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
                // Today's plan, counts and Rate the day (as in Hours): one card, only when there is something in it.
                if (s.loaded && s.vault && (s.plan.isNotEmpty() || s.counts.isNotEmpty() || s.rating != null || minuteNow(usualTick.value) >= s.rateAt || hasDayGoals(s.rows, todayDay) || s.todayTasks.isNotEmpty() || s.oneThing.isSet || s.funnels.isNotEmpty() || s.tryNext.isNotBlank() || Pyramid.asksOneThing(minuteNow(usualTick.value), s.aims.size, s.tasks.size, s.yesterdayThing.isSet, false))) item("plan") {
                    TodayPlanCard(say, minuteNow(usualTick.value))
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
                    // Each entry's edge fills toward its path's goal: that day's daily goal; today also the week's.
                    val goalOf = remember(d, s.rows, goalWeek) { entryGoals(s.rows, d, if (d.date == today) goalWeek else null) }
                    DayGroup(
                        goalOf = goalOf,
                        day = d, entries = d.entries, today = today, open = isOpen(d.date), rows = s.rows,
                        nowMs = nowMs, runningStartMs = s.runningStartMs, picked = picked,
                        onToggle = { open[d.date] = !isOpen(d.date) },
                        onStrip = { dayView = d.date },
                        onEntry = ::entryTap, onEntryHold = ::entryHold,
                        modifier = Modifier.padding(vertical = Space.xs).animateItem(),
                        gaps = if (d.date == today && picked.isEmpty()) todayGaps.filter { it.start !in filling } else emptyList(),
                        gapGuess = { g -> s.guesses[g.start]?.path ?: runCatching { GapGuess.guess(today, Gap(g.start, g.end), pastDays)?.path }.getOrNull() },
                        onGap = { g -> fill = g },
                        onGuess = { g, p ->
                            if (g.start !in filling) {
                            filling = filling + g.start
                            Haptics.start(view)
                            scope.launch {
                                val id = try { app.tracker.addNow(today, p, g.start, g.end) } catch (e: Exception) { filling = filling - g.start; throw e }
                                say.show("Filled with ${TimePaths.leafOf(p).ifEmpty { p }}", "Undo") { scope.launch { app.tracker.removeNow(today, id) } }
                            }
                            }
                        },
                        onTotalHold = { openDayNote(ctx, app, d.date, say) },
                        onEntryContinue = { e -> startWithUndo(e.shown, "Started ${TimePaths.leafOf(e.shown).ifEmpty { e.shown }}") },
                        onEntryDelete = { e ->
                            scope.launch {
                                val gone = app.tracker.removeNow(e.date, e.id) ?: return@launch
                                say.show("Deleted ${TimePaths.leafOf(e.shown).ifEmpty { e.shown }}", "Undo") { app.tracker.restore(e.date, gone) }
                            }
                        },
                        onEntryStop = { scope.launch { onStopped(app.tracker.stopInApp()) } },
                        onOnly = { days.forEach { other -> open[other.date] = other.date == d.date } },
                        // Times that overlap say so on the day's own row; a tap there opens the day, where the fix is.
                        onOverlap = { dayView = d.date },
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
        }

        EntryPickBar(picked, { picked = it }, { days.flatMap { d -> d.entries.map(::key) }.toSet() }, say, Modifier.align(Alignment.TopCenter).zIndex(2f))

        AnimatedVisibility(
            dayView != null,
            Modifier.zIndex(2f),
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
        PathPickerSheet(
            title = when { p.title.startsWith("Switched") -> p.title; p.focus > 0 -> "Start for ${TimeDates.duration(p.focus)}"; p.ago > 0 -> "Started ${p.ago} min ago"; else -> p.title },
            // What usually comes at this hour and weekday first, then the rest of the recents.
            // Switch puts what usually follows the running task first; Start, what you usually start about now.
            known = s.known,
            recents = remember(s.next, s.recents, follows, usualNow, p.title) {
                val first = if (s.running != null) follows else usualNow
                (listOfNotNull(first) + s.next + s.recents).distinctBy { TimePaths.keyOf(it) }
            },
            rows = s.rows,
            today = todayDay?.rolled.orEmpty(), running = s.running?.shown,
            onColour = { PathColour.open(it) },
            onDismiss = { pick = null },
            onPick = { path, ago ->
                val clean = TimePaths.cleanPath(path)
                // A path never used before: it gets a colour of its own, and a way to pick another right here.
                val isNew = s.known.none { TimePaths.keyOf(it) == TimePaths.keyOf(clean) }
                if (isNew) say.show("Started ${TimePaths.leafOf(clean).ifEmpty { clean }}", "Colour") { PathColour.open(clean) }
                if (p.focus > 0) app.tracker.startFor(clean, p.focus) else app.tracker.start(clean, if (ago > 0) ago else p.ago)
                Haptics.taskStart(view)
                Shortcuts.used(app, clean)
                pick = null
            },
        )
    }
    if (startHold) StartHoldSheet(
        dayOff = s.shared.isDayOff(today),
        today = today,
        offUntil = WeekRules.offUntil(today, WeekRules.of(s.shared)),
        onDismiss = { startHold = false },
        onPick = { ago, f -> startHold = false; pick = PickFor("Start", ago, f) },
        onAddPast = { startHold = false; addPast() },
        onDayOff = { off ->
            app.tracker.dayOff(off = off)
            say.show(if (off) "Day off. No reminders until tomorrow." else "Reminders are back on")
        },
        onDayOffUntil = { end ->
            app.tracker.dayOffUntil(today, end)
            say.show(if (end <= today) "Day off. No reminders until tomorrow." else "Days off until ${WeekRules.dayWords(today, end)}. No reminders till then.")
        },
    )
    if (stopHold) s.running?.let { r ->
        StopHoldSheet(r, say, onDismiss = { stopHold = false }, onEdit = { editing = draftOf(it) }, onStopped = ::onStopped)
    }
    if (switchBack) SwitchBackSheet(
        onDismiss = { switchBack = false },
        onPick = { ago -> switchBack = false; pick = PickFor("Switched $ago min ago", ago) },
    )
    if (startAt) s.running?.let { r -> StartTimeSheet(r, say, onClose = { startAt = false }) }
    holding?.let { e ->
        EntryHoldSheet(
            e, say, onDismiss = { holding = null }, onEdit = { editing = draftOf(it) }, onStopped = ::onStopped,
            onPickMore = { picked = setOf(key(it)) },
        )
    }
    editing?.let { d -> EntrySheet(d, say, onClose = { editing = null }) }
    fill?.let { g ->
        FillSheet(today, g, s.guesses[g.start]?.path ?: runCatching { GapGuess.guess(today, Gap(g.start, g.end), pastDays)?.path }.getOrNull(), say, onClose = { fill = null }, onDetails = { draft -> fill = null; editing = draft })
    }
    stopSheet?.let { e -> StopSheet(e, say, onClose = { stopSheet = null }) }
}

/** Opens the note a day's time lives in, in Obsidian. Says why when it cannot. */
fun openDayNote(ctx: android.content.Context, app: ObsiTimeApp, date: String, say: Say) {
    val path = app.tracker.sourcePathFor(date)
    val vault = VaultNotes.vaultName(app.settings.state.value)
    if (path == null || vault.isEmpty()) { say.show("Link a vault to open notes"); return }
    if (!Sender.openNote(ctx, vault, path)) say.show("Obsidian is not installed")
}

/** A set with [k] added, or taken out when it is there. */
fun Set<String>.toggle(k: String): Set<String> = if (k in this) this - k else this + k

/** "Not saved to Obsidian yet · Link vault": small and quiet, the action one tap. No [action]: the line alone. */
@Composable
private fun NotInVault(text: String, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        if (action == null) {
            Text(text, Modifier.padding(vertical = Space.m), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Row
        }
        Text("$text · ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            action,
            Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = Space.xs, vertical = Space.m),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** How long after a stop Start offers Resume beside it. */
private const val ResumeMinutes = 20

/** How high Start, or the running block, stands over the navigation bar: just above the tabs (App's dock). */
internal val ControlsLift = 88.dp

/** About how tall the running block is, for the list's end room and the notices above it. */
internal val RunningPanelHeight = 204.dp

/** The folded running card: one line with the path, the time and Stop. */
internal val SlimBarHeight = 56.dp

/** The Start pill's height. */
internal val StartPillHeight = 52.dp

private val RunningRoom = ControlsLift + RunningPanelHeight + Space.xl
private val IdleRoom = ControlsLift + StartPillHeight + Space.xl

/** "4:07" under an hour, "1:17:05" past it: the running time read like a clock. */
fun clockText(ms: Long): String {
    val s = maxOf(0L, ms / 1000)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/**
 * What runs now, read top to bottom like a clock: the task (tap to edit it), how long it has run, since when
 * (tap to change the start), then Stop (the one main action; hold for Stop at a time or Discard) and Switch task.
 */
@Composable
private fun RunningPanel(
    run: DayEntry,
    startMs: Long,
    rows: Map<String, app.obsi.core.time.PathRow>,
    nowMs: () -> Long,
    focusMinutes: Int,
    goal: DayGoal?,
    onOpen: () -> Unit,
    onOpenHold: () -> Unit,
    onSince: () -> Unit,
    onStop: () -> Unit,
    onStopHold: () -> Unit,
    onSwitch: () -> Unit,
    /** What usually comes after this task: a one-tap "Then X" beside Since; null: none. */
    then: String? = null,
    onThen: (String) -> Unit = {},
    /** What a sideways swipe on the task switches back to; null: no swipe. */
    backTo: String? = null,
    onSwitchBack: (String) -> Unit = {},
    /** The earliest a drag on "Since" may move the start to; null: no drag (the tap still opens the wheels). */
    sinceFloor: Int? = null,
    onSinceNudge: (Int) -> Unit = {},
    /** The run has gone on much longer than usual: the card asks, and its buttons answer. */
    ask: LongAsk? = null,
    onKeep: () -> Unit = {},
    onStopAt: (Long) -> Unit = {},
    /** Folds the card to its slim line (the handle on top, or a swipe down); null: no handle (a question is up). */
    onFold: (() -> Unit)? = null,
    foldFocus: FocusRequester? = null,
    /** Alongside paths running with it ([Alongside]): a line each under Since, with its own Stop. */
    alongside: List<Alongside.Run> = emptyList(),
    onStopAlong: (String) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    // The focus ring on Stop: how far toward the ping, in steps small enough to look smooth.
    val focus by remember(focusMinutes, startMs) {
        androidx.compose.runtime.derivedStateOf {
            if (focusMinutes <= 0) null else ((nowMs() - startMs) / (focusMinutes * 60_000f) * 400).toInt() / 400f
        }
    }
    // Today's goal for this path, counting the running minutes live (they are only in the day's sums up to the last read).
    val goalDone by remember(goal, startMs, run.min) {
        androidx.compose.runtime.derivedStateOf { goal?.let { it.done - run.min + liveMinutes(startMs, nowMs()) } }
    }
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.group),
        color = scheme.surfaceContainerHigh, shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth().then(if (onFold != null) Modifier.foldSwipe(down = true, onFold) else Modifier),
    ) {
        Column(Modifier.padding(start = Space.l, end = Space.l, bottom = Space.l, top = if (onFold != null) 0.dp else Space.l)) {
            if (onFold != null) FoldHandle("Fold the timer card", onFold, foldFocus)
            // The task and its big time are one tap target: it opens the entry (path, start, tags, note) and the
            // timer keeps running. "Since" under it has its own tap, for the start time alone.
            // Swipe the task either way to switch back to what ran before it, like flicking between apps.
            val back = backTo?.let { p -> SwipeAction("Back to ${TimePaths.leafOf(p).ifEmpty { p }}", Icons.Rounded.SwapHoriz) { onSwitchBack(p) } }
            SwipeRow(back, back, background = scheme.surfaceContainerHigh, hint = scheme.surfaceContainerHighest, inset = 0.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.tile)) {
                Column(
                    Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(Radius.tile))
                        .combinedClickable(
                            onClickLabel = "Edit this entry", onClick = onOpen,
                            // Hold = the running entry's menu (Stop at, Add tag, Colour…), as on every other row.
                            onLongClickLabel = "Switch, from a few minutes ago", onLongClick = onOpenHold,
                        ).padding(vertical = Space.xs),
                ) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                        GoalDot(pathColour(run.shown, rows), goal, goalDone)
                        androidx.compose.foundation.layout.Spacer(Modifier.padding(start = Space.s))
                        PathText(run.shown, Modifier.weight(1f))
                    }
                    LiveClock(nowMs, startMs)
                }
            }
            // Drag "Since" sideways to nudge the start a minute at a time; let go to keep it (with Undo).
            var nudge by remember { mutableStateOf<Int?>(null) }
            var ceil by remember { mutableIntStateOf(0) }
            var lastShown by remember { mutableIntStateOf(run.start) }
            val stepPx = with(density) { GestureMath.NUDGE_DP_PER_MINUTE.dp.toPx() }
            val floor = sinceFloor
            fun nudged(steps: Int) = GestureMath.nudgedStart(run.start, steps, latest = ceil, earliest = floor ?: 0)
            val shownStart = nudge?.let { nudged(it) } ?: run.start
            val nudgeActions = if (floor == null) emptyList() else listOf(-5 to "Start 5 min earlier", 5 to "Start 5 min later").map { (d, label) ->
                CustomAccessibilityAction(label) {
                    val m = GestureMath.nudgedStart(run.start, d, latest = minuteNow(nowMs()), earliest = floor)
                    if (m != run.start) onSinceNudge(m)
                    m != run.start
                }
            }
            // "Then Homework" at the end of the Since line: one tap switches to what usually comes next, with Undo.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (shownStart == run.start) "Since ${startedAt(run.date, run.start)}" else "Since ${startedAt(run.date, shownStart)} · ${GestureMath.nudgeWords(shownStart - run.start)}",
                    Modifier.clip(CircleShape)
                        .sideScrub(
                            enabled = floor != null,
                            onStart = {
                                ceil = minuteNow(nowMs())
                                lastShown = run.start
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onMove = { dx ->
                                val n = GestureMath.steps(dx, stepPx)
                                nudge = n
                                val m = nudged(n)
                                // A tick on each five minutes, and at the ends, like the day strip's lines.
                                if (m != lastShown) {
                                    if (m % 5 == 0 || m == ceil || m == (floor ?: 0)) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    lastShown = m
                                }
                            },
                            onEnd = { dx ->
                                val m = nudged(GestureMath.steps(dx, stepPx))
                                nudge = null
                                if (m != run.start) onSinceNudge(m)
                            },
                            onCancel = { nudge = null },
                        )
                        .clickable(onClickLabel = "Change the start time", onClick = onSince)
                        .semantics { if (nudgeActions.isNotEmpty()) customActions = nudgeActions }
                        .padding(vertical = Space.s),
                    style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = Tabular),
                    color = if (nudge != null) scheme.primary else scheme.onSurfaceVariant,
                )
                val next = then
                if (next != null && ask == null && nudge == null) {
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    RowAction("Then ${TimePaths.leafOf(next).ifEmpty { next }}", { onThen(next) })
                }
            }
            alongside.forEach { a -> AlongLine(a, rows, nowMs) { onStopAlong(a.path) } }
            // "Longer than usual. Still on School?" with Keep going beside it; the buttons under it answer.
            if (ask != null) Row(Modifier.fillMaxWidth().padding(top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                Text(ask.question, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = scheme.primary)
                RowAction("Keep going", onKeep)
            }
            Row(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                val f = focus
                val stopAt = ask?.stopAtMs
                if (ask != null && stopAt != null) {
                    PillButton(ask.stopAtWords, { onStopAt(stopAt) }, Modifier.weight(1f))
                    PillButton("Stop now", onStop, Modifier.weight(1f), tone = PillTone.Quiet)
                } else {
                    HoldPill(
                        if (ask != null) "Stop now" else "Stop", onClick = onStop, onHold = onStopHold, holdLabel = "Stop at a time, or discard", modifier = Modifier.weight(1f),
                        ring = f, ringOver = (f ?: 0f) >= 1f,
                        stateText = f?.let { if (it >= 1f) "Focus time is up" else "Focus ${TimeDates.duration((focusMinutes * (1 - it)).toInt().coerceAtLeast(1))} left" },
                    )
                    PillButton("Switch task", onSwitch, Modifier.weight(1f), tone = PillTone.Quiet)
                }
            }
        }
    }
}

/** One alongside run on the running card: its colour, its path, how long so far, and its own Stop. */
@Composable
private fun AlongLine(a: Alongside.Run, rows: Map<String, app.obsi.core.time.PathRow>, nowMs: () -> Long, onStop: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val name = TimePaths.leafOf(a.path).ifEmpty { a.path }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) { contentDescription = "$name, running alongside" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(pathColour(a.path, rows)))
        androidx.compose.foundation.layout.Spacer(Modifier.padding(start = Space.s))
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(
            liveDuration(nowMs() - a.startMs), style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = Tabular),
            color = scheme.onSurfaceVariant, modifier = Modifier.padding(end = Space.s),
        )
        RowAction("Stop", onStop)
    }
}

/** Alongside paths running while nothing else does: the same lines, on a card of their own. */
@Composable
private fun AlongCard(runs: List<Alongside.Run>, rows: Map<String, app.obsi.core.time.PathRow>, nowMs: () -> Long, onStop: (String) -> Unit) {
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.group),
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth().padding(bottom = Space.s),
    ) {
        Column(Modifier.padding(horizontal = Space.l, vertical = Space.s)) { runs.forEach { a -> AlongLine(a, rows, nowMs) { onStop(a.path) } } }
    }
}

/**
 * The grab line on top of the running card, as on a sheet: tap it (or Enter on it) to fold the card. It is the
 * card's own edge, so no new button appears; a swipe down anywhere on the card does the same.
 */
@Composable
private fun FoldHandle(label: String, onClick: () -> Unit, focus: FocusRequester?) {
    Box(
        Modifier.fillMaxWidth().height(24.dp)
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .clip(RoundedCornerShape(Radius.tile))
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(width = 32.dp, height = 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
    }
}

/** A swipe down (to fold) or up (to open) on the running card, past a short pull or with a flick. */
@Composable
private fun Modifier.foldSwipe(down: Boolean, onDone: () -> Unit): Modifier {
    val far = with(LocalDensity.current) { 32.dp.toPx() }
    val pulled = remember { floatArrayOf(0f) }
    val done by androidx.compose.runtime.rememberUpdatedState(onDone)
    return this.draggable(
        rememberDraggableState { d -> pulled[0] += d },
        Orientation.Vertical,
        onDragStarted = { pulled[0] = 0f },
        onDragStopped = { v ->
            val way = if (down) 1f else -1f
            if (pulled[0] * way > far || v * way > 1200f) done()
            pulled[0] = 0f
        },
    )
}

/**
 * The running card folded: the path, how long, and Stop, in one line where Start sits when nothing runs, so the
 * day above shows in full. Tap the line, or swipe it up, to open the whole card again.
 */
@Composable
private fun SlimRunBar(
    run: DayEntry,
    rows: Map<String, app.obsi.core.time.PathRow>,
    nowMs: () -> Long,
    startMs: Long,
    onOpen: () -> Unit,
    onStop: () -> Unit,
    focus: FocusRequester,
    goal: DayGoal? = null,
) {
    val scheme = MaterialTheme.colorScheme
    // The same goal ring as the open card, so folding it loses nothing.
    val goalDone by remember(goal, startMs, run.min) {
        androidx.compose.runtime.derivedStateOf { goal?.let { it.done - run.min + liveMinutes(startMs, nowMs()) } }
    }
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(Radius.group), color = scheme.surfaceContainerHigh, shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth().foldSwipe(down = false, onOpen),
    ) {
        Box {
            // The same grab line as the open card, so it reads as the card's edge, folded down.
            Box(Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(width = 32.dp, height = 4.dp).clip(CircleShape).background(scheme.outlineVariant))
            Row(Modifier.fillMaxWidth().heightIn(min = SlimBarHeight), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = SlimBarHeight).focusRequester(focus)
                        .clip(RoundedCornerShape(Radius.group))
                        .clickable(onClickLabel = "Open the timer card", onClick = onOpen)
                        .padding(start = Space.l, end = Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GoalDot(pathColour(run.shown, rows), goal, goalDone)
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(start = Space.s))
                    PathText(run.shown, Modifier.weight(1f))
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(start = Space.s))
                    Text(
                        clockText(nowMs() - startMs),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = Tabular),
                        color = scheme.onSurface,
                    )
                }
                IconButton(onClick = onStop, Modifier.padding(end = Space.xs)) { Icon(Icons.Rounded.Stop, contentDescription = "Stop") }
            }
        }
    }
}

/**
 * Brings a row that takes keyboard focus into the part of the list not covered by what floats over its end
 * (Start or the running card, and the tabs): [endPx] at the bottom counts as out of sight.
 */
private class ClearOfEnd(private val endPx: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val usable = (containerSize - endPx).coerceAtLeast(1f)
        val trailing = offset + size
        return when {
            offset >= 0f && trailing <= usable -> 0f
            size > usable || offset < 0f -> offset
            else -> trailing - usable
        }
    }
}

/** What the running card asks about a long run: the question, and the stop time to offer (null: only Stop now). */
data class LongAsk(val question: String, val stopAtMs: Long?, val stopAtWords: String)

/**
 * The question for [run] when it has gone on much longer than its path usually does, or through a night (see
 * [LongRun]); null while it has not, or once Keep going was picked (here or on the notification).
 */
fun longAskFor(ctx: android.content.Context, app: ObsiTimeApp, run: DayEntry, startMs: Long, nowMs: Long): LongAsk? {
    if (RunAlarms.kept(ctx, run.id)) return null
    // Off the clock (sleep): a long night is the point, so it never asks "Still Sleep?".
    if (OffClock.current.isOff(run)) return null
    val ran = liveMinutes(startMs, nowMs)
    val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
    val crossed = LongRun.crossedNight(run.date, TimeDates.ymd(now), now.hour * 60 + now.minute)
    val usual = app.tracker.usualFor(run.shown)
    if (!LongRun.isLong(usual, RunAlarms.hours(ctx), ran, crossed)) return null
    val guess = RunAlarms.stopGuess(ctx, startMs, usual, ran)?.takeIf { it in (startMs + 60_000L) until nowMs }
    val words = guess?.let { ms ->
        val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
        val clock = Hm.of(t.hour * 60 + t.minute)
        if (t.toLocalDate() == now.toLocalDate()) "Stop at $clock"
        else "Stop at " + t.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) + " " + clock
    }.orEmpty()
    return LongAsk(LongRun.question(TimePaths.leafOf(run.shown).ifEmpty { run.shown }, usual, ran, crossed), guess, words)
}

/** Today's (or this week's) goal or limit for a path or the nearest path above it that has one: minutes done and the target. */
data class DayGoal(val done: Int, val target: Int, val limit: Boolean, val words: String, val per: String = "day")

/**
 * The goal that holds now for [path], from it or its nearest parent with one: a daily goal that counts today, or
 * a week goal over [week] (this week so far; null while it is read, and then no week goal shows).
 */
fun dayGoal(path: String, rows: Map<String, app.obsi.core.time.PathRow>, today: Day?, week: List<Day>? = null): DayGoal? {
    val g = GoalNow.forPath(path, rows, today, week) ?: return null
    return DayGoal(g.done, g.target, !g.atLeast, g.words, g.per)
}

/** A day group's entry to its goal now (see [GoalNow.forPath]), remembered per path. */
fun entryGoals(rows: Map<String, app.obsi.core.time.PathRow>, day: Day, week: List<Day>?): (DayEntry) -> GoalNowItem? {
    if (rows.values.none { it.goal.isNotBlank() }) return { null }
    val memo = HashMap<String, GoalNowItem?>()
    return { e -> memo.getOrPut(TimePaths.keyOf(e.shown)) { GoalNow.forPath(e.shown, rows, day, week) } }
}

/** True when some time goal counts today: today's card then shows it. */
fun hasDayGoals(rows: Map<String, app.obsi.core.time.PathRow>, today: Day?): Boolean =
    today != null && rows.values.any { r -> !r.archived && Goals.parse(r.goal)?.let { it.per == "week" || (it.per == "day" && it.countsOn(today.date)) } == true }

/**
 * The running path's dot, with today's goal as a thin ring round it: it fills toward the goal, and a passed limit
 * turns it to the error colour. No goal: the plain dot.
 */
@Composable
private fun GoalDot(colour: androidx.compose.ui.graphics.Color, goal: DayGoal?, done: Int?) {
    if (goal == null || done == null) { PathDot(colour, size = 12); return }
    val scheme = MaterialTheme.colorScheme
    val fill = Goals.fill(done, goal.target)
    val over = goal.limit && done > goal.target
    val ring = if (over) scheme.error else colour
    val track = scheme.outlineVariant
    Box(
        Modifier.size(24.dp).spoken("${TimeDates.duration(done)} of ${TimeDates.duration(goal.target)} " + (if (goal.per == "week") "this week" else "today") + if (over) ", over the limit" else ""),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
            val st = 2.5.dp.toPx()
            val inset = st / 2
            val arc = androidx.compose.ui.geometry.Size(size.width - st, size.height - st)
            drawArc(track, 0f, 360f, false, androidx.compose.ui.geometry.Offset(inset, inset), arc, style = androidx.compose.ui.graphics.drawscope.Stroke(st))
            if (fill > 0f) drawArc(ring, -90f, 360f * fill, false, androidx.compose.ui.geometry.Offset(inset, inset), arc, style = androidx.compose.ui.graphics.drawscope.Stroke(st, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        PathDot(colour, size = 12)
    }
}

private fun Modifier.spoken(text: String): Modifier = this.then(Modifier.semantics { contentDescription = text })

/** The running time, big. Only this redraws each second. */
@Composable
private fun LiveClock(nowMs: () -> Long, startMs: Long) {
    RollingText(
        clockText(nowMs() - startMs),
        MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = Tabular),
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/**
 * Changes when the running entry started, on the same wheels as everywhere else. Saving says what it trims when
 * the new start runs into an earlier entry, with Undo for anything removed.
 */
@Composable
fun StartTimeSheet(run: DayEntry, say: Say, onClose: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val scope = rememberCoroutineScope()
    val sheet = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val others = rememberNear(run.date)
    SmoothSheet(onDismissRequest = onClose, sheetState = sheet) {
        ClockStep("Started at", run.start, onBack = null, caption = breadcrumb(run.shown)) { m, _ ->
            // The run's own note date and the wall clock (not the day as you see it): both are calendar times.
            if (run.date == TimeDates.ymd(java.time.LocalDate.now()) && m > clockNow()) {
                say.show("Pick a time before now")
                return@ClockStep
            }
            val trims = DayStart.overlaps(others, run.id, run.date, m, maxOf(m + 1, run.until))
            scope.launch {
                val gone = app.tracker.saveEntry(run.date, run.id, run.path, m, null, run.rating, run.note, trims)
                onClose()
                if (gone.isNotEmpty()) say.show(if (gone.size == 1) "Started ${Hm.of(m)}. 1 entry removed" else "Started ${Hm.of(m)}. ${gone.size} entries removed", "Undo") { app.tracker.restoreMany(gone) }
                else say.show("Started ${Hm.of(m)}")
            }
        }
    }
}

/** "School · How was it?" with Bad, OK and Good, and a close button: the in-app question after a switch. */
@Composable
private fun AskCard(title: String, onRate: (Int?) -> Unit, onMore: () -> Unit, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // Swipe it sideways to put it away, like a notification: the same as its close button.
    androidx.compose.material3.Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.group), color = scheme.surfaceContainer, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth().swipeAway("Not now", onAway = onClose)) {
    Column(Modifier.padding(start = Space.l, end = Space.xs, top = Space.xs, bottom = Space.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$title · How was it?", style = MaterialTheme.typography.titleSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = onMore) { Icon(Icons.Rounded.Edit, contentDescription = "Add a note or tags") }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Not now") }
        }
        RatingRow(null, onRate, Modifier.padding(end = Space.m - Space.xs))
    }
    }
}
