package app.obsitime.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.obsi.core.ui.PillTone
import app.obsi.core.time.TimeDates
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.ui.DrawerMenu
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.LocalSpring
import app.obsi.core.ui.MarginaliaTheme
import app.obsi.core.ui.MenuItem
import app.obsi.core.ui.MenuTile
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.Radius
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SheetPages
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.Wheel
import app.obsi.core.ui.selectedFill
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.delay

/** The app in core's theme (look, colours and motion from Settings › Look, shared with the other Obsi apps). */
@Composable
fun TimeTheme(content: @Composable () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.settings.state.collectAsState()
    MarginaliaTheme(s) {
        // Untinted text (the page titles) reads LocalContentColor, black until a Surface sets it: black on a dark look.
        // Core's theme does this too from the next core pin; kept here so it holds either way.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
            content = content,
        )
    }
}

/** A row with a switch. The whole row toggles it. */
@Composable
fun SwitchRow(title: String, subtitle: String? = null, on: Boolean, onChange: (Boolean) -> Unit) {
    ListRow(title = title, subtitle = subtitle, onClick = { onChange(!on) }, trailing = { Switch(checked = on, onCheckedChange = onChange) })
}

/** A 1–5 rating as one of the three faces (1–2 Bad, 3 OK, 4–5 Good). */
fun faceOf(r: Int): Int = when { r <= 2 -> TimeActions.BAD; r == 3 -> TimeActions.OK; else -> TimeActions.GOOD }

/** "Bad", "OK", "Good" for a rating. */
fun faceName(r: Int?): String? = r?.let { when (faceOf(it)) { TimeActions.BAD -> "Bad"; TimeActions.OK -> "OK"; else -> "Good" } }

// ------------------------------------------------------------ Tap and hold

/**
 * The Obsi way for one control to do two things: tap does the usual, hold opens its hold menu. A soft tick on
 * hold, and screen readers get the hold as a named action.
 */
@Composable
fun Modifier.holdable(onHold: (() -> Unit)?, holdLabel: String = "More", onClick: () -> Unit): Modifier {
    // combinedClickable ticks on a hold by itself: no second buzz here.
    return this
        .combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = androidx.compose.material3.ripple(),
            onLongClickLabel = if (onHold != null) holdLabel else null,
            onLongClick = onHold,
            onClick = onClick,
        )
}

/**
 * Core's PillButton (full width, 52dp, fully round) that also has a hold: tap does the usual, hold opens its hold
 * menu. Start and Stop on the time log. Main is inverse colours, like the main action of every Obsi sheet.
 */
@Composable
fun HoldPill(
    text: String,
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
    holdLabel: String,
    modifier: Modifier = Modifier,
    tone: PillTone = PillTone.Main,
    /** A small icon before the text, in the text's colour, for a state of the day (a day off). */
    lead: ImageVector? = null,
    /** A thin ring drawn along the pill's edge, filled this far (0..1), for a focus timer. Past 1 it is full in [ringOver]. */
    ring: Float? = null,
    ringOver: Boolean = false,
    stateText: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        PillTone.Main -> scheme.onSurface to scheme.surface
        PillTone.Quiet -> scheme.surfaceContainerHighest to scheme.onSurface
        PillTone.Danger -> scheme.error to scheme.onError
    }
    val ringColour = if (ringOver) scheme.tertiary else scheme.primary
    val fill by animateFloatAsState((ring ?: 0f).coerceIn(0f, 1f), label = "pillRing")
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp)
            .then(if (ring == null) Modifier else Modifier.drawWithContent {
                drawContent()
                pillRing(fill, ringColour, 3.dp.toPx())
            })
            .clip(CircleShape).background(bg)
            .holdable(onHold, holdLabel, onClick)
            .semantics(mergeDescendants = true) { role = Role.Button; if (stateText != null) stateDescription = stateText },
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.padding(horizontal = Space.xl, vertical = Space.m), verticalAlignment = Alignment.CenterVertically) {
            if (lead != null) Icon(lead, null, Modifier.padding(end = Space.s).size(20.dp), tint = fg)
            Text(
                text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = fg,
            )
        }
    }
}

/**
 * Draws [fill] of a pill's outline, starting at the top centre and going clockwise, inset by half the stroke so it
 * sits inside the pill's edge. Used for the focus ring on Stop.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.pillRing(fill: Float, colour: Color, stroke: Float) {
    if (fill <= 0f) return
    val inset = stroke / 2
    val w = size.width - stroke
    val h = size.height - stroke
    val r = h / 2
    val outline = androidx.compose.ui.graphics.Path().apply {
        // From the top centre, clockwise round the stadium.
        moveTo(inset + w / 2, inset)
        lineTo(inset + w - r, inset)
        arcTo(androidx.compose.ui.geometry.Rect(inset + w - 2 * r, inset, inset + w, inset + h), -90f, 180f, false)
        lineTo(inset + r, inset + h)
        arcTo(androidx.compose.ui.geometry.Rect(inset, inset, inset + 2 * r, inset + h), 90f, 180f, false)
        lineTo(inset + w / 2, inset)
    }
    val measure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(outline, false) }
    val part = androidx.compose.ui.graphics.Path()
    measure.getSegment(0f, measure.length * fill.coerceIn(0f, 1f), part, true)
    drawPath(part, colour, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
}

// ------------------------------------------------------------ The calm hold menu

/** A square at the top of a hold menu: an icon over a short name. [step] opens a deeper step instead of running. */
class HoldTile(val label: String, val icon: ImageVector, val on: Boolean = false, val step: String? = null, val run: () -> Unit = {})

