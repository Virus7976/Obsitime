package app.obsitime.ui

import android.provider.Settings
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.obsi.core.ui.SwipeAction
import app.obsi.core.ui.SwipeRules
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The phone's "Remove animations" (animator scale 0): moves then land at once instead of springing. The same
 * check as core's time peek.
 */
@Composable
fun stillMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
}

/**
 * Core's swipe row (same rules, same numbers: [SwipeRules]) for a row that sits on a card or a panel, so the
 * row keeps [background] while it slides instead of the page's colour. A tap and a hold still reach the row.
 * [inset] is how far the hint under the row stays in from its sides; [shape] is the hint's shape.
 * Screen readers get both actions in the row's actions menu.
 */
@Composable
fun CardSwipe(
    start: SwipeAction?,
    end: SwipeAction?,
    background: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    inset: Dp = 16.dp,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(26.dp),
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val still = stillMotion()
    var width by remember { mutableIntStateOf(1) }
    var pulled by remember { mutableFloatStateOf(0f) }
    var armed by remember { mutableIntStateOf(0) }
    val startNow by rememberUpdatedState(start)
    val endNow by rememberUpdatedState(end)
    val line = width * SwipeRules.LINE
    val shown = SwipeRules.resist(pulled, line)
    val state = rememberDraggableState { d ->
        val next = pulled + d
        pulled = when {
            next > 0 && startNow == null -> 0f
            next < 0 && endNow == null -> 0f
            else -> next.coerceIn(-width.toFloat(), width.toFloat())
        }
        val side = SwipeRules.side(pulled, line)
        if (side != armed) {
            if (side != 0) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            armed = side
        }
    }
    val live = enabled && (start != null || end != null)
    val actions = if (!live) emptyList() else listOfNotNull(start, end).distinctBy { it.label }.map { a -> CustomAccessibilityAction(a.label) { a.onAction(); true } }
    Box(modifier.onSizeChanged { width = it.width.coerceAtLeast(1) }.semantics { if (actions.isNotEmpty()) customActions = actions }) {
        if (shown != 0f) {
            val a = if (shown > 0) start else end
            if (a != null) {
                val ready = armed != 0
                Row(
                    Modifier.matchParentSize().padding(horizontal = inset, vertical = 6.dp).clip(shape)
                        .background(if (ready) scheme.primaryContainer else scheme.surfaceContainerHighest)
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = if (shown > 0) Arrangement.Start else Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (ready) scheme.onPrimaryContainer else scheme.onSurfaceVariant
                    // The icon grows to full size as you near the line, so you can see how far is enough.
                    val grow = (abs(shown) / line).coerceIn(0f, 1f)
                    Icon(a.icon, null, Modifier.graphicsLayer { scaleX = 0.6f + 0.4f * grow; scaleY = scaleX; alpha = 0.4f + 0.6f * grow }, tint = tint)
                    Spacer(Modifier.width(10.dp))
                    Text(a.label, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
        Box(
            Modifier.offset { IntOffset(shown.roundToInt(), 0) }
                .background(background)
                .draggable(
                    state = state,
                    orientation = Orientation.Horizontal,
                    enabled = live,
                    // Only how far counts, never how fast: a flick from a tap does nothing.
                    onDragStopped = {
                        val side = SwipeRules.side(pulled, line)
                        armed = 0
                        val from = pulled
                        if (still) pulled = 0f
                        else scope.launch { animate(from, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f)) { v, _ -> pulled = v } }
                        if (side > 0) startNow?.onAction?.invoke()
                        if (side < 0) endNow?.onAction?.invoke()
                    },
                ),
        ) { content() }
    }
}

/**
 * A sideways drag on a control that already taps (and maybe holds): the drag waits for a clear sideways move,
 * so a tap, a hold and the list's own scrolling keep working. [onMove] gets how far it has gone since the
 * finger went down, [onEnd] the same when the finger lifts; [onCancel] when the drag was taken away.
 */
@Composable
fun Modifier.sideScrub(
    enabled: Boolean = true,
    onStart: () -> Unit = {},
    onMove: (dx: Float) -> Unit,
    onEnd: (dx: Float) -> Unit,
    onCancel: () -> Unit = {},
): Modifier {
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onMove)
    val end by rememberUpdatedState(onEnd)
    val cancel by rememberUpdatedState(onCancel)
    if (!enabled) return this
    return this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var dx = 0f
            val first = awaitHorizontalTouchSlopOrCancellation(down.id) { c, over -> c.consume(); dx = over } ?: return@awaitEachGesture
            start()
            move(dx)
            var ok = false
            try {
                ok = horizontalDrag(first.id) { c -> dx += c.positionChange().x; c.consume(); move(dx) }
            } finally {
                if (ok) end(dx) else cancel()
            }
        }
    }
}

/**
 * Swipe a small card sideways to put it away, like a notification: it follows the finger and fades, and past a
 * third of its width it flies off and [onAway] runs; short of that it springs back. Screen readers get
 * [label] as an action. [onAway] must also have a plain button on the card.
 */
@Composable
fun Modifier.swipeAway(label: String, onAway: () -> Unit): Modifier {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val still = stillMotion()
    val away by rememberUpdatedState(onAway)
    var width by remember { mutableIntStateOf(1) }
    var dx by remember { mutableFloatStateOf(0f) }
    var armed by remember { mutableIntStateOf(0) }
    val state = rememberDraggableState { d ->
        dx += d
        val side = SwipeRules.side(dx, width * SwipeRules.LINE)
        if (side != armed) { if (side != 0) haptic.performHapticFeedback(HapticFeedbackType.LongPress); armed = side }
    }
    return this
        .onSizeChanged { width = it.width.coerceAtLeast(1) }
        .semantics { customActions = listOf(CustomAccessibilityAction(label) { away(); true }) }
        .graphicsLayer {
            translationX = dx
            alpha = (1f - abs(dx) / width).coerceIn(0f, 1f)
        }
        .draggable(
            state = state,
            orientation = Orientation.Horizontal,
            onDragStopped = {
                val side = SwipeRules.side(dx, width * SwipeRules.LINE)
                armed = 0
                val from = dx
                if (side == 0) {
                    if (still) dx = 0f
                    else scope.launch { animate(from, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f)) { v, _ -> dx = v } }
                } else if (still) {
                    away()
                } else scope.launch {
                    // It stays off to the side: the card leaves the screen with [onAway], so it never flashes back.
                    animate(from, side * width.toFloat(), animationSpec = tween(160)) { v, _ -> dx = v }
                    away()
                }
            },
        )
}
