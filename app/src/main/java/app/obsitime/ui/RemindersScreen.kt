package app.obsitime.ui

import app.obsitime.data.BreakNudge
import app.obsitime.data.Details
import app.obsitime.data.AwakeDays
import app.obsi.core.ui.RowDivider
import app.obsi.core.time.TimeSettings
import app.obsitime.data.Hm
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
import app.obsitime.data.Buzz
import app.obsitime.data.LockScreen
import app.obsitime.data.SettingChoices
import app.obsitime.system.Buzzer
import app.obsitime.system.Alarms
import app.obsi.core.ai.Ai
import app.obsitime.system.RunAlarms
import app.obsitime.system.Notices
import app.obsitime.system.PlanBell
import app.obsitime.data.NotTracking
import app.obsitime.notify.shared.Wording
import app.obsitime.system.UsualNudge
import app.obsitime.system.WakeAlarm
import app.obsitime.data.UsualTimes
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.groupGap

/**
 * Notifications (design §5): when "How was it?" comes, how to rate, the gentle nudges, the evening check, the
 * lock screen, and a link to each of Android's own channel pages.
 */
@Composable
fun RemindersScreen(onBack: () -> Unit, openAi: () -> Unit = {}, openGoals: () -> Unit = {}, openAlarm: () -> Unit = {}, openScreens: () -> Unit = {}) {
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
    var goalOn by remember { mutableStateOf(RunAlarms.goalOn(ctx)) }
    // Coming back from the phone's Do Not Disturb access page: make the channels again so a new grant counts now.
    val dndOn = remember(tick) { DndPass.apply(ctx); DndPass.passes(ctx) }

    fun set(field: String, f: (app.obsi.core.time.TimeSettings) -> app.obsi.core.time.TimeSettings) = app.tracker.setShared(field, f)
    val notifyAsk = rememberNotifyAsk()

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Notifications", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            if (!allowed) Section("Off", footer = "Without notifications, ObsiTime cannot show what runs or ask how it went.") {
                ListRow("Allow notifications", onClick = { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) })
            }

            Section("After you stop", footer = "Bad, OK or Good right on the notification, then say or type what you did. It goes away by itself.") {
                ChoiceRow("Ask how it went", SettingChoices.ASK, s.ask) { v -> set("ask") { it.copy(ask = v) } }
                ChoiceRow("Rate with", SettingChoices.RATING, s.rating) { v -> set("rating") { it.copy(rating = v) } }
                // When to ask for an entry's note and tags. Shared with Hours (ask-details in the settings note).
                ChoiceRow(
                    "Ask for details", Details.Mode.entries.map { it.id to it.label }, st.askDetails.id,
                    subtitle = "A note and tags, right after Stop or in Review the day",
                ) { id -> app.tracker.setAskDetails(Details.Mode.of(id)) }
                ListRow("Add tags for me", subtitle = "Auto in AI service", value = if (ai.auto) "On" else "Off", onClick = openAi)
            }

            Section("While it runs", footer = "One quiet notification with Stop at the time you put the phone down, or when it usually ends. A path you track often asks once it runs longer than it ever does; others after the hours set here.") {
                SwitchRow("Left running", "Asks when a task runs longer than usual", leftOn) { on ->
                    RunAlarms.setOn(ctx, on, leftHours); leftOn = on; app.tracker.refresh()
                    if (on) notifyAsk.forReminder()
                }
                if (leftOn) ChoiceRow("New paths ask after", listOf(1, 2, 3, 4, 6, 8, 12).map { "$it" to "$it h" }, leftHours.toString()) { v ->
                    val h = v.toInt()
                    RunAlarms.setOn(ctx, true, h); leftHours = h; app.tracker.refresh()
                }
                // Goal notifications live with the goals, one place to change them.
                ListRow("Goal reached", subtitle = "In Settings › Goals", value = if (goalOn) "On" else "Off", onClick = openGoals)
                SwitchRow("When a block ends", "Says what is next on the plan while its task still runs", phone.planEnds) { on ->
                    app.phone.update { it.copy(planEnds = on) }; PlanBell.changed(app)
                }
            }

            Section("Reminders", footer = "When nothing runs: after the time set, then twice and four times that, then it stops. Never on a day off, outside your hours, at night after the evening notice or before your alarm, in Do Not Disturb or while a timer runs on any device. Not now on the notice waits an hour.") {
                ChoiceRow("Tracking", SettingChoices.MODE, s.mode,
                    subtitle = if (s.mode == "normal") "No nudges, no gaps" else null) { v -> set("mode") { it.copy(mode = v) } }
                if (s.mode == "every-minute") {
                    val mode = if (phone.nudges) NotTracking.clean(phone.notTracking) else NotTracking.OFF
                    ChoiceRow("When nothing is tracked", NotTracking.CHOICES, mode, subtitle = "Ramp ends with a soft alarm sound that grows") { v ->
                        app.phone.update { it.copy(nudges = v != NotTracking.OFF, notTracking = if (v == NotTracking.OFF) it.notTracking else v) }
                        if (v != NotTracking.OFF) notifyAsk.forReminder()
                    }
                    if (mode != NotTracking.OFF) ChoiceRow("First reminder after", NotTracking.AFTER.map { "$it" to "$it min" }, phone.notTrackingAfter.toString()) { v ->
                        app.phone.update { it.copy(notTrackingAfter = v.toInt()) }
                    }
                }
                TextRow("Awake hours", Hm.span(s.awake), Hm.span("06:30-22:30"), subtitle = "Reminders only in these hours") { v ->
                    SettingChoices.awakeOrNull(v)?.let { a -> set("awake") { it.copy(awake = a) } }
                }
                AwakeDaysRows(s) { days -> set("awakeDays") { it.copy(awakeDays = days) } }
                // core break-after: the running card says "2h without a break" after this long with no gap.
                ChoiceRow("Break reminders", BreakNudge.ROWS, if (s.breakAfter > 0) s.breakAfter.toString() else "off",
                    subtitle = "A line on the running card, with Break 10 min") { v ->
                    set("breakAfter") { it.copy(breakAfter = v.toIntOrNull() ?: 0) }
                    if (v != "off") notifyAsk.forReminder()
                }
                ListRow(
                    "Show during Do Not Disturb", subtitle = "Lets reminders and the evening notice through Do Not Disturb.",
                    value = if (dndOn) "On" else "Off", onClick = { DndPass.open(ctx) },
                )
            }

            // One notice in the evening carries all of it, so nothing piles up at night.
            Section("In the evening", footer = "One notice, once a day, with what matters: how the day went, time not tracked, goals still open and tomorrow's alarm with Skip. Nothing to say, no notice.") {
                ReviewDaySettingRows()
                SwitchRow("Time not tracked", "When over 15 min of the day is not tracked, with Fill in", phone.evening) { on ->
                    app.phone.update { it.copy(evening = on) }
                    Alarms.armDaily(app)
                    if (on) notifyAsk.forReminder()
                }
                ListRow("Goals still open", subtitle = "In Settings › Goals", value = if (phone.goalNudge) "On" else "Off", onClick = openGoals)
                ListRow("Tomorrow's alarm", subtitle = "In Settings › Alarm", value = if (phone.wakeOn && phone.wakeNotice) "On" else "Off", onClick = openAlarm)
            }

            // Usual times: what you start at about this time on this weekday, learned on the phone from your days.
            val today = st.today?.date ?: todayYmd()
            val slots = remember(today, st.today, phone.usualOff, st.rows) { runCatching { app.tracker.usualSlots(today) }.getOrDefault(emptyList()) }
            Section("Usual times", footer = "Learned from your own days, on this phone. A usual time is one you started at on most of the last few same weekdays.") {
                SwitchRow("Suggest the usual task", "\"Usually Reading now\" with Start, at the time you usually begin", phone.usual) { on ->
                    app.phone.update { it.copy(usual = on) }
                    if (!on) UsualNudge.disarm(app)
                    app.tracker.refresh()
                }
                if (phone.usual) {
                    slots.forEach { u ->
                        ListRow(
                            TimePaths.leafOf(u.path).ifEmpty { u.path }, subtitle = UsualTimes.why(u, today),
                            value = Hm.of(u.minute),
                            trailing = { RowAction("Stop", { app.phone.update { p -> p.copy(usualOff = p.usualOff + u.path) }; app.tracker.refresh() }) },
                        )
                    }
                    if (slots.isEmpty() && phone.usualOff.isEmpty()) ListRow("Nothing usual today yet", subtitle = "Comes after a few weeks of the same weekday")
                    phone.usualOff.forEach { p ->
                        ListRow(
                            TimePaths.leafOf(p).ifEmpty { p }, subtitle = "Not suggested",
                            trailing = { RowAction("Suggest again", { UsualNudge.turnOn(app, p) }) },
                        )
                    }
                }
            }

            Section("Lock screen and shade") {
                // The lock screen card lives with the wallpaper and the screen saver: one page for what shows outside the app.
                val lockStyle = LockScreen.styleOf(phone)
                ListRow(
                    "Lock screen", subtitle = "In Settings › Screens",
                    value = LockScreen.CHOICES.firstOrNull { it.first == lockStyle }?.second, onClick = openScreens,
                )
                SwitchRow("Tile starts the last path", "Off: the tile opens the picker", phone.tileStartsLast) { on -> app.phone.update { it.copy(tileStartsLast = on) } }
                if (Build.VERSION.SDK_INT >= 36) {
                    SwitchRow("Keep the timer open at the top", "Off: a quiet notification you open yourself", phone.liveUpdate) { on ->
                        app.phone.update { it.copy(liveUpdate = on) }; app.tracker.refresh()
                    }
                    val promoted = remember(tick) { TimeChannels.canPromote(ctx) }
                    if (phone.liveUpdate && !promoted) ListRow("Allow Live Updates", subtitle = "Android has them off for ObsiTime", onClick = { TimeChannels.openPromotion(ctx) })
                }
            }

            Section("Buzz", footer = "Start is one tap, switch is two, stop is one long buzz. It follows the phone's vibration settings, so silent mode quiets it.") {
                ChoiceRow(
                    "Buzz on task change", Buzz.CHOICES, Buzz.clean(phone.buzz),
                    subtitle = "From the app, the notification, the tile and widgets",
                ) { v ->
                    app.phone.update { it.copy(buzz = v) }
                    if (v != Buzz.OFF) Buzzer.play(ctx, Buzz.Event.START, v)
                }
            }

            Section("Wording", footer = "Varied picks fresh words each time from your real day: the task, the time left, what is next on the plan. Plain says it the same way every time.") {
                ChoiceRow("Wording", Wording.CHOICES, Wording.of(phone.wording).key) { v -> app.phone.update { it.copy(wording = v) } }
            }

            Section("Android's settings for each", footer = "Sound, vibration and importance per kind of notification. Holding any notice also lets you turn its kind off.") {
                ListRow("Running timer", onClick = { TimeChannels.openChannel(ctx, TimeChannels.RUNNING) })
                ListRow("How was it", onClick = { TimeChannels.openChannel(ctx, TimeChannels.REFLECT) })
                ListRow("Not tracking", subtitle = "When nothing runs for a while", onClick = { TimeChannels.openChannel(ctx, TimeChannels.NUDGE) })
                ListRow("Evening check", subtitle = "The one evening notice", onClick = { TimeChannels.openChannel(ctx, TimeChannels.EVENING) })
                ListRow("While a task runs", subtitle = "Still going, focus, goal reached", onClick = { Notices.ensure(ctx); TimeChannels.openChannel(ctx, RunAlarms.CHANNEL) })
                ListRow("Plan", subtitle = "Block starts and ends", onClick = { Notices.ensure(ctx); TimeChannels.openChannel(ctx, Notices.PLAN) })
                ListRow("Usual times", onClick = { Notices.ensure(ctx); TimeChannels.openChannel(ctx, Notices.USUAL) })
                if (phone.wakeOn) {
                    ListRow("Alarm ringing", onClick = { WakeAlarm.channels(ctx); TimeChannels.openChannel(ctx, WakeAlarm.CH_RING) })
                    ListRow("Alarm off or quiet", subtitle = "Alarms not allowed, away, already going, or it stopped by itself", onClick = { WakeAlarm.channels(ctx); TimeChannels.openChannel(ctx, WakeAlarm.CH_AWAY) })
                }
            }
        }
    }
}

