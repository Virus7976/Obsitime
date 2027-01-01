package app.obsitime.ui

import app.obsitime.data.DayStart
import app.obsitime.data.Hm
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeShared
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.Section
import app.obsitime.ObsiTimeApp
import app.obsitime.data.Buzz
import app.obsitime.data.DayTemplates
import app.obsi.core.ui.TextStep
import kotlinx.coroutines.launch
import app.obsitime.data.PhoneSettings
import app.obsitime.system.Buzzer
import app.obsitime.system.DndPass
import app.obsitime.system.PlanBell
import app.obsitime.data.PlanGrid

/**
 * Settings › Plan: how the Plan page looks and how far ahead it goes. Kept on this phone only; the plan itself is in
 * the daily notes, as Hours keeps it. Day templates are the exception: they live in the shared settings note.
 */
@Composable
fun PlanSettingsScreen(onBack: () -> Unit, say: Say? = null) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    val st by app.tracker.state.collectAsState()
    fun set(f: (PhoneSettings) -> PhoneSettings) = app.phone.update(f)
    fun hour(h: Int) = if (h >= 24) "Midnight" else Hm.of(h * 60)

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
                // Shared with Hours (week-start in ObsiTime.md): the plan's week, week goals, streaks, Review and the report.
                val weekKey = TimeShared.WEEK_START_OF.entries.firstOrNull { it.value == st.shared.weekStart }?.key ?: "mon"
                ChoiceRow(
                    "Week starts on", listOf("mon" to "Monday", "sun" to "Sunday", "sat" to "Saturday"), weekKey,
                    subtitle = "For the plan, week goals and Review, here and in Hours",
                ) { v ->
                    val day = TimeShared.WEEK_START_OF[v] ?: return@ChoiceRow
                    app.tracker.setShared("weekStart") { it.copy(weekStart = day) }
                }
                DayStartRow(st.shared.dayStarts) { v -> app.tracker.setShared("dayStarts") { it.copy(dayStarts = v) } }
            }
            Section("Grid", footer = "The grid still stretches to show a block outside these hours.") {
                ChoiceRow("Grid starts at", (0..12).map { "$it" to hour(it) }, phone.planDayStart.toString()) { v -> set { it.copy(planDayStart = v.toInt()) } }
                ChoiceRow("Grid ends at", (16..24).map { "$it" to hour(it) }, phone.planDayEnd.toString()) { v -> set { it.copy(planDayEnd = v.toInt()) } }
                ChoiceRow(
                    "Slot size", PlanGrid.SLOTS.map { "$it" to TimeDates.duration(it) }, phone.planSlot.toString(),
                    subtitle = "Taps and drags snap to it",
                ) { v -> set { it.copy(planSlot = v.toInt()) } }
                ChoiceRow(
                    "New block length", PlanGrid.LENGTHS.map { "$it" to TimeDates.duration(it) }, phone.planLength.toString(),
                    subtitle = "When you tap instead of drag",
                ) { v -> set { it.copy(planLength = v.toInt()) } }
                SwitchRow("Show tracked time", "Your entries beside the plan; tap one to add details", phone.planTracked) { on -> set { it.copy(planTracked = on) } }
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
            DayTemplatesSection(say)
            Section("Back to how it was") {
                ListRow("Reset the plan settings", onClick = {
                    val d = PhoneSettings()
                    set {
                        it.copy(
                            planView = d.planView, planAhead = d.planAhead, planDayStart = d.planDayStart, planDayEnd = d.planDayEnd,
                            planSlot = d.planSlot, planLength = d.planLength,
                            planTracked = d.planTracked, planNowLine = d.planNowLine, planZoom = d.planZoom,
                        )
                    }
                })
            }
        }
    }
}

/**
 * Day starts at (shared `day-starts`, as Hours reads it): midnight, 03:00, 04:00, 05:00 or any time before noon.
 * Tracking after midnight then still counts for the day before, everywhere the app decides which day it is.
 */