/**
 * A row of a hold menu. [value] sits at the right; [danger] colours a row that removes something. [hold] is a deeper
 * step that holding the row opens ("Day off" held: until a date), named for TalkBack by [holdLabel].
 */
class HoldRow(
    val label: String,
    val icon: ImageVector,
    val value: String? = null,
    val danger: Boolean = false,
    val step: String? = null,
    val hold: String? = null,
    val holdLabel: String? = null,
    val run: () -> Unit = {},
)

/**
 * The hold menu every Obsi app uses: what it is about at the top, up to three tiles, up to four rows, and More
 * for the rest, all in one sheet. A tile or row with a step slides a deeper step in ([steps] draws it); any
 * other runs and closes the sheet. [extra] sits between the tiles and the rows (a rating row, tag chips).
 */
@Composable
fun HoldSheet(
    title: String,
    subtitle: String?,
    tiles: List<HoldTile>,
    rows: List<HoldRow>,
    onDismiss: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
    steps: @Composable (step: String, back: () -> Unit, close: () -> Unit) -> Unit = { _, _, _ -> },
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var step by remember { mutableStateOf<String?>(null) }
    val top = if (rows.size > 5) rows.take(4) else rows
    val more = rows.drop(top.size)
    fun go(s: String?, run: () -> Unit) { if (s != null) step = s else { run(); onDismiss() } }
    SmoothSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        SheetPages(step, onBack = { step = null }, depth = { if (it == null) 0 else if (it == MORE) 1 else 2 }) { page ->
            when (page) {
                null -> Column(
                    Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
                    verticalArrangement = Arrangement.spacedBy(Space.m),
                ) {
                    SheetHeader(title, subtitle)
                    if (tiles.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        tiles.take(3).forEach { t -> MenuTile(t.label, t.icon, t.on, modifier = Modifier.weight(1f)) { go(t.step, t.run) } }
                    }
                    extra?.invoke()
                    if (top.isNotEmpty()) GroupCard {
                        top.forEach { r -> HoldListRow(r, r.hold?.let { h -> { step = h } }) { go(r.step, r.run) } }
                        if (more.isNotEmpty()) ListRow("More", icon = Icons.Rounded.MoreHoriz, onClick = { step = MORE })
                    }
                }
                MORE -> Column(Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    SheetHeader("More", onBack = { step = null })
                    GroupCard { more.forEach { r -> HoldListRow(r, r.hold?.let { h -> { step = h } }) { go(r.step, r.run) } } }
                }
                else -> steps(page, { step = null }, onDismiss)
            }
        }
    }
}

private const val MORE = "__more"

@Composable
private fun HoldListRow(r: HoldRow, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    val tint = if (r.danger) MaterialTheme.colorScheme.error else Color.Unspecified
    if (onHold == null) ListRow(r.label, icon = r.icon, titleColor = tint, value = r.value, onClick = onClick)
    else Box(Modifier.holdable(onHold, r.holdLabel ?: "More", onClick)) { ListRow(r.label, icon = r.icon, titleColor = tint, value = r.value) }
}

// ------------------------------------------------------------ Rating

/**
 * Bad · OK · Good as three equal choices. The picked one has the Obsi pick look (accent tint, accent name);
 * tap it again to clear. 52dp tall, so a thumb finds it.
 */
@Composable
fun RatingRow(rating: Int?, onRate: (Int?) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        listOf("Bad" to TimeActions.BAD, "OK" to TimeActions.OK, "Good" to TimeActions.GOOD).forEach { (label, r) ->
            val picked = rating != null && faceOf(rating) == r
            Box(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(Radius.tile))
                    .background(if (picked) selectedFill() else scheme.surfaceContainerHigh)
                    .holdable(null) { onRate(if (picked) null else r) }
                    .semantics(mergeDescendants = true) { contentDescription = if (picked) "$label, picked" else label; role = Role.RadioButton },
                contentAlignment = Alignment.Center,
            ) { Text(label, style = MaterialTheme.typography.titleMedium, color = if (picked) scheme.primary else scheme.onSurface) }
        }
    }
}

// ------------------------------------------------------------ Live time

/**
 * The wall clock in milliseconds, ticking on the period's edge, and only while the screen is started: nothing
 * runs with the screen off or the app in the background.
 */
@Composable
fun rememberTick(periodMs: Long = 1000L): Long {
    val owner = LocalLifecycleOwner.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(owner, periodMs) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(periodMs - now % periodMs)
            }
        }
    }
    return now
}

/**
 * Text whose characters roll when they change, like a mechanical counter: a digit going up slides in from below.
 * Each character animates on its own, so 12:59 → 13:00 rolls only what changed.
 */
