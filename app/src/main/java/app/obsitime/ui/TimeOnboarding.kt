package app.obsitime.ui

import android.Manifest
import android.animation.ValueAnimator
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.obsi.core.ui.Tabular
import app.obsi.core.share.SharedSettings
import app.obsi.core.share.SharedStyle
import app.obsi.core.time.Entry
import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimeDoc
import app.obsi.core.time.TimeLine
import app.obsi.core.time.TimeSettings
import app.obsi.core.ui.Caption
import app.obsi.core.ui.CapsLabel
import app.obsi.core.ui.ChoiceCards
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.LocalSpring
import app.obsi.core.ui.Onboarding
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.Radius
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.pageSlide
import app.obsi.core.ui.selectedFill
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.delay

/** Common paths shown as one-tap chips in Today until you have tracked something. */
val STARTERS = listOf("Work", "School", "Exercise", "Reading", "Eat", "Sleep", "Phone", "Chores", "Friends", "Commute", "Rest", "Hobby")

/**
 * The first run, four short pages, trust first: what it is (the real Start control, playing), your notes stay
 * yours (a live daily note with ObsiTime's block appearing inside it, and the promises the store keeps), the
 * vault (or skip: time stays on the phone), and old time from another app (optional). Done asks for
 * notifications in context, so Stop and Switch work from the notification. Skip anywhere and Today works at once.
 * ObsiTime's own, not core's shared walk-through: that one has seven pages and words for the reading and video apps.
 * [onDone] gets true when the person asked to import old time, so the Import screen opens next.
 */
@Composable
fun TimeOnboarding(onDone: (openImport: Boolean) -> Unit) {
    val ctx = LocalContext.current
    val obsi = ctx.applicationContext as ObsiTimeApp
    val scheme = MaterialTheme.colorScheme
    val settings by obsi.settings.state.collectAsState()
    val st by obsi.tracker.state.collectAsState()
    val link = rememberVaultLink()
    var page by remember { mutableIntStateOf(0) }
    var showWrites by remember { mutableStateOf(false) }
    var wantsImport by remember { mutableStateOf(false) }
    val last = 3
    LaunchedEffect(Unit) {
        // The look you already chose in another Obsi app, before the first page.
        runCatching { SharedSettings.pull(ctx, obsi.settings) }
        runCatching { SharedStyle.pull(ctx, obsi.settings) }
    }
    fun finish(openImport: Boolean) { obsi.settings.update { it.copy(onboarded = true) }; onDone(openImport) }
    // Notifications are asked for at the end, in context; the answer (either way) finishes.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish(wantsImport) }
    val needsAsk = Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    fun done(openImport: Boolean) {
        wantsImport = openImport
        if (needsAsk) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else finish(openImport)
    }
    BackHandler(enabled = page > 0) { page-- }
    val linkedName = Onboarding.folderName(settings).ifBlank { Onboarding.linkedVault(settings) }

    Column(Modifier.fillMaxSize().background(scheme.surface).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0..last).forEach { i ->
                    Box(
                        Modifier.animateContentSize(LocalSpring.current.spec()).size(width = if (i == page) 22.dp else 8.dp, height = 8.dp).clip(CircleShape)
                            .background(if (i <= page) scheme.onSurface else scheme.outlineVariant),
                    )
                }
            }
            if (page < last) RowAction("Skip", { finish(false) })
        }
        AnimatedContent(
            targetState = page, modifier = Modifier.weight(1f), label = "onboarding",
            // Pages slide the way you go: forward from the right, back from the left.
            transitionSpec = { pageSlide(targetState > initialState) },
        ) { p ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(Space.l),
            ) {
                Spacer(Modifier.height(12.dp))
                when (p) {
                    0 -> WhatPage()
                    1 -> YoursPage(st.shared, onSeeWrites = { showWrites = true })
                    2 -> VaultPage(linkedName, link, st.shared.storage) { m -> obsi.tracker.setShared("storage") { it.copy(storage = m) } }
                    else -> OldTimePage(onImport = { done(true) })
                }
                Spacer(Modifier.height(Space.l))
            }
        }
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            if (page == last && needsAsk) Caption("Next, Android asks about notifications, so Stop and Switch work from the notification.", Modifier.padding(bottom = Space.m))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (page > 0) PillButton("Back", { page-- }, Modifier.weight(1f), tone = PillTone.Quiet)
                else Spacer(Modifier.weight(1f))
                PillButton(if (page == last) "Done" else "Next", { if (page == last) done(false) else page++ }, Modifier.weight(1f))
            }
        }
    }
    if (showWrites) WhatItWritesSheet(st.shared, obsi.phone.value.device, onClose = { showWrites = false })
}

