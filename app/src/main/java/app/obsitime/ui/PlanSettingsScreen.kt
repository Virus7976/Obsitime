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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.TimeDates
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.Section
import app.obsitime.ObsiTimeApp
import app.obsitime.data.PhoneSettings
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
