package app.obsitime.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.obsi.core.time.Day
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.delay

/**
 * The days from..to from the tracker's memory, so a screen or sheet draws them in its first frame. When some are
 * not read yet (far back, or the very first start) it asks for them off the main thread and keeps showing what it
 * had, so nothing flashes empty. Null only before anything for this place was ever read.
 */
@Composable
fun rememberDays(from: String, to: String): List<Day>? {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val h by app.tracker.history.collectAsState()
    val got = remember(h.version, from, to) { app.tracker.cachedDays(from, to) }
    val last = remember { arrayOfNulls<List<Day>>(1) }
    if (got != null) last[0] = got
    LaunchedEffect(from, to, got == null) { if (got == null) app.tracker.warm(from, to) }
    return got ?: last[0]
}

/**
 * The wall clock as state, ticking on the period's edge while the screen is started. Hand it down as `{ tick.value }`
 * and read it only in the small part that shows a live number: then only that part redraws each second, not the
 * whole screen.
 */
@Composable
fun rememberTickState(periodMs: Long = 1000L): State<Long> {
    val owner = LocalLifecycleOwner.current
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(owner, periodMs) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now.longValue = System.currentTimeMillis()
                delay(periodMs - now.longValue % periodMs)
            }
        }
    }
    return now
}