/** False when the phone's animations are off (Settings › Accessibility): the demos then hold still. */
private fun motionOn(): Boolean = ValueAnimator.areAnimatorsEnabled()

@Composable
private fun PageTitle(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
}

@Composable
private fun Lead(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ------------------------------------------------------------ 1. What it is

/**
 * The real Start control, playing the loop it is made for: tap Start, the timer runs, Stop, say how it went,
 * then the day reads back. Tapping it steps the loop by hand. The three numbered lines say the same, so the
 * motion carries no meaning on its own.
 */
@Composable
private fun WhatPage() {
    val scheme = MaterialTheme.colorScheme
    val spring = LocalSpring.current
    var step by remember { mutableIntStateOf(0) }
    var sec by remember { mutableIntStateOf(0) }
    val moving = remember { motionOn() }
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        while (true) {
            delay(if (step == 1) 2600L else 1800L)
            step = (step + 1) % 4
        }
    }
    LaunchedEffect(step) {
        sec = 0
        if (step == 1 && moving) while (true) { delay(1000L); sec++ }
    }
    PageTitle("Time, in one tap")
    Lead("ObsiTime keeps track of where your day goes, and keeps it in your Obsidian notes.")
    Box(Modifier.fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = step, label = "demo",
            transitionSpec = {
                (scaleIn(spring.spec(), initialScale = 0.85f) + fadeIn(spring.spec())) togetherWith
                    (scaleOut(spring.spec(), targetScale = 0.85f) + fadeOut(spring.spec()))
            },
        ) { s ->
            when (s) {
                // The same Start and running block as the time log, so the first screen after this looks familiar.
                0 -> HoldPill("Start", onClick = { step = 1 }, onHold = null, holdLabel = "", modifier = Modifier.width(220.dp))
                1 -> Column(Modifier.width(280.dp), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Text("School › Math", style = MaterialTheme.typography.titleMedium)
                    Text("42:%02d".format(sec % 60), style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = Tabular))
                    Text("Since 10:52", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                    Row(Modifier.padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        HoldPill("Stop", onClick = { step = 2 }, onHold = null, holdLabel = "", modifier = Modifier.weight(1f))
                        PillButton("Switch task", { step = 2 }, Modifier.weight(1f), tone = PillTone.Quiet)
                    }
                }
                2 -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    Text("How was it?", style = MaterialTheme.typography.titleMedium)
                    RatingRow(5, { step = 3 })
                }
                else -> GroupCard {
                    ListRow("School › Math", subtitle = "Good · Finished the worksheet", value = "42m", onClick = { step = 0 })
                    ListRow("Walk", subtitle = "OK", value = "25m", onClick = { step = 0 })
                }
            }
        }
    }
    val now = when (step) { 0, 1 -> 0; 2 -> 1; else -> 2 }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        listOf("One tap to start", "Stop, and say how it went", "Read your day back").forEachIndexed { i, t ->
            Text(
                "${i + 1}. $t", style = MaterialTheme.typography.bodyLarge,
                color = if (!moving || i == now) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}

// ------------------------------------------------------------ 2. Your notes stay yours

/**
 * A daily note as it looks in Obsidian: the person's words in normal ink, and ObsiTime's lines appearing one by
 * one inside a softly tinted block labelled "ObsiTime only writes here". Then the promises, each one kept by the
 * store (core TimeSafety: a write that would not keep every line that is not ObsiTime's is never made).
 */
@Composable
private fun YoursPage(s: TimeSettings, onSeeWrites: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val spring = LocalSpring.current
    val moving = remember { motionOn() }
    var shown by remember { mutableIntStateOf(if (moving) 0 else 2) }
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        delay(700L)
        while (shown < 2) { shown++; delay(900L) }
    }
    PageTitle("Your notes stay yours")
    GroupCard {
        Column(Modifier.padding(Space.l), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text("Saturday", style = MaterialTheme.typography.titleMedium)
            Text("Walked to the river with Sam. Finished the physics sheet before lunch.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(Space.s))
            if (s.storage == StorageMode.DailyNote) Text("# ${s.dailyHeading}", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.tile)).background(selectedFill()).padding(Space.m)
                    .animateContentSize(spring.spec()),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                CapsLabel("ObsiTime only writes here")
                listOf("07:05 – 09:03  School/Math  ★5", "09:03 – 09:25  Phone  ★1").forEachIndexed { i, t ->
                    AnimatedVisibility(i < shown, enter = fadeIn(spring.spec()) + expandVertically(spring.spec())) {
                        Text(t, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = scheme.onSurface)
                    }
                }
            }
            Spacer(Modifier.height(Space.s))
            Text("Call Grandma about Sunday.", style = MaterialTheme.typography.bodyMedium)
        }
    }
    GroupCard {
        ListRow("Writes only its own lines", subtitle = ownLinesLine(s), icon = Icons.Rounded.CheckCircle)
        ListRow("Never deletes or rewrites your text", subtitle = "Every save is checked first. A change that would touch your words is not made.", icon = Icons.Rounded.CheckCircle)
        ListRow("Imports show first, with Undo", subtitle = "You see it before it is written. A copy of each note stays on the phone.", icon = Icons.Rounded.CheckCircle)
    }
    RowAction("See exactly what it writes", onSeeWrites)
}

