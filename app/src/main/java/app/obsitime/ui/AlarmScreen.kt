package app.obsitime.ui

import app.obsitime.data.Hm
import app.obsitime.system.EveningCard
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import app.obsi.core.time.TimeDates
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.Section
import app.obsitime.ObsiTimeApp
import app.obsitime.data.PhoneSettings
import app.obsitime.data.SettingChoices
import app.obsitime.data.WAKE_SILENT
import app.obsitime.data.WakeHome
import app.obsitime.data.WakeMission
import app.obsitime.data.WakePlan
import app.obsitime.data.WakeVolume
import app.obsitime.system.WakeAlarm
import app.obsitime.system.WakeNet
import kotlinx.coroutines.launch
import java.time.LocalDate
import app.obsitime.data.WeekRules

/**
 * Settings › Alarm: wake up for the plan. Off until turned on; every permission it needs is asked for at the row that
 * needs it, in one sentence, and each missing one shows as a row with the fix.
 */
@Composable
fun AlarmScreen(onBack: () -> Unit, say: Say? = null) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    val scope = rememberCoroutineScope()
    fun set(f: (PhoneSettings) -> PhoneSettings) { app.phone.update(f); WakeAlarm.soon(app) }
    var tick by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val exact = remember(tick) { WakeAlarm.canExact(ctx) }
    // Back from Android's Alarms and reminders with it on: set the alarm now.
    androidx.compose.runtime.LaunchedEffect(exact) { if (exact && phone.wakeOn) WakeAlarm.soon(app) }
    // What keeps the ring screen from opening on its own; "Appear on top" gets round all of them.
    val overlay = remember(tick) { WakeAlarm.canOverlay(ctx) }
    val block = remember(tick) { WakeAlarm.ringScreenBlock(ctx)?.takeIf { !overlay } }
    val notify = remember(tick) { WakeAlarm.canNotify(ctx) }
    val net = remember(tick) { WakeNet.now(ctx) }
    var scanning by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val pickSound = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            else @Suppress("DEPRECATION") res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            app.phone.update { it.copy(wakeSound = uri?.toString() ?: WAKE_SILENT) }
        }
    }
    val soundName = remember(phone.wakeSound) {
        when (phone.wakeSound) {
            WAKE_SILENT -> "Buzz only"
            "" -> "Phone's alarm sound"
            else -> runCatching { RingtoneManager.getRingtone(ctx, Uri.parse(phone.wakeSound))?.getTitle(ctx) }.getOrNull() ?: "Picked sound"
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Alarm", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            Section("Alarm", footer = if (phone.wakeOn) null else "It rings before the first block on your plan, and stopping it can start that block.") {
                // Without exact alarms nothing can ring on time, so this comes first and the alarm waits for it.
                if (!exact && phone.wakeOn) ListRow(
                    "Allow alarms so it can ring on time", subtitle = "Opens Android's Alarms and reminders for ObsiTime",
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { WakeAlarm.openExactSettings(ctx) },
                )
                SwitchRow("Wake up for the plan", if (phone.wakeOn && !exact) "Off until you allow alarms" else "Rings before your first block each day", phone.wakeOn) { on ->
                    set { it.copy(wakeOn = on) }
                    if (on && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                if (phone.wakeOn) {
                    val n = phone.wakeNext
                    val today = LocalDate.now()
                    if (exact) ListRow(
                        n?.let { WakeAlarm.title(it) } ?: "No alarm set",
                        subtitle = n?.let { WakeAlarm.line(it, phone.wakeLead) } ?: "No plan in the next days, and no time for days with no plan",
                        onClick = { PlanNav.askPlan.value = n?.let { runCatching { java.time.temporal.ChronoUnit.DAYS.between(today, LocalDate.parse(it.date)).toInt() }.getOrNull() } ?: 1 },
                    )
                    if (!notify) ListRow("Allow notifications", subtitle = "The alarm can't show without them", titleColor = MaterialTheme.colorScheme.error, onClick = {
                        if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) else WakeAlarm.openNotificationSettings(ctx)
                    })
                    // After a fix, set it again so the one notice about it goes away.
                    var wasBlocked by remember { mutableStateOf(false) }
                    androidx.compose.runtime.LaunchedEffect(block) { if (block != null) wasBlocked = true else if (wasBlocked) { wasBlocked = false; WakeAlarm.soon(app) } }
                    when (block) {
                        WakeAlarm.RingBlock.FULL_SCREEN -> ListRow(
                            "Allow full screen", subtitle = "Now it rings with only a notice and the screen stays off",
                            titleColor = MaterialTheme.colorScheme.error, onClick = { WakeAlarm.openFullScreenSettings(ctx) },
                        )
                        WakeAlarm.RingBlock.CHANNEL -> ListRow(
                            "Turn up Alarm ringing notices", subtitle = "They're turned down, so it rings with only a notice",
                            titleColor = MaterialTheme.colorScheme.error, onClick = { WakeAlarm.openRingChannel(ctx) },
                        )
                        else -> Unit
                    }
                    // Would it be heard? Read again on each return to the screen, and after Turn it up.
                    val vol = remember(tick, phone.wakeSound, phone.wakeVolumeMin) { WakeAlarm.volumeProblem(ctx) }
                    when (vol) {
                        WakeVolume.Problem.SILENCE -> ListRow(
                            "Do Not Disturb silences the alarm", subtitle = "It's on Total silence. Tap to change it",
                            titleColor = MaterialTheme.colorScheme.error, onClick = { WakeAlarm.openDnd(ctx) },
                        )
                        WakeVolume.Problem.LOW -> ListRow(
                            "Alarm volume is low", subtitle = remember(tick) { WakeAlarm.volumeLine(ctx) },
                            titleColor = MaterialTheme.colorScheme.error, onClick = { WakeAlarm.turnUp(ctx, show = true); tick++ },
                        )
                        null -> Unit
                    }
                }
            }
            if (!phone.wakeOn) return@Column

            Section("When") {
                ChoiceRow(
                    "Before the first block", LEADS.map { "$it" to if (it == 0) "As it starts" else TimeDates.duration(it) }, phone.wakeLead.toString(),
                    subtitle = "How long you have to get going",
                ) { v -> set { it.copy(wakeLead = v.toInt()) } }
                DaysRow(phone.wakeDays.toSet(), WeekRules.current.weekStart) { d -> set { it.copy(wakeDays = d.sorted()) } }
                SwitchRow("Days with no plan", "Ring at a set time when nothing is planned", phone.wakeFallback) { on -> set { it.copy(wakeFallback = on) } }
                if (phone.wakeFallback) TextRow("Ring at", Hm.ofText(phone.wakeFallbackAt), Hm.of(7 * 60)) { v ->
                    SettingChoices.clockOrNull(v)?.let { t -> set { it.copy(wakeFallbackAt = t) } }
                }
                val skipped = phone.wakeSkip.takeIf { runCatching { !LocalDate.parse(it).isBefore(LocalDate.now()) }.getOrDefault(false) }
                if (skipped != null) ListRow("${WakePlan.dayWord(skipped, LocalDate.now())}'s alarm is skipped", trailing = {
                    TextButton(onClick = { scope.launch { WakeAlarm.unskip(app) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Undo") }
                }) else phone.wakeNext?.let { n ->
                    ListRow("Skip ${WakePlan.dayWord(n.date, LocalDate.now()).lowercase()}'s alarm", subtitle = "Just once; the next day rings as usual", onClick = {
                        scope.launch { WakeAlarm.skip(app, n.date) }
                    })
                }
            }

            Section("Ringing", footer = "It buzzes first, then the sound grows. A volume turned up for the ring is put back after.") {
                ListRow("Sound", value = soundName, onClick = {
                    val cur = phone.wakeSound.takeIf { it.isNotEmpty() && it != WAKE_SILENT }?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alarm sound")
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, if (phone.wakeSound == WAKE_SILENT) null else cur)
                    runCatching { pickSound.launch(i) }.onFailure { say?.show("No sound picker on this phone") }
                })
                SwitchRow("Vibrate", null, phone.wakeVibrate) { on -> set { it.copy(wakeVibrate = on) } }
                ChoiceRow(
                    "Lowest ring volume", WakeVolume.LIFTS.map { "$it" to if (it == 0) "Only if muted" else if (it == 100) "Full" else "$it%" },
                    WakeVolume.cleanLift(phone.wakeVolumeMin).toString(), subtitle = "Turns the alarm volume up to this for the ring",
                ) { v -> set { it.copy(wakeVolumeMin = v.toInt()) } }
                ChoiceRow("Gentle start", RAMPS.map { "$it" to if (it == 0) "Off" else seconds(it) }, phone.wakeRamp.toString(), subtitle = "How long the sound takes to reach full") { v ->
                    set { it.copy(wakeRamp = v.toInt()) }
                }
                ChoiceRow("Stops on its own after", LIMITS.map { "$it" to TimeDates.duration(it) }, phone.wakeLimit.toString(), subtitle = "Then a notice says it rang") { v ->
                    set { it.copy(wakeLimit = v.toInt()) }
                }
                ListRow(
                    "Open over other apps", value = if (overlay) "On" else "Off",
                    subtitle = "The alarm screen opens even while you use the phone", onClick = { WakeAlarm.openOverlaySettings(ctx) },
                )
                ListRow("Test the alarm", subtitle = "Rings now as it will, for a minute", onClick = { WakeAlarm.test(ctx) })
                ListRow("Test with the phone locked", subtitle = "Rings in 30 sec, so you can lock the phone first", onClick = {
                    if (WakeAlarm.testIn(ctx, 30)) say?.show("Test ring in 30 sec. Lock the phone now.") else say?.show("Allow alarms first")
                })
            }

            Section("To stop it", footer = "Lost the code? Hold the link on the alarm and type the number it shows. Emergency calls always work.") {
                ChoiceRow(
                    "To stop it", listOf(WakeMission.BUTTON to "A button", WakeMission.CODE to "Scan a code", WakeMission.NFC to "Tap an NFC tag"),
                    WakeMission.clean(phone.wakeMission), subtitle = "A code or tag far from bed gets you up",
                ) { v ->
                    // A different kind of mission needs its own code: the old one is cleared.
                    set { it.copy(wakeMission = v, wakeCode = if (v == it.wakeMission) it.wakeCode else "", wakeCodeKind = if (v == it.wakeMission) it.wakeCodeKind else "") }
                    if (v == WakeMission.CODE) scanning = true
                    if (v == WakeMission.NFC) tagging = true
                }
                when (WakeMission.clean(phone.wakeMission)) {
                    WakeMission.CODE -> ListRow(
                        if (phone.wakeCode.isEmpty()) "Save a code" else "Your ${phone.wakeCodeKind.ifEmpty { "code" }.lowercase()}",
                        subtitle = if (phone.wakeCode.isEmpty()) "Scan any QR code or barcode, like a sticker in the kitchen. Until then a button stops it." else "Saved. Tap to scan a different one",
                        titleColor = if (phone.wakeCode.isEmpty()) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified,
                        onClick = { scanning = true },
                    )
                    WakeMission.NFC -> ListRow(
                        if (phone.wakeCode.isEmpty()) "Save a tag" else "Your NFC tag",
                        subtitle = if (phone.wakeCode.isEmpty()) "Hold the phone to any NFC tag. Until then a button stops it." else "Saved. Tap to use a different one",
                        titleColor = if (phone.wakeCode.isEmpty()) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified,
                        onClick = { tagging = true },
                    )
                    else -> {}
                }
                SwitchRow("Allow snooze", "Off means the only way out is to stop it", phone.wakeSnooze) { on -> set { it.copy(wakeSnooze = on) } }
                if (phone.wakeSnooze) {
                    ChoiceRow("Snooze for", SNOOZES.map { "$it" to TimeDates.duration(it) }, phone.wakeSnoozeMin.toString()) { v -> set { it.copy(wakeSnoozeMin = v.toInt()) } }
                    ChoiceRow("Snoozes", listOf(1, 2, 3, 5).map { "$it" to "$it" }, phone.wakeSnoozeMax.toString(), subtitle = "How many times a morning") { v -> set { it.copy(wakeSnoozeMax = v.toInt()) } }
                }
                SwitchRow("Start the first block", "Stopping the alarm starts it on the time log", phone.wakeStartBlock) { on -> set { it.copy(wakeStartBlock = on) } }
            }

            Section("Stay quiet", footer = "Home is a Wi-Fi you mark, known by its router, so no location access is needed. Away means another Wi-Fi. No Wi-Fi is unsure, and when unsure, it rings.") {
                SwitchRow("When you're already going", "Something you started in the last ${WakePlan.QUIET_MINUTES} min is running", phone.wakeQuietIfTracking) { on -> set { it.copy(wakeQuietIfTracking = on) } }
                SwitchRow("Only ring at home", "Away, it stays quiet and tells you the evening before", phone.wakeHome) { on -> set { it.copy(wakeHome = on) } }
                if (phone.wakeHome) {
                    val id = (net as? WakeHome.Net.Wifi)?.id
                    val here = id != null && phone.wakeHomes.any { WakeHome.same(it, id) }
                    when {
                        id == null -> ListRow("Connect to your home Wi-Fi", subtitle = "Then mark it here as home", titleColor = if (phone.wakeHomes.isEmpty()) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified)
                        here -> ListRow("You're home now", subtitle = WakeHome.label(id))
                        else -> ListRow("Mark this Wi-Fi as home", subtitle = WakeHome.label(id), onClick = {
                            app.phone.update { it.copy(wakeHomes = (it.wakeHomes + id).distinct()) }
                            say?.show("Marked as home")
                        })
                    }
                    phone.wakeHomes.forEach { h ->
                        ListRow("Home", subtitle = WakeHome.label(h), trailing = {
                            IconButton(onClick = { app.phone.update { it.copy(wakeHomes = it.wakeHomes - h) } }) { Icon(Icons.Rounded.Close, "Forget this home Wi-Fi") }
                        })
                    }
                }
            }

            Section("Evening notice", footer = "Tomorrow's alarm is a line in the one evening notice, with Skip. Its time is in Settings › Notifications. The home check runs then too.") {
                SwitchRow("Say when it rings", "In the evening notice at ${EveningCard.clock(app)}, with Skip", phone.wakeNotice) { on -> set { it.copy(wakeNotice = on) } }
            }
        }
    }

    if (scanning) ScanDialog(onClose = { scanning = false }) { text, kind ->
        scanning = false
        app.phone.update { it.copy(wakeMission = WakeMission.CODE, wakeCode = WakeMission.hash(WakeMission.CODE, text), wakeCodeKind = kind) }
        say?.show("$kind saved. Scan it to stop the alarm.")
    }
    if (tagging) TagDialog(onClose = { tagging = false }) { hex ->
        tagging = false
        app.phone.update { it.copy(wakeMission = WakeMission.NFC, wakeCode = WakeMission.hash(WakeMission.NFC, hex), wakeCodeKind = "NFC tag") }
        say?.show("Tag saved. Tap it to stop the alarm.")
    }
}

private val LEADS = listOf(0, 5, 10, 15, 20, 30, 45, 60, 90, 120)
private val RAMPS = listOf(0, 30, 60, 120, 300)
private val LIMITS = listOf(10, 15, 30, 60)
private val SNOOZES = listOf(5, 9, 10, 15)

private fun seconds(s: Int) = if (s < 60) "$s sec" else TimeDates.duration(s / 60)

/** The weekdays as seven round toggles, in the week order set for the plan. */
@Composable
private fun DaysRow(days: Set<Int>, weekStart: Int, onChange: (Set<Int>) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("Days", style = MaterialTheme.typography.bodyLarge)
        Text(WakePlan.daysWords(days, weekStart), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            WakePlan.order(weekStart).forEach { d ->
                val on = d in days
                val name = WakePlan.short(d)
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .background(if (on) scheme.primary else scheme.surfaceContainerHighest)
                        .clickable(role = Role.Checkbox) { onChange(if (on) days - d else days + d) }
                        .semantics { contentDescription = name; selected = on },
                    contentAlignment = Alignment.Center,
                ) { Text(name.take(2), color = if (on) scheme.onPrimary else scheme.onSurface, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

/** Save a code: the camera opens, the first code read is saved (only its hash). */
@Composable
private fun ScanDialog(onClose: () -> Unit, onCode: (String, String) -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Scan the code you'll use", style = MaterialTheme.typography.headlineSmall)
            Text("Any QR code or barcode works. Put it where you have to get up to reach it.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CodeScanner(Modifier.fillMaxWidth().aspectRatio(1f), onCode = onCode)
            TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        }
    }
}

/** Save a tag: hold the phone to it. */
@Composable
private fun TagDialog(onClose: () -> Unit, onTag: (String) -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, androidx.compose.foundation.shape.RoundedCornerShape(28.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val state = NfcReader(onTag)
            Icon(Icons.Rounded.Nfc, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Hold your phone to the tag", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            NfcProblem(state)
            TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        }
    }
}