/**
 * Awake hours › Different on some days: the row shows which days differ ("Fri, Sat"); a tap opens the seven days
 * out of the row itself, each "Same as usual" or its own hours (which may run past midnight, like 08:00-01:00).
 */
@Composable
private fun AwakeDaysRows(s: TimeSettings, onSet: (Map<java.time.DayOfWeek, String>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Column(Modifier.groupGap()) {
        ListRow("Different on some days", subtitle = "Like later on Fridays", value = AwakeDays.summary(s), onClick = { open = !open })
        androidx.compose.animation.AnimatedVisibility(
            open,
            enter = androidx.compose.animation.expandVertically(expandFrom = androidx.compose.ui.Alignment.Top) + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.shrinkVertically(shrinkTowards = androidx.compose.ui.Alignment.Top) + androidx.compose.animation.fadeOut(),
        ) {
            androidx.compose.foundation.layout.Column {
                RowDivider()
                AwakeDays.order(s.weekStart).forEach { day ->
                    val own = s.awakeDays[day].orEmpty()
                    // Blank saves "Same as usual"; a bad value is ignored, like the usual hours.
                    TextRow(AwakeDays.name(day), if (own.isEmpty()) "" else Hm.span(own), Hm.span(s.awake), shown = if (own.isEmpty()) "Same as usual" else Hm.span(own)) { v ->
                        if (v.isBlank()) onSet(AwakeDays.with(s.awakeDays, day, null))
                        else SettingChoices.awakeOrNull(v)?.let { a -> onSet(AwakeDays.with(s.awakeDays, day, a)) }
                    }
                }
            }
        }
    }
}