/** Where ObsiTime's lines go, said once for the storage mode chosen. */
private fun ownLinesLine(s: TimeSettings): String {
    val folder = s.folder.trimEnd('/')
    return when (s.storage) {
        StorageMode.DailyNote -> "One block in each day you track" + (if (s.totals) ", ${s.keyPrefix}totals at the top" else "") + ", and its own files in $folder."
        else -> "Its own files in $folder" + (if (s.totals) ", and ${s.keyPrefix}totals at the top of your daily notes." else ".")
    }
}

/** A real entry line, the block around it, and every file ObsiTime may write. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhatItWritesSheet(s: TimeSettings, deviceName: String, onClose: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scheme = MaterialTheme.colorScheme
    val device = TimeDoc.cleanDevice(deviceName)
    val hidden = !s.listEntries
    val sample = TimeLine.formatLine(Entry("t7k2m3", 7 * 60 + 5, 9 * 60 + 3, "School/Math", 5, "Finished the worksheet #focus"))
    val folder = s.folder.trimEnd('/')
    SmoothSheet(onDismissRequest = onClose, sheetState = sheet) {
        Column(
            Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter, vertical = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            SheetHeader("What it writes")
            CapsLabel("One entry")
            GroupCard {
                Column(Modifier.padding(Space.l), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    if (s.storage == StorageMode.DailyNote) Text("# ${s.dailyHeading}", style = mono, color = scheme.onSurfaceVariant)
                    Text(TimeDoc.openMarker(device, hidden), style = mono, color = scheme.onSurfaceVariant)
                    Text(sample, style = mono)
                    Text(TimeDoc.closeMarker(device, hidden), style = mono, color = scheme.onSurfaceVariant)
                }
            }
            Text(
                "Start and end, the path, how it went (★1 Bad, ★3 OK, ★5 Good), your note and an id. The lines between the markers are ObsiTime's. Everything else in the note is yours and is never changed.",
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
            )
            CapsLabel("Files")
            GroupCard {
                when (s.storage) {
                    StorageMode.DailyNote -> ListRow("Your daily notes", subtitle = "The block above, under # ${s.dailyHeading}, in each day you track")
                    StorageMode.Month -> ListRow("$folder/2026-12.md", subtitle = "One file a month with your entries")
                    StorageMode.Year -> ListRow("$folder/2026.md", subtitle = "One file a year with your entries")
                }
                if (s.totals) ListRow("Totals in your daily notes", subtitle = "Number keys at the top, like ${s.keyPrefix}total: 412. A key of yours with words in it is left alone.")
                ListRow("$folder/ObsiTime.md", subtitle = "Your paths, colours and settings")
                if (s.storage == StorageMode.DailyNote) ListRow("$folder/Waiting.md", subtitle = "Entries for a day whose note is not there yet. They move in once it is.")
                ListRow("$folder/Imported from <app>.md", subtitle = "Only when you import, one file per app")
            }
            Spacer(Modifier.height(Space.s))
            PillButton("Got it", onClose)
            Spacer(Modifier.height(Space.s))
        }
    }
}

// ------------------------------------------------------------ 3. The vault

@Composable
private fun VaultPage(linked: String, link: VaultLink, storage: StorageMode, onPick: (StorageMode) -> Unit) {
    val obsi = LocalContext.current.applicationContext as ObsiTimeApp
    val scheme = MaterialTheme.colorScheme
    var found by remember { mutableStateOf<Pair<String, Int>?>(null) }
    LaunchedEffect(linked) { found = if (linked.isBlank()) null else obsi.tracker.dailyNotesFound() }
    PageTitle("Your vault")
    if (linked.isNotBlank()) {
        GroupCard {
            ListRow("Saving to $linked", icon = Icons.Rounded.CheckCircle)
            ListRow(Icons.Rounded.Folder, "Pick a different folder") { link.launch(false) }
        }
        found?.let { (folder, n) ->
            Lead(
                if (n > 0) "Found your daily notes in ${folder.ifBlank { "your vault" }}. ObsiTime adds a small block to each day you track."
                else "No daily notes found yet. Pick where time goes.",
            )
        }
        ChoiceCards(
            choices = listOf(StorageMode.DailyNote.id, StorageMode.Month.id, StorageMode.Year.id),
            picked = storage.id,
            label = { when (it) { "daily-note" -> "In my daily notes"; "month" -> "A file a month"; else -> "A file a year" } },
            onPick = { id -> StorageMode.of(id)?.let(onPick) },
            subtitle = {
                when (it) {
                    "daily-note" -> "A small block in each day you track. By default a missing day's note is made from your template."
                    "month" -> "One file a month in Obsi/ObsiTime. No blocks in your daily notes."
                    else -> "One file a year in Obsi/ObsiTime. No blocks in your daily notes."
                }
            },
        )
        return
    }
    Lead("Pick your Obsidian vault folder. ObsiTime writes only there.")
    val other = link.other
    if (other != null) {
        PillButton("Use “${other.vault.ifBlank { "your vault" }}”, like ${other.app.title}", { link.launch(true) }, Modifier.fillMaxWidth())
        Text("Android opens the folder picker there. Tap Use this folder.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
    PillButton(
        if (other == null) "Pick your vault folder" else "Pick another folder",
        { link.launch(false) }, Modifier.fillMaxWidth(),
        tone = if (other == null) PillTone.Main else PillTone.Quiet,
    )
    Text("No vault? Skip. Time stays on this phone, and moves into your vault when you link one.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
}

// ------------------------------------------------------------ 4. Old time

@Composable
private fun OldTimePage(onImport: () -> Unit) {
    PageTitle("Bring your old time")
    Lead("Used WorkingHours, Toggl or a CSV? Import it into one separate file. Your daily notes are not touched.")
    Lead("You see the first entries and the total before anything is written, and Undo takes it all out again.")
    PillButton("Import old time", onImport, Modifier.fillMaxWidth(), tone = PillTone.Quiet)
    Text("Or skip it. Import any time from Settings › Export and import.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
