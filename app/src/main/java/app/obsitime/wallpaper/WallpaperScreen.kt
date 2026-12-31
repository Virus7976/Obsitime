package app.obsitime.wallpaper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.Section
import app.obsitime.ObsiTimeApp
import app.obsitime.data.PhoneSettings
import app.obsitime.data.WallLayout
import app.obsitime.ui.ChoiceRow
import app.obsitime.ui.DataPageTop
import app.obsitime.ui.SwitchRow
import app.obsitime.ui.TimeTheme
import kotlinx.coroutines.delay

/** The wallpaper's settings on their own: what the system's wallpaper picker opens (its settings button). */
class WallpaperSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { TimeTheme { WallpaperScreen(onBack = { finish() }) } }
    }
}

/**
 * Settings › Wallpaper: today as the phone's wallpaper. A live preview of the home and lock screens drawn by the
 * same code as the wallpaper, Set as wallpaper, and the few choices it has.
 */
@Composable
fun WallpaperScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    val track by app.tracker.state.collectAsState()
    fun set(f: (PhoneSettings) -> PhoneSettings) = app.phone.update(f)
    // Whether it is on the phone now, asked again each time the page comes back (after the system picker).
    var inUse by remember { mutableStateOf(WallSource.inUse(context)) }
    var minute by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            inUse = WallSource.inUse(context)
            // The preview's clock moves on the minute, like the wallpaper.
            while (true) { delay(60_000L - System.currentTimeMillis() % 60_000L); minute++ }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Wallpaper", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
            ) {
                for (locked in listOf(false, true)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Preview(phone, track, locked, minute)
                        Text(
                            if (locked) "Lock screen" else "Home screen",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
            // The state is on the button: it says In use once the wallpaper is set, and opens the picker again.
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
                PillButton(if (inUse) "In use · Change" else "Set as wallpaper", onClick = { WallSource.open(context) })
            }
            Section("Look") {
                ChoiceRow(
                    "Style", listOf(WallLayout.RING to "Ring", WallLayout.BAR to "Day bar", WallLayout.PLAIN to "Plain colour"), phone.wallStyle,
                    subtitle = when (phone.wallStyle) {
                        WallLayout.BAR -> "The day left to right, midnight to midnight"
                        WallLayout.PLAIN -> "Just the colour, and what runs if you like"
                        else -> "The whole day, noon at the top"
                    },
                ) { v -> set { it.copy(wallStyle = v) } }
                ChoiceRow("Background", WallLayout.BACKGROUNDS, phone.wallBg) { v -> set { it.copy(wallBg = v) } }
                ChoiceRow(
                    "Size", listOf(WallLayout.SMALL to "Small", WallLayout.MEDIUM to "Medium", WallLayout.LARGE to "Large"), phone.wallSize,
                    subtitle = "Smaller leaves more room for your icons",
                ) { v -> set { it.copy(wallSize = v) } }
                ChoiceRow(
                    "Position", listOf(WallLayout.TOP to "Top", WallLayout.MIDDLE to "Middle", WallLayout.BOTTOM to "Bottom"), phone.wallPos,
                    subtitle = "Always clear of the dock, and below the clock on the lock screen",
                ) { v -> set { it.copy(wallPos = v) } }
            }
            Section("Show", footer = "It redraws when something changes and once a minute while you can see it, so it costs almost no battery.") {
                SwitchRow("Running task", "Its name and how long it has run", phone.wallRunning) { on -> set { it.copy(wallRunning = on) } }
                SwitchRow("Plan", "Today's plan, faint under what you tracked", phone.wallPlan) { on -> set { it.copy(wallPlan = on) } }
                SwitchRow("Dim on the lock screen", "Half strength, no plan, no running task", phone.wallDimLock) { on -> set { it.copy(wallDimLock = on) } }
            }
        }
    }
}

/** A phone-shaped preview drawn by [WallRenderer], the same drawing as the wallpaper itself. */
@Composable
private fun Preview(p: PhoneSettings, s: app.obsitime.data.TrackState, locked: Boolean, minute: Int) {
    val context = LocalContext.current
    val renderer = remember { WallRenderer() }
    val shape = RoundedCornerShape(20.dp)
    val bg = WallSource.background(context, p)
    val show = WallLayout.show(p.wallPlan, p.wallRunning, p.wallDimLock, p.privateLock, locked)
    val model = remember(s, minute) { WallSource.model(s) }
    val colour = remember(s, bg) { WallSource.colourer(context, s, bg) }
    Canvas(
        Modifier.width(132.dp).aspectRatio(9f / 19.5f).clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .semantics { contentDescription = if (locked) "Lock screen preview" else "Home screen preview" },
    ) {
        drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width, size.height, model, show, p.wallStyle, bg, colour, p.wallSize, p.wallPos, locked) }
    }
}
