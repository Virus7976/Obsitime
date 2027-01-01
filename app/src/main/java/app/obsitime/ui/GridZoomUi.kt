package app.obsitime.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.obsi.core.time.DayEntry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.Radius
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SheetOrigin
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.pathColour
import app.obsitime.data.GridZoom
import app.obsitime.data.Hm

/**
 * The Plan grid's zoom, as a calendar's day view does it: pinch (or double tap the hours) and the minute under your
 * fingers stays put. [zoom] scales the grid's height; the scroll that keeps the focal point still is applied at the
 * next layout ([zoomScroll]), once the scroll knows the grid's new height.
 */
@Stable
internal class ZoomState(initial: Float) {
    var zoom by mutableFloatStateOf(GridZoom.clamp(initial))
        private set

    /** The scroll to land on at the next layout. */
    var pending: Float? = null

    /** The grid's top inside the scrolled content, in pixels. */
    var gridTop = 0f

    /** Sets the zoom without moving the scroll (another screen changed it). */
    fun reset(z: Float) { zoom = GridZoom.clamp(z) }

    /** Zooms to [to], keeping the point [focalY] pixels down the viewport where it is. False when nothing changed. */
    fun zoomTo(to: Float, focalY: Float, scroll: ScrollState): Boolean {
        val next = GridZoom.clamp(to)
        val old = zoom
        if (next == old) return false
        pending = GridZoom.anchoredScroll(pending ?: scroll.value.toFloat(), focalY, gridTop, old, next)
        zoom = next
        return true
    }
}

/** Lands on [ZoomState.pending] after a zoom. Goes before `verticalScroll(scroll)` in the chain. */
internal fun Modifier.zoomScroll(z: ZoomState, scroll: ScrollState): Modifier = layout { m, c ->
    val p = m.measure(c)
    layout(p.width, p.height) {
        z.pending?.let { t -> z.pending = null; scroll.dispatchRawDelta(t - scroll.value) }
        p.place(0, 0)
    }
}

/**
 * Two fingers zoom the grid up and down, centred between them. One finger is left alone (scroll, hold to plan,
 * swipe between days), and so is a second finger while a block is being dragged ([busy]).
 */
internal fun Modifier.pinchZoom(z: ZoomState, scroll: ScrollState, busy: () -> Boolean, onEnd: (Float) -> Unit): Modifier = pointerInput(z, scroll) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var zooming = false
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val down = ev.changes.count { it.pressed }
            if (down == 0) break
            if (down >= 2 && (zooming || !busy())) {
                zooming = true
                val f = ev.calculateZoom()
                if (f.isFinite() && f > 0f && f != 1f) z.zoomTo(z.zoom * f, ev.calculateCentroid(useCurrent = true).y, scroll)
                ev.changes.forEach { it.consume() }
            } else if (zooming) {
                // The finger left after a pinch: it does not scroll or swipe the day away.
                ev.changes.forEach { it.consume() }
            }
        }
        if (zooming) onEnd(z.zoom)
    }
}

private fun leafOf(path: String) = TimePaths.leafOf(path).ifEmpty { path }

/** "Math, 09:02 to 09:06" for TalkBack. */
internal fun entrySaid(e: DayEntry): String = "${leafOf(e.shown)}, ${Hm.of(e.start)} to ${if (e.running) "now" else Hm.of(e.until)}"

/**
 * Short entries close together in the tracked lane, drawn as stacked slivers in their path colours, each at its
 * time. A tap opens the list of them ([DenseSheet]), growing from here. [slivers] are (entry, top, bottom) in Dp
 * from this box's top. [label] says "N entries" fits.
 */
@Composable
internal fun DenseBlock(
    entries: List<DayEntry>,
    slivers: List<Triple<DayEntry, Dp, Dp>>,
    rows: Map<String, PathRow>,
    label: Boolean,
    modifier: Modifier,
    onOpen: (List<DayEntry>, Rect?) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val said = "${entries.size} entries, ${Hm.of(entries.first().start)} to ${Hm.of(entries.last().until)}: " +
        entries.joinToString("; ") { entrySaid(it) }
    val behind = scheme.surfaceContainer
    val line = scheme.surface
    Box(
        modifier.clip(RoundedCornerShape(Radius.thumb))
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .clickable(onClickLabel = "Show them") { onOpen(entries, bounds) }
            .semantics { contentDescription = said },
    ) {
        val colours = slivers.map { (e, _, _) -> pathColour(e.shown, rows).copy(alpha = if (e.running) 0.6f else 0.45f).compositeOver(behind) }
        Canvas(Modifier.fillMaxSize()) {
            slivers.forEachIndexed { i, (_, t, b) ->
                val top = t.toPx()
                val h = (b - t).toPx()
                drawRect(colours[i], Offset(0f, top), Size(size.width, h))
                // A hairline between two slivers, so each switch shows.
                if (i > 0) drawRect(line.copy(alpha = 0.7f), Offset(0f, top), Size(size.width, minOf(1f, h / 3f)))
            }
        }
        if (label) Text(
            "${entries.size} entries", Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp), color = scheme.onSurface,
        )
    }
}

/** The entries of a [DenseBlock], one row each: a tap opens that entry on its note and tags. */
@Composable
internal fun DenseSheet(entries: List<DayEntry>, rows: Map<String, PathRow>, origin: SheetOrigin, onDismiss: () -> Unit, onOpen: (DayEntry) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    SmoothSheet(onDismissRequest = onDismiss, sheetState = sheet, origin = origin) {
        Column(
            Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            SheetHeader("${Hm.of(entries.first().start)} – ${Hm.of(entries.last().until)}", "${entries.size} entries")
            GroupCard {
                entries.forEach { e ->
                    val c = pathColour(e.shown, rows)
                    ListRow(
                        leafOf(e.shown),
                        subtitle = "${Hm.of(e.start)} – ${if (e.running) "now" else Hm.of(e.until)}",
                        value = TimeDates.duration(e.min),
                        onClick = { onOpen(e) },
                        trailing = { Box(Modifier.padding(start = Space.s).size(10.dp).clip(CircleShape).background(c)) },
                    )
                }
            }
        }
    }
}
