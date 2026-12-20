package app.obsitime.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.ui.ListRow
import app.obsitime.system.DndPass
import app.obsi.core.ui.Section
import app.obsi.core.ui.SheetHeader
import app.obsitime.ObsiTimeApp
import app.obsitime.data.SettingChoices
import app.obsitime.system.Alarms
import app.obsi.core.ai.Ai
import app.obsitime.system.RunAlarms

/**
 * Notifications (design §5): when "How was it?" comes, how to rate, the gentle nudges, the evening check, the
 * lock screen, and a link to each of Android's own channel pages.
 */
@Composable
fun RemindersScreen(onBack: () -> Unit, openAi: () -> Unit = {}) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val st by app.tracker.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    val s = st.shared
    // Re-reads permission and channel states when you come back from Android's pages.
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose {} }
    val allowed = remember(tick) { Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++; app.tracker.refresh() }
    // Tags from your note are Auto's job now (Settings › AI service, shared by every Obsi app): this row opens it.
    val ai by remember { Ai.store(ctx) }.state.collectAsState()
    // These live in the phone's own preferences, not in the shared settings, so the screen keeps its own copy.
    var leftOn by remember { mutableStateOf(RunAlarms.isOn(ctx)) }
    var leftHours by remember { mutableIntStateOf(RunAlarms.hours(ctx)) }
    // Coming back from the phone's Do Not Disturb access page: make the channels again so a new grant counts now.
    val dndOn = remember(tick) { DndPass.apply(ctx); DndPass.passes(ctx) }
    val leftChannel = remember(tick) {
        ctx.getSystemService(android.app.NotificationManager::class.java)?.getNotificationChannel("left-running") != null
    }

    fun set(field: String, f: (app.obsi.core.time.TimeSettings) -> app.obsi.core.time.TimeSettings) = app.tracker.setShared(field, f)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Notifications", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            if (!allowed) Section("Off", footer = "Without notifications, ObsiTime cannot show what runs or ask how it went.") {
                ListRow("Allow notifications", onClick = { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) })
            }

            Section("After you stop", footer = "Bad, OK or Good right on the notification, then say or type what you did. It goes away by itself.") {
                ChoiceRow("Ask how it went", SettingChoices.ASK, s.ask) { v -> set("ask") { it.copy(ask = v) } }
                ChoiceRow("Rate with", SettingChoices.RATING, s.rating) { v -> set("rating") { it.copy(rating = v) } }
                ListRow("Add tags for me", subtitle = "Auto in AI service", value = if (ai.auto) "On" else "Off", onClick = openAi)
            }

            Section("While it runs", footer = "One quiet notification with Stop at the time you put the phone down, or Keep. Always overnight too.") {
                SwitchRow("Left running", "Asks if it still runs after $leftHours h", leftOn) { on ->
                    RunAlarms.setOn(ctx, on, leftHours); leftOn = on; app.tracker.refresh()
                }
                if (leftOn) ChoiceRow("Ask after", listOf(1, 2, 3, 4, 6, 8, 12).map { "$it" to "$it h" }, leftHours.toString()) { v ->
                    val h = v.toInt()
                    RunAlarms.setOn(ctx, true, h); leftHours = h; app.tracker.refresh()
                }
            }

            Section("Reminders", footer = "Nudges come after 20, 40 and 80 minutes with nothing running, then stop. Never on a day off or outside your hours.") {
                ChoiceRow("Tracking", SettingChoices.MODE, s.mode,
                    subtitle = if (s.mode == "normal") "No nudges, no gaps" else null) { v -> set("mode") { it.copy(mode = v) } }
                if (s.mode == "every-minute") SwitchRow("Nudge me when nothing runs", null, phone.nudges) { on -> app.phone.update { it.copy(nudges = on) } }
                TextRow("Awake hours", s.awake, "06:30-22:30", subtitle = "Reminders only in these hours") { v ->
                    SettingChoices.awakeOrNull(v)?.let { a -> set("awake") { it.copy(awake = a) } }
                }
                SwitchRow("Evening check", "Once a day, only if over 15 min is not tracked", phone.evening) { on ->
                    app.phone.update { it.copy(evening = on) }
                    Alarms.armDaily(app)
                }
                if (phone.evening) TextRow("Evening check at", phone.eveningAt, "21:00") { v ->
                    SettingChoices.clockOrNull(v)?.let { t -> app.phone.update { it.copy(eveningAt = t) }; Alarms.armDaily(app) }
                }
                ListRow(
                    "Show during Do Not Disturb", subtitle = "Lets reminders and the evening check through Do Not Disturb.",
                    value = if (dndOn) "On" else "Off", onClick = { DndPass.open(ctx) },
                )
            }

            Section("Lock screen and shade") {
                SwitchRow("Hide paths on the lock screen", "Shows \"Tracking\" until you unlock", phone.privateLock) { on -> app.phone.update { it.copy(privateLock = on) }; app.tracker.refresh() }
                SwitchRow("Tile starts the last path", "Off: the tile opens the picker", phone.tileStartsLast) { on -> app.phone.update { it.copy(tileStartsLast = on) } }
                if (Build.VERSION.SDK_INT >= 36) {
                    SwitchRow("Keep the timer open at the top", "Off: a quiet notification you open yourself", phone.liveUpdate) { on ->
                        app.phone.update { it.copy(liveUpdate = on) }; app.tracker.refresh()
                    }
                    val promoted = remember(tick) { TimeChannels.canPromote(ctx) }
                    if (phone.liveUpdate && !promoted) ListRow("Allow Live Updates", subtitle = "Android has them off for ObsiTime", onClick = { TimeChannels.openPromotion(ctx) })
                }
            }

            Section("Android's settings for each", footer = "Sound, vibration and importance per kind of notification.") {
                ListRow("Running timer", onClick = { TimeChannels.openChannel(ctx, TimeChannels.RUNNING) })
                ListRow("How was it", onClick = { TimeChannels.openChannel(ctx, TimeChannels.REFLECT) })
                ListRow("Not tracking", subtitle = "The nudges", onClick = { TimeChannels.openChannel(ctx, TimeChannels.NUDGE) })
                ListRow("Evening check", onClick = { TimeChannels.openChannel(ctx, TimeChannels.EVENING) })
                // Android makes this one when it first rings, so the row comes once there is a page to open.
                if (leftChannel) ListRow("Left running and focus", onClick = { TimeChannels.openChannel(ctx, "left-running") })
            }
        }
    }
}