@Composable
private fun DayStartRow(current: String, onSet: (String) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    ChoiceRow("Day starts at", DayStart.choices(current), current, subtitle = "Time after midnight counts for the day before until then") { v ->
        if (v == DayStart.OTHER) typing = true else onSet(v)
    }
    if (typing) {
        val sheet = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        app.obsi.core.ui.SmoothSheet(onDismissRequest = { typing = false }, sheetState = sheet) {
            androidx.compose.foundation.layout.Box(Modifier.navigationBarsPadding()) {
                TextStep("Day starts at", initial = Hm.ofText(current), placeholder = Hm.of(4 * 60 + 30), onBack = { typing = false }) { t ->
                    DayStart.clean(t)?.let { typing = false; onSet(it) }
                }
            }
        }
    }
}

/**
 * Settings › Plan › Day templates: the list (tap one to rename it, set its weekdays or delete it, with Undo), and
 * Fill empty days by themselves. Kept in the shared settings note, so the desktop sees the same list.
 */
@Composable
private fun DayTemplatesSection(say: Say?) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    val st by app.tracker.state.collectAsState()
    val tracker = app.tracker
    var templates by remember { mutableStateOf(runCatching { DayTemplates.parse(phone.cachedShared) }.getOrDefault(emptyList())) }
    LaunchedEffect(Unit) { runCatching { tracker.readTemplates() }.onSuccess { templates = it } }
    var open by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<String?>(null) }

    fun keep(next: List<DayTemplates.Template>, said: String?) {
        val before = templates
        templates = next
        tracker.scope.launch {
            runCatching { tracker.saveTemplates(next) }
                .onSuccess { if (said != null) say?.show(said, "Undo") { templates = before; tracker.scope.launch { runCatching { tracker.saveTemplates(before) } } } }
                .onFailure { e ->
                    say?.show(e.message?.takeIf { it.length < 120 } ?: "Template not saved")
                    runCatching { tracker.readTemplates() }.onSuccess { templates = it }
                }
        }
    }

    Section(
        "Day templates",
        footer = if (templates.isEmpty()) null else "Pick weekdays for a template and an empty day shows it faintly, with one tap to plan it. Applying only fills free time unless you pick Replace.",
    ) {
        when {
            !st.vault -> ListRow("Link your vault to keep day templates", subtitle = "They live in your settings note, next to your paths")
            templates.isEmpty() -> ListRow(
                "No templates yet",
                subtitle = "Plan a day you like, then on the Plan page open Fill the day and pick Save this day as a template",
            )
            else -> templates.forEach { t -> ListRow(t.name, subtitle = templateWords(t), onClick = { open = t.name }) }
        }
        if (st.vault) SwitchRow(
            "Fill empty days by themselves",
            if (phone.planFillEmpty) "An empty day takes its weekday's template once, with Undo" else "Off: an empty day only shows its template until you tap",
            phone.planFillEmpty,
        ) { on -> app.phone.update { it.copy(planFillEmpty = on) } }
    }

    open?.let { name ->
        val t = templates.firstOrNull { DayTemplates.same(it.name, name) }
        if (t == null) { open = null; return@let }
        TemplateSheet(
            t,
            onRename = { renaming = t.name },
            onDays = { d -> keep(DayTemplates.setDays(templates, t.name, d), null) },
            onDelete = { open = null; keep(DayTemplates.remove(templates, t.name), "Deleted ${t.name}") },
            onDismiss = { open = null },
        )
    }
    renaming?.let { from ->
        TemplateNameSheet(
            title = "Rename $from", initial = from,
            problem = { DayTemplates.nameProblem(templates, it, except = from) },
            onDismiss = { renaming = null },
            onSave = { to ->
                renaming = null
                keep(DayTemplates.rename(templates, from, to), "Renamed to $to")
                open = to
            },
        )
    }
}