@Composable
fun RollingText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = text }) {
        text.forEachIndexed { i, c ->
            androidx.compose.runtime.key(text.length - i) {
                AnimatedContent(
                    c,
                    transitionSpec = {
                        val up = targetState > initialState
                        (slideInVertically { h -> if (up) h else -h } + fadeIn()) togetherWith (slideOutVertically { h -> if (up) -h else h } + fadeOut())
                    },
                    label = "roll",
                ) { ch -> Text(ch.toString(), style = style, color = color) }
            }
        }
    }
}

/** "31 sec", "12m", "1h 17m": a live duration, read like the reference's time log. */
fun liveDuration(ms: Long): String {
    val s = maxOf(0L, ms / 1000)
    if (s < 60) return "$s sec"
    return TimeDates.duration((s / 60).toInt())
}

// ------------------------------------------------------------ Times of day

/**
 * A step that asks for a time of day with core wheels: hours and minutes, plus an AM/PM wheel when the phone uses
 * 12-hour time ([app.obsitime.data.Hm.h24]). [nextDay] non-null shows a "Next day" switch for an end after midnight;
 * [onSave] gets the minute of the day (always 24-hour) and whether it is the next day.
 */
@Composable
fun ClockStep(
    title: String,
    minute: Int,
    onBack: (() -> Unit)?,
    saveLabel: String = "Save",
    nextDay: Boolean? = null,
    caption: String? = null,
    onSave: (minute: Int, nextDay: Boolean) -> Unit,
) {
    var h by remember { mutableIntStateOf(Math.floorMod(minute, TimeDates.DAY) / 60) }
    var m by remember { mutableIntStateOf(Math.floorMod(minute, 60)) }
    var plus by remember { mutableStateOf(nextDay == true) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SheetHeader(title, subtitle = caption, onBack = onBack)
        Row(Modifier.fillMaxWidth().height(184.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            if (app.obsitime.data.Hm.h24) {
                Wheel(24, h, { h = it }, Modifier.weight(1f).wheelKeys(24, h, "Hour") { h = it })
                Text(":", style = MaterialTheme.typography.headlineMedium)
                Wheel(60, m, { m = it }, Modifier.weight(1f).wheelKeys(60, m, "Minute") { m = it })
            } else {
                // 12-hour phone: 12, 1 … 11 and AM/PM; the value kept is still 0–23.
                val (am, pm) = remember { app.obsitime.data.Hm.amPm() }
                val half = h / 12
                Wheel(12, h % 12, { h = it + (h / 12) * 12 }, Modifier.weight(1f).wheelKeys(12, h % 12, "Hour") { h = it + (h / 12) * 12 }) { if (it == 0) "12" else "$it" }
                Text(":", style = MaterialTheme.typography.headlineMedium)
                Wheel(60, m, { m = it }, Modifier.weight(1f).wheelKeys(60, m, "Minute") { m = it })
                Wheel(2, half, { h = h % 12 + it * 12 }, Modifier.weight(1f).wheelKeys(2, half, "AM or PM") { h = h % 12 + it * 12 }) { if (it == 0) am else pm }
            }
        }
        if (nextDay != null) GroupCard { SwitchRow("Next day", subtitle = "Ends after midnight", on = plus) { plus = it } }
        PillButton(saveLabel, { onSave(h * 60 + m, plus) })
    }
}

/**
 * A wheel the keyboard can turn: Tab reaches it (a ring shows it has the keys), Up and Down turn it by one,
 * Page Up and Page Down by ten. Core's wheel is only for fingers.
 */
@Composable
private fun Modifier.wheelKeys(count: Int, value: Int, name: String, onValue: (Int) -> Unit): Modifier {
    var focused by remember { mutableStateOf(false) }
    val ring = MaterialTheme.colorScheme.primary
    return this
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            val by = when (e.key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; Key.PageUp -> -10; Key.PageDown -> 10; else -> 0 }
            if (by == 0) return@onKeyEvent false
            onValue(Math.floorMod(value + by, count))
            true
        }
        .focusable()
        .semantics { contentDescription = "$name ${value.toString().padStart(2, '0')}" }
        .then(if (focused) Modifier.border(2.dp, ring, RoundedCornerShape(Radius.tile)) else Modifier)
}

// ------------------------------------------------------------ Menus and bars

/** A small "more" menu for the top of a screen: core's drawer menu, unrolling from its button. */
@Composable
fun MoreMenu(items: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.MoreVert, "More") }
        DrawerMenu(open, { open = false }) { items.forEach { (label, act) -> MenuItem(text = { Text(label) }, onClick = { open = false; act() }) } }
    }
}

/** A thin bar that fills to [fraction] in [colour], for a share of time. Grows with the user's spring. */
@Composable
fun ShareBar(fraction: Float, colour: Color, modifier: Modifier = Modifier) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), LocalSpring.current.spec(), label = "share")
    Box(modifier.height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Box(Modifier.fillMaxWidth(f).height(6.dp).clip(CircleShape).background(colour))
    }
}
