package app.obsitime.wallpaper

import app.obsitime.data.Hm
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import app.obsi.core.time.TimeDates
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.Caption
import app.obsitime.data.LockScreen
import app.obsitime.data.Saver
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import app.obsitime.data.WallPick
import kotlinx.coroutines.launch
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

/** Settings › Screens on its own: what the wallpaper picker's and the screen saver's settings buttons open. */
class WallpaperSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { TimeTheme { ScreensScreen(onBack = { finish() }) } }
    }
}

/**
 * Settings › Screens: everything the phone shows when you are not in the app, top to bottom. The lock screen card,
 * the wallpaper (a live preview drawn by the wallpaper's own code) and the screen saver, each with a clear way off.
 */
@Composable
fun ScreensScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    val track by app.tracker.state.collectAsState()
    fun set(f: (PhoneSettings) -> PhoneSettings) = app.phone.update(f)
    // Asked again each time the page comes back (after the system's pickers).
    var liveOn by remember { mutableStateOf(WallSource.inUse(context)) }
    var picOn by remember { mutableStateOf(WallPicture.inUse(context)) }
    val inUse = liveOn || picOn
    var picked by remember { mutableStateOf(SaverSystem.picked(context)) }
    var removed by remember { mutableStateOf(false) }
    // Sent to the system's live wallpaper picker; checked when the page comes back.
    var wentToPicker by rememberSaveable { mutableStateOf(false) }
    var offerPicture by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    var minute by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    fun applyPicture() {
        scope.launch {
            refused = !WallPicture.apply(context)
            picOn = WallPicture.inUse(context)
            if (picOn) { removed = false; offerPicture = false }
        }
    }
    // Something else setting the wallpaper while the page is open shows at once (only read here, never set again).
    DisposableEffect(Unit) {
        val changed = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                liveOn = WallSource.inUse(context); picOn = WallPicture.inUse(context)
            }
        }
        @Suppress("DEPRECATION")
        val f = android.content.IntentFilter(android.content.Intent.ACTION_WALLPAPER_CHANGED)
        val ok = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 33) context.registerReceiver(changed, f, android.content.Context.RECEIVER_EXPORTED)
            else context.registerReceiver(changed, f)
        }.isSuccess
        onDispose { if (ok) runCatching { context.unregisterReceiver(changed) } }
    }
    val allowed = remember { WallPicture.allowed(context) }
    var noPicker by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            liveOn = WallSource.inUse(context)
            picOn = WallPicture.inUse(context)
            if (wentToPicker) {
                wentToPicker = false
                val took = WallPick.liveTook(context.packageName, WallSource.livePackage(context)) || WallSource.inUse(context)
                offerPicture = WallPick.offerPicture(true, took)
                if (took) app.phone.update { it.copy(wallWanted = true) }
                // Samsung's lock screen shows only pictures: the lock screen takes one by itself.
                if (took && WallPicture.targets(app.phone.value).pictureLock) applyPicture()
            }
            if (liveOn || picOn) removed = false
            picked = SaverSystem.picked(context)
            // The previews' clocks move on the minute, like the wallpaper.
            while (true) { delay(60_000L - System.currentTimeMillis() % 60_000L); minute++ }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Screens", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            // ---------------------------------------------------------------- Lock screen
            AreaTitle("Lock screen")
            val lock = LockScreen.styleOf(phone)
            LockPreview(lock, track, minute)
            Section("While a task runs", footer = "Android uses this when your phone hides sensitive content on the lock screen.") {
                ChoiceRow("On the lock screen", LockScreen.CHOICES, lock, subtitle = LockScreen.hint(lock)) { v ->
                    set { LockScreen.apply(v, it) }; app.tracker.refresh()
                }
            }

            // ---------------------------------------------------------------- Wallpaper
            AreaTitle("Wallpaper")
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
            val targets = WallPicture.targets(phone)
            Section("Where") {
                ChoiceRow("Show on", WallPick.WHERE, WallPick.where(phone.wallWhere)) { v -> set { it.copy(wallWhere = v) } }
                ChoiceRow(
                    "Kind", WallPick.KINDS, WallPick.kind(phone.wallKind),
                    subtitle = when {
                        !targets.live -> "Works on every phone. Drawn again when a task changes."
                        targets.pictureLock && WallPicture.samsung() -> "Moves by itself. Samsung's lock screen gets a picture instead."
                        targets.pictureLock -> "Moves by itself on the home screen; the lock screen gets a picture"
                        else -> "Moves by itself. Some phones and launchers skip it: then use Picture."
                    },
                ) { v -> set { it.copy(wallKind = v) } }
            }
            // The state is on the button: it says In use once the wallpaper is set, and sets it again.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                PillButton(if (inUse) "In use · Change" else "Set as wallpaper", modifier = Modifier.weight(2f), enabled = allowed, onClick = {
                    noPicker = false
                    if (targets.live) {
                        wentToPicker = true
                        if (!WallSource.open(context)) { wentToPicker = false; noPicker = true }
                    } else applyPicture()
                })
                if (inUse) PillButton("Remove", modifier = Modifier.weight(1f), tone = PillTone.Quiet, onClick = {
                    if (picOn) WallPicture.remove(context)
                    if (liveOn) WallSource.remove(context)
                    app.phone.update { it.copy(wallWanted = false) }
                    liveOn = WallSource.inUse(context); picOn = WallPicture.inUse(context)
                    removed = true
                })
            }
            val replaced = WallPick.replaced(phone.wallWanted, liveOn, picOn)
            val hint = "Some launchers hide the wallpaper. Turn on Show wallpaper in your launcher's settings, and turn off its own daily or plain wallpaper."
            when {
                !allowed -> Caption("This phone doesn't allow apps to set the wallpaper.")
                noPicker -> {
                    Caption("This phone has no live wallpaper picker. Use a picture instead.")
                    UsePicture { set { it.copy(wallKind = WallPick.PICTURE) }; applyPicture() }
                }
                offerPicture && !liveOn -> {
                    Caption("The wallpaper didn't take. Use a picture instead.")
                    UsePicture { set { it.copy(wallKind = WallPick.PICTURE) }; applyPicture() }
                }
                replaced && !removed -> {
                    // Minimal launchers, themes and Samsung's lock screen set their own: said once here, never fought.
                    Caption("Something else changed your wallpaper. $hint")
                    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                        PillButton("Set it again", tone = PillTone.Quiet, onClick = {
                            if (targets.live) { wentToPicker = true; if (!WallSource.open(context)) { wentToPicker = false; noPicker = true } } else applyPicture()
                        })
                    }
                }
                refused -> Caption("Your phone did not take the picture.")
                inUse -> Caption(hint)
                removed -> Caption("Back to the phone's own wallpaper. Android does not keep the one before.")
            }
            // Samsung puts apps to sleep, and a sleeping live wallpaper goes blank.
            if (liveOn && WallPicture.samsung()) Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) {
                PillButton("Allow ObsiTime to run in the background", tone = PillTone.Quiet, onClick = { WallSource.openBattery(context) })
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
                SwitchRow("The one thing", "Under the ring here, on the screen saver and the alarm, until it is done", phone.screensOneThing) { on -> set { it.copy(screensOneThing = on) } }
            }

            // ---------------------------------------------------------------- Screen saver
            AreaTitle("Screen saver")
            Section(
                "While charging or docked",
                footer = "Dark and dim, and it moves a few pixels each minute so nothing burns in. A touch ends it.",
            ) {
                SwitchRow("On", "Android starts it while the phone charges or sits in a dock", phone.saverOn) { on -> set { it.copy(saverOn = on) } }
                if (phone.saverOn) {
                    ChoiceRow("Show", Saver.CHOICES, Saver.clean(phone.saverShow)) { v -> set { it.copy(saverShow = v) } }
                    ListRow("Preview", subtitle = "Full screen. Touch to close.", onClick = { SaverSystem.preview(context) })
                }
                ListRow(
                    "Open phone's screen saver settings",
                    subtitle = when {
                        !phone.saverOn -> "Pick another screen saver or none there"
                        picked == true -> "ObsiTime is picked there"
                        picked == false -> "Pick ObsiTime there to use it"
                        else -> "Pick ObsiTime there, and when it starts"
                    },
                    onClick = { SaverSystem.openSettings(context) },
                )
            }
        }
    }
}

