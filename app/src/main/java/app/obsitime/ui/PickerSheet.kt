package app.obsitime.ui

import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import app.obsitime.data.GestureMath
import app.obsi.core.ui.Tabular
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.obsi.core.time.PathQuery
import app.obsi.core.time.PathRow
import app.obsi.core.time.PickRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.Caption
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.PathDot
import app.obsi.core.ui.PathText
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.awaitOpen
import app.obsi.core.ui.pathColour
import app.obsi.core.ui.reduceMotion
import app.obsi.core.ui.sideScrub
import androidx.compose.foundation.layout.statusBarsPadding

/**
 * The path picker in its own sheet: the sheet comes up first, and the keyboard follows the moment it has landed,
 * never before it (core's PathPicker asks for the keyboard on a fixed timer, so the keyboard beat the sheet).
 * Everything it lists is already in memory.
 */
@Composable
fun PathPickerSheet(
    title: String,
    known: List<String>,
    recents: List<String>,
    rows: Map<String, PathRow>,
    onDismiss: () -> Unit,
    onPick: (path: String, minutesAgo: Int) -> Unit,
    today: Map<String, Int> = emptyMap(),
    running: String? = null,
    onColour: ((String) -> Unit)? = null,
) {
    // A full-screen page, not a sheet: a sheet slid up, then slid up again when the keyboard came. Here the
    // search box is at the top and never moves; the keyboard comes at once and only covers the list's end.
    val shown = remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }
    var leaving by remember { mutableStateOf(false) }
    fun close() { leaving = true; shown.targetState = false }
    LaunchedEffect(shown.isIdle, shown.currentState) { if (leaving && shown.isIdle && !shown.currentState) onDismiss() }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = ::close,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // The system's own dialog zoom and dim would play on top of ours: off, so there is one motion.
        val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        val lightPage = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        androidx.compose.runtime.SideEffect {
            // The page's own window: dark clock and icons on a light page, light on a dark one, as on Today.
            window?.let { w -> androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars = lightPage; androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightNavigationBars = lightPage }
            window?.setWindowAnimations(0)
            window?.setDimAmount(0f)
            @Suppress("DEPRECATION")
            window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        val ease = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
        androidx.compose.animation.AnimatedVisibility(
            shown,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(260, easing = ease)) { it / 16 },
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)),
        ) {
            androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                TimePathPicker(
                    known, recents, rows, { p, ago -> onPick(p, ago) },
                    modifier = Modifier.fillMaxSize().statusBarsPadding(),
                    title = title, today = today, running = running, onColour = onColour,
                    onBack = ::close, fill = true,
                )
            }
        }
    }
}

/**
 * Core's PathPicker (one search box, recents first, fuzzy per segment, "Start …" for a new path, "-15" for
 * minutes back), with two changes: the keyboard waits for [ready] (the sheet having opened) instead of a timer,
 * and "started minutes ago" opens under the held row instead of a floating menu.
 * [ready] null asks for the keyboard at once: right for a step inside a sheet that is already open.
 */
@Composable
fun TimePathPicker(
    known: List<String>,
    recents: List<String>,
    rows: Map<String, PathRow>,
    onPick: (path: String, minutesAgo: Int) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Start",
    today: Map<String, Int> = emptyMap(),
    running: String? = null,
    onBack: (() -> Unit)? = null,
    ready: (suspend () -> Unit)? = null,
    /** Held row: offers "Colour" beside the minutes back. Null where no colour sheet can open (a widget's picker). */
    onColour: ((String) -> Unit)? = null,
    /** On a full page: the list takes all the room left, instead of a sheet's fixed most. */
    fill: Boolean = false,
) {
    var query by remember { mutableStateOf("") }
    var held by remember { mutableStateOf<String?>(null) }
    val tracker = (androidx.compose.ui.platform.LocalContext.current.applicationContext as app.obsitime.ObsiTimeApp).tracker
    val lastDates = tracker.state.collectAsState().value.lastDate
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { ready?.invoke(); runCatching { focus.requestFocus() } }
    val parsed = PathQuery.parse(query)
    val list = remember(query, known, recents, rows) { PathQuery.rows(query, known, recents, rows) }
    val pick: (String, Int) -> Unit = { p, ago -> onPick(p, if (ago > 0) ago else parsed.minutesAgo) }
    val scheme = MaterialTheme.colorScheme

    Column(modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
        SheetHeader(title, subtitle = if (parsed.minutesAgo > 0) "Started ${parsed.minutesAgo} min ago" else null, onBack = onBack)
        // The same pill as every search box in the Obsi apps, with Go starting the top row.
        BasicTextField(
            value = query, onValueChange = { query = it; held = null }, singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { list.firstOrNull()?.let { pick(it.path, 0) } }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = 6.dp).height(48.dp)
                .clip(RoundedCornerShape(50)).background(scheme.surfaceContainerHigh).focusRequester(focus),
            decorationBox = { field ->
                Row(Modifier.fillMaxSize().padding(start = Space.l, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
                    Box(Modifier.weight(1f).padding(horizontal = Space.m), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("Search or type a new path", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                        field()
                    }
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }, Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, "Clear", Modifier.size(18.dp)) }
                }
            },
        )
        LazyColumn(if (fill) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().heightIn(max = 520.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = Space.l)) {
            val recentRows = if (query.isBlank()) list.filter { it.recent } else emptyList()
            val otherRows = if (query.isBlank()) list.filter { !it.recent } else list
            val key: (PickRow) -> String = { (if (it.isNew) "new:" else "p:") + it.path.lowercase() }
            if (recentRows.isNotEmpty()) item("recent-label") { GroupLabel("Recent", Modifier.padding(horizontal = Space.l, vertical = Space.xs)) }
            items(recentRows, key = key) { r -> PickLine(r, rows, today[TimePaths.keyOf(r.path)] ?: 0, r.path.equals(running, true), held == key(r), { held = if (held == key(r)) null else key(r) }, pick, onColour, lastDates[TimePaths.keyOf(r.path)]) }
            if (recentRows.isNotEmpty() && otherRows.isNotEmpty()) item("all-label") { GroupLabel("All", Modifier.padding(horizontal = Space.l, vertical = Space.xs)) }
            items(otherRows, key = key) { r -> PickLine(r, rows, today[TimePaths.keyOf(r.path)] ?: 0, r.path.equals(running, true), held == key(r), { held = if (held == key(r)) null else key(r) }, pick, onColour, lastDates[TimePaths.keyOf(r.path)]) }
            if (list.isEmpty()) item("empty") { Caption("Type a name to make your first path, like School/Math") }
        }
    }
}

