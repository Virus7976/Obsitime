package app.obsitime.ui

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.TimeDates
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.Section
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Buzz
import app.obsitime.data.PhoneSettings
import app.obsitime.system.Buzzer
import app.obsitime.system.DndPass
import app.obsitime.system.PlanBell
import app.obsitime.data.PlanGrid

/**
 * Settings › Plan: how the Plan page looks and how far ahead it goes. Kept on this phone only; the plan itself is in
 * the daily notes, as Hours keeps it.
 */
@Composable
fun PlanSettingsScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    fun set(f: (PhoneSettings) -> PhoneSettings) = app.phone.update(f)
    fun hour(h: Int) = if (h >= 24) "Midnight" else TimeDates.hhmm(h * 60)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Plan", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            Section("Plan page", footer = "Swipe sideways on the plan to go a day back or on.") {
                ChoiceRow(
                    "Opens in", listOf(PlanGrid.DAY_VIEW to "Day", PlanGrid.THREE_DAYS to "3 days", PlanGrid.WEEK to "Week"), phone.planView,
                    subtitle = "You can switch on the page too",
                ) { v -> set { it.copy(planView = v) } }
                ChoiceRow(
                    "Plan ahead", listOf("0" to "Any day", "1" to "Tomorrow", "3" to "3 days", "7" to "1 week", "14" to "2 weeks", "30" to "30 days"),
                    phone.planAhead.toString(), subtitle = "How far ahead you can plan",
                ) { v -> set { it.copy(planAhead = v.toInt()) } }
                ChoiceRow("Week starts on", listOf("mon" to "Monday", "sun" to "Sunday"), if (phone.planWeekMonday) "mon" else "sun") { v ->
                    set { it.copy(planWeekMonday = v == "mon") }
                }
            }
            Section("Grid", footer = "The grid still stretches to show a block outside these hours.") {
                ChoiceRow("Day starts at", (0..12).map { "$it" to hour(it) }, phone.planDayStart.toString()) { v -> set { it.copy(planDayStart = v.toInt()) } }
                ChoiceRow("Day ends at", (16..24).map { "$it" to hour(it) }, phone.planDayEnd.toString()) { v -> set { it.copy(planDayEnd = v.toInt()) } }
                ChoiceRow(
                    "Slot size", PlanGrid.SLOTS.map { "$it" to TimeDates.duration(it) }, phone.planSlot.toString(),
                    subtitle = "Taps and drags snap to it",
                ) { v -> set { it.copy(planSlot = v.toInt()) } }
                ChoiceRow(
                    "New block length", PlanGrid.LENGTHS.map { "$it" to TimeDates.duration(it) }, phone.planLength.toString(),
                    subtitle = "When you tap instead of drag",
                ) { v -> set { it.copy(planLength = v.toInt()) } }
                SwitchRow("Tracked time on blocks", "A thin bar shows how much you tracked", phone.planTracked) { on -> set { it.copy(planTracked = on) } }
                SwitchRow("Now line", "A line at the time it is now", phone.planNowLine) { on -> set { it.copy(planNowLine = on) } }
            }
            Section("At block times", footer = "Do Not Disturb needs the phone's Do Not Disturb access, which you give once. One you turn on yourself is never turned off.") {
                val ctx = LocalContext.current
                var tick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
                androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
                val access = androidx.compose.runtime.remember(tick) { DndPass.hasAccess(ctx) }
                SwitchRow("Buzz at block times", "Three quick buzzes when a planned block starts or ends", phone.planBuzz) { on ->
                    set { it.copy(planBuzz = on) }; PlanBell.changed(ctx)
                    if (on) Buzzer.play(ctx, Buzz.Event.BLOCK, if (Buzz.clean(phone.buzz) == Buzz.OFF) Buzz.LIGHT else phone.buzz)
                }
                SwitchRow("Do Not Disturb in critical blocks", "On when a critical block starts, off when it ends", phone.criticalDnd) { on ->
                    set { it.copy(criticalDnd = on) }
                    if (on && !access) DndPass.open(ctx)
                    PlanBell.changed(ctx)
                }
                if (phone.criticalDnd && !access) ListRow("Allow Do Not Disturb access", subtitle = "Turn ObsiTime on in the list", onClick = { DndPass.open(ctx) })
            }
            Section("Back to how it was") {
                ListRow("Reset the plan settings", onClick = {
                    val d = PhoneSettings()
                    set {
                        it.copy(
                            planView = d.planView, planAhead = d.planAhead, planDayStart = d.planDayStart, planDayEnd = d.planDayEnd,
                            planSlot = d.planSlot, planLength = d.planLength, planWeekMonday = d.planWeekMonday,
                            planTracked = d.planTracked, planNowLine = d.planNowLine,
                        )
                    }
                })
            }
        }
    }
}