/** The one button that switches to a picture and sets it. */
@Composable
private fun UsePicture(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        PillButton("Use a picture instead", tone = PillTone.Quiet, onClick = onClick)
    }
}

/** A heading for one of the page's three parts. */
@Composable
private fun AreaTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp).semantics { heading() },
    )
}

/**
 * The running card as the lock screen shows it for [style]: the task (or "Tracking") with its time, Stop and
 * Switch; the whole card adds its second line; Off shows the empty lock screen.
 */
@Composable
private fun LockPreview(style: String, s: app.obsitime.data.TrackState, minute: Int) {
    val scheme = MaterialTheme.colorScheme
    val name = s.running?.shown?.let { WallLayout.name(it) } ?: "Reading"
    val mins = remember(s.runningStartMs, minute) {
        if (s.running != null && s.runningStartMs > 0) ((System.currentTimeMillis() - s.runningStartMs).coerceAtLeast(0) / 60_000L).toInt() else 24
    }
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(shape)
            .background(scheme.surfaceContainerHigh).padding(16.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Lock screen preview: " + LockScreen.hint(style) },
    ) {
        if (style == LockScreen.OFF) {
            Text(
                "Nothing here while a task runs",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                textAlign = TextAlign.Center,
            )
            return@Box
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(scheme.surface).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(18.dp).clip(CircleShape).background(scheme.primary))
                Text(
                    "ObsiTime · " + WallLayout.elapsed(mins),
                    style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(
                LockScreen.title(style == LockScreen.TIME, name),
                style = MaterialTheme.typography.titleSmall, color = scheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
            )
            if (style == LockScreen.FULL) Text(
                "Since ${s.running?.start?.let { Hm.of(it) } ?: "09:30"}",
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text("Stop", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                Text("Switch", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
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
    // A picture says when the task started, as the real one does.
    val t = WallPicture.targets(p)
    val since = s.running?.takeIf { if (locked) t.pictureLock else t.pictureHome }?.let { "Since ${Hm.of(it.start)}" }
    Canvas(
        Modifier.width(132.dp).aspectRatio(9f / 19.5f).clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .semantics { contentDescription = if (locked) "Lock screen preview" else "Home screen preview" },
    ) {
        drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width, size.height, model, show, p.wallStyle, bg, colour, p.wallSize, p.wallPos, locked, runningText = since) }
    }
}