@Composable
private fun PickLine(r: PickRow, rows: Map<String, PathRow>, todayMin: Int, running: Boolean, held: Boolean, onHold: () -> Unit, pick: (String, Int) -> Unit, onColour: ((String) -> Unit)?, lastDone: String? = null) {
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    // Drag a row to the right to say how long ago it started: 5 minutes a step, shown at the right as you go.
    // Let go to start it that far back; drag back to the left edge to start nothing.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val stepPx = with(density) { GestureMath.AGO_DP_PER_STEP.dp.toPx() }
    var ago by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var slide by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val still = reduceMotion()
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .graphicsLayer { translationX = if (still) 0f else slide }
                .sideScrub(
                    onMove = { dx ->
                        // The row leans a little after the finger, never far: the number at the right is what counts.
                        slide = (dx.coerceAtLeast(0f) / 4f).coerceAtMost(with(density) { 24.dp.toPx() })
                        val m = GestureMath.minutesAgo(dx, stepPx)
                        if (m != ago) { haptic.performHapticFeedback(if (ago == 0 || m == 0) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove); ago = m }
                    },
                    onEnd = { dx ->
                        val m = GestureMath.minutesAgo(dx, stepPx)
                        ago = 0; slide = 0f
                        if (m > 0) pick(r.path, m)
                    },
                    onCancel = { ago = 0; slide = 0f },
                )
                .combinedClickable(
                    onClick = { pick(r.path, 0) },
                    onLongClickLabel = if (onColour != null && !r.isNew) "Started a while ago, or colour" else "Started a while ago",
                    onLongClick = onHold,
                )
                .padding(horizontal = Space.l + Space.xs, vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (r.isNew) Icon(Icons.Rounded.Add, null, Modifier.size(18.dp), tint = scheme.primary)
            else PathDot(pathColour(r.path, rows), Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.width(Space.m))
            if (r.isNew) Text(
                "Start \"${r.path}\"", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                color = scheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            ) else PathText(r.path, Modifier.weight(1f))
            val side = when {
                ago > 0 -> "${ago}m ago"
                running -> "now"
                todayMin > 0 -> TimeDates.duration(todayMin) + " today"
                // Not today: how long since you last did it, a quiet hint at what has slipped.
                else -> lastDone?.let { sinceWords(it) }
            }
            if (side != null) Text(side, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = Tabular), color = if (ago > 0) scheme.primary else scheme.onSurfaceVariant)
        }
        // Held: "started minutes ago" opens out of the row, like a drawer.
        AnimatedVisibility(held, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = Space.l, end = Space.l, bottom = Space.s),
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                // Colour first, so it is never the one scrolled off the edge; short times so all fit on a phone.
                if (onColour != null && !r.isNew) RowAction("Colour", { onColour(r.path) })
                listOf(5, 10, 15, 30).forEach { m -> RowAction("${m}m ago", { pick(r.path, m) }) }
            }
        }
    }
}


/** "Yesterday", "3 days ago": how long since a path was last done. Null for today. */
fun sinceWords(date: String): String? {
    val days = app.obsi.core.time.TimeDates.daysBetween(date, todayYmd())
    return when {
        days <= 0 -> null
        days == 1 -> "yesterday"
        else -> "$days days ago"
    }
}
