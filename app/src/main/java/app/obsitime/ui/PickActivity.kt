package app.obsitime.ui

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.obsi.core.time.TimePaths
import app.obsitime.ObsiTimeApp
import app.obsitime.system.Shortcuts
import kotlinx.coroutines.launch

/**
 * The picker over whatever is on screen (or the lock screen): from the tile, the notification's Switch, a
 * nudge, a widget's Start…, the launcher, and the other Obsi apps (action app.obsitime.PICK). Pick a path and
 * it starts; the card closes and you are back where you were.
 */
class PickActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        val app = application as ObsiTimeApp
        // Fresh paths and recents, in case the desktop added some.
        app.tracker.refresh(recents = true)
        setContent {
            TimeTheme {
                val s by app.tracker.state.collectAsState()
                // The card rises from the bottom edge, where the tap came from (shade, widget, notification).
                val rise = remember { Animatable(80f) }
                LaunchedEffect(Unit) { rise.animateTo(0f, tween(220)) }
                Box(
                    Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { finish() },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth().graphicsLayer { translationY = rise.value * density }
                            .clickable(remember { MutableInteractionSource() }, null) {},
                    ) {
                        Box(Modifier.navigationBarsPadding().imePadding().padding(top = 8.dp)) {
                            TimePathPicker(
                                known = s.known,
                                // The plan first, then goals and habit (Suggest), then the rest of the recents.
                                recents = (s.next + s.recents).distinctBy { TimePaths.keyOf(it) },
                                rows = s.rows,
                                title = if (s.running != null) "Switch" else "Start",
                                today = s.today?.rolled.orEmpty(),
                                running = s.running?.shown,
                                ready = { kotlinx.coroutines.delay(220) },
                                onPick = { path, ago ->
                                    val p = TimePaths.cleanPath(path)
                                    app.tracker.scope.launch { app.tracker.startNow(p, java.time.LocalDateTime.now().minusMinutes(ago.toLong())) }
                                    Shortcuts.used(this@PickActivity, p)
                                    finish()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
