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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.Section
import app.obsi.core.ui.SheetHeader
import app.obsitime.ObsiTimeApp
import app.obsitime.data.SettingChoices
import app.obsitime.system.Alarms

/**
 * Notifications (design §5): when "How was it?" comes, how to rate, the gentle nudges, the evening check, the
 * lock screen, and a link to each of Android's own channel pages.
 */
@Composable
fun RemindersScreen(onBack: () -> Unit) {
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

    fun set(field: String, f: (app.obsi.core.time.TimeSettings) -> app.obsi.core.time.TimeSettings) = app.tracker.setShared(field, f)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        SheetHeader("Notifications", onBack = onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            if (!allowed) Section("Off", footer = "Without notifications, ObsiTime cannot show what runs or ask how it went.") {
                ListRow("Allow notifications", onClick = { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) })
            }

            Section("After you stop", footer = "Bad, OK or Good right on the notification, then say or type what you did. It goes away by itself.") {
                ChoiceRow("Ask how it went", SettingChoices.ASK, s.ask) { v -> set("ask") { it.copy(ask = v) } }
                ChoiceRow("Rate with", SettingChoices.RATING, s.rating) { v -> set("rating") { it.copy(rating = v) } }
            }

            Section("Reminders", footer = "Nudges come after 20, 40 and 80 minutes with nothing running, then stop. Never on a day off, outside your hours, or in Do not disturb.") {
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
            }

            Section("Lock screen and shade") {
                SwitchRow("Hide paths on the lock screen", "Shows \"Tracking\" until you unlock", phone.privateLock) { on -> app.phone.update { it.copy(privateLock = on) }; app.tracker.refresh() }
                SwitchRow("Tile starts the last path", "Off: the tile opens the picker", phone.tileStartsLast) { on -> app.phone.update { it.copy(tileStartsLast = on) } }
                if (TimeChannels.canPromote(ctx) || Build.VERSION.SDK_INT >= 36) ListRow("Live Updates", subtitle = "Show the timer at the top of the screen", onClick = { TimeChannels.openPromotion(ctx) })
            }

            Section("Android's settings for each", footer = "Sound, vibration and importance per kind of notification.") {
                ListRow("What runs", onClick = { TimeChannels.openChannel(ctx, TimeChannels.RUNNING) })
                ListRow("How was it", onClick = { TimeChannels.openChannel(ctx, TimeChannels.REFLECT) })
                ListRow("Nudges", onClick = { TimeChannels.openChannel(ctx, TimeChannels.NUDGE) })
                ListRow("Evening check", onClick = { TimeChannels.openChannel(ctx, TimeChannels.EVENING) })
            }
        }
    }
}
