package app.obsitime.ui

import app.obsitime.data.GoalCell
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Smartphone
import app.obsitime.wallpaper.ScreensScreen
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import app.obsi.core.time.TimePaths
import app.obsitime.data.SettingChoices
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.notify.TimeLinks
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.obsi.core.ui.AiPanel
import app.obsi.core.ui.UpdateReadySheet
import app.obsi.core.ui.WhatsNewAfterUpdate
import app.obsi.core.ui.DrawerMenu
import app.obsi.core.ui.FloatingTabs
import app.obsi.core.ui.ObsiSnackbar
import app.obsi.core.ui.undoNotice
import app.obsi.core.ui.MenuItem
import app.obsi.core.ui.Onboarding
import app.obsi.core.ui.RoundIconButton
import app.obsi.core.ui.ScreenTitle
import app.obsi.core.ui.SettingsEntry
import app.obsi.core.ui.SettingsScreen
import app.obsi.core.ui.Space
import app.obsi.core.ui.TabItem
import app.obsitime.ObsiTimeApp
import app.obsitime.system.WakeAlarm
import app.obsitime.system.RateNudge
import kotlinx.coroutines.launch

/** The pages that open over the tabs, newest on top. */
enum class Page { Settings, Storage, Reminders, Import, Paths, Data, Log, Ai, Widgets, Plan, PlanSettings, Wallpaper, Goals, Alarm }

/** Shows a message with an action (Undo) at the bottom, from any screen. */
class Say(
    val host: SnackbarHostState, private val scope: kotlinx.coroutines.CoroutineScope,
    /** Where messages go when no snackbar is on screen (a sheet opened from the widget): a toast. */
    private val toast: ((String) -> Unit)? = null,
) {
    fun show(text: String, action: String? = null, onAction: () -> Unit = {}) {
        toast?.let { it(text); return }
        // Undo is the same three-second notice as in every Obsi app.
        if (action == "Undo") { scope.undoNotice(host, text, onAction); return }
        scope.launch {
            host.currentSnackbarData?.dismiss()
            // An action alone makes Material keep the message up for ever; it leaves on its own like everywhere else.
            val r = host.showSnackbar(
                text, actionLabel = action, withDismissAction = action == null,
                duration = if (action != null) androidx.compose.material3.SnackbarDuration.Long else androidx.compose.material3.SnackbarDuration.Short,
            )
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) onAction()
        }
    }
}

/** How high the tab row stands over the navigation bar: 60dp tabs, 4dp around them, 8dp under (core's HomeDock). */
private val DockHeight = 72.dp


/**
 * The frame, the same as ObsiRead's and ObsiTube's: the page's name big at the top with round buttons at the
 * right, the floating tabs at the bottom with the round search beside them, and pages that open over it all.
 *
 * Two tabs: the time log (home) and Review. Search is the Log: every entry, found by path, #tag or note.
 * The time log's Start (or the running block with Stop) rests just above the tabs, in the same thumb spot.
 * The top bar holds what ObsiRead's holds: add, and Settings. Paths live in Settings; Day off in Start's hold.
 */
@Composable
fun TimeApp() {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val settings by app.settings.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    val state by app.tracker.state.collectAsState()
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val say = remember { Say(snack, scope) }
    LaunchedEffect(Unit) { app.tracker.notices.collect { say.show(it) } }

    // "Import old time" on the last first-run page opens Import once the app is up.
    var importAfterOnboarding by rememberSaveable { mutableStateOf(false) }
    if (Onboarding.needed(settings) || !phone.onboarded) {
        TimeOnboarding(onDone = { openImport ->
            importAfterOnboarding = openImport
            app.phone.update { it.copy(onboarded = true) }
            scope.launch { runCatching { app.tracker.load() } }
        })
        return
    }

    // What changed after an update, then "Update ready" with Install when a new release is out: the same
    // sheets as ObsiTube and ObsiRead. Each time the app comes to the front it looks again (at most every 12 h).
    WhatsNewAfterUpdate()
    UpdateReadySheet()
    // Notifications skipped at first run: asked again, once, the first time something starts.
    val notifyAsk = rememberNotifyAsk()
    var wasRunning by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(state.loaded, state.running != null) {
        if (!state.loaded) return@LaunchedEffect
        val r = state.running != null
        if (wasRunning == false && r) notifyAsk.forFirstStart(say)
        wasRunning = r
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) app.updates.onAppFront() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    var tab by rememberSaveable { mutableStateOf("today") }
    if (tab != "today" && tab != "review") tab = "today"
    val stack = remember { mutableStateListOf<Page>() }
    var focusEntry by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showGaps by remember { mutableStateOf(false) }
    val link by MainActivity.link.collectAsState()
    LaunchedEffect(link) {
        val l = link ?: return@LaunchedEffect
        stack.clear()
        tab = "today"
        when (l.open) {
            TimeLinks.OPEN_ENTRY -> focusEntry = l.date to l.entry
            TimeLinks.OPEN_GAPS -> showGaps = true
            RateNudge.OPEN -> PlanNav.rate(todayYmd())
            "plan" -> PlanNav.plan()
            WakeAlarm.OPEN -> { stack.add(Page.Settings); stack.add(Page.Alarm) }
        }
        MainActivity.link.value = null
    }
    // Keyboard shortcuts (Ctrl + key, see KeyMap): pages here, time log actions on the time log.
    var keysHelp by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        MainActivity.keys.collect { k ->
            when (k) {
                "log" -> { stack.clear(); tab = "today" }
                "review" -> { stack.clear(); tab = "review" }
                "search" -> { if (stack.lastOrNull() != Page.Log) stack.add(Page.Log) }
                "settings" -> { if (stack.lastOrNull() != Page.Settings) stack.add(Page.Settings) }
                "keys" -> { keysHelp = true }
                "add" -> { stack.clear(); tab = "today"; TimeLogNav.addPast() }
                "plan" -> PlanNav.plan()
                "rate" -> PlanNav.rate(todayYmd())
                else -> { stack.clear(); tab = "today"; TimeLogNav.key(k) }
            }
        }
    }
    // The Plan page and Rate the day, asked for from Today's card, a notification, a key or a rated day.
    val askPlan by PlanNav.askPlan.collectAsState()
    LaunchedEffect(askPlan) {
        val d = askPlan ?: return@LaunchedEffect
        PlanNav.askPlan.value = null
        PlanNav.day.value = d
        if (stack.lastOrNull() != Page.Plan) stack.add(Page.Plan)
    }
    val rateFor by PlanNav.askRate.collectAsState()
    LaunchedEffect(importAfterOnboarding) { if (importAfterOnboarding) { importAfterOnboarding = false; stack.add(Page.Import) } }
    LaunchedEffect(state.error) { state.error?.let { say.show(it); app.tracker.clearError() } }
    BackHandler(enabled = stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
    // Back on Review goes to the time log first, then out.
    BackHandler(enabled = stack.isEmpty() && tab != "today") { tab = "today" }
    val back: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AnimatedContent(stack.lastOrNull(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "page") { page ->
            when (page) {
                null -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    TopBar(
                        title = if (tab == "review") "Review" else "Time log",
                        home = tab == "today",
                        onAddPast = { TimeLogNav.addPast() },
                        onPlan = { PlanNav.plan() },
                        onSettings = { stack.add(Page.Settings) },
                    )
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            "review" -> ReviewScreen()
                            else -> TodayScreen(
                                say = say,
                                focus = focusEntry, onFocused = { focusEntry = null },
                                showGaps = showGaps, onGapsShown = { showGaps = false },
                                openSettings = { stack.add(Page.Settings) },
                            )
                        }
                    }
                }
                Page.Log -> Box(Modifier.fillMaxSize().statusBarsPadding()) { LogScreen(say, onBack = back) }
                Page.Settings -> {
                // Each row says what it is set to now, so you need not open it to know.
                val tst by app.tracker.state.collectAsState()
                val storageValue = SettingChoices.STORAGE.firstOrNull { it.first == tst.shared.storage.id }?.second
                val pathCount = remember(tst.known, tst.rows) {
                    (tst.known + tst.rows.values.map { it.path }).flatMap { TimePaths.ancestors(it) }.map { TimePaths.keyOf(it) }.distinct().size
                }
                val goalCount = remember(tst.rows) { tst.rows.values.count { !it.archived && GoalCell.parse(it.goal) != null } }
                SettingsScreen(
                    onBack = back,
                    onEditTemplate = {},
                    // Core puts "Your Obsi apps" first, then these, then its own rows. The reading apps' rows stay
                    // out by themselves: ObsiTime's brand has no clips.
                    appPages = listOf(
                        // What you track, what you aim for, when you plan it, how it reaches you, where it lives.
                        SettingsEntry("paths", "Paths", "Names, colours and keywords of what you track", Icons.Rounded.AccountTree, value = pathCount.takeIf { it > 0 }?.toString()),
                        SettingsEntry("goals", "Goals", "Time or counts to aim for, and their reminders", Icons.Rounded.Flag, value = goalCount.takeIf { it > 0 }?.toString()),
                        SettingsEntry("plan", "Plan", "Day templates, views, slots, and buzz or Do Not Disturb at block times", Icons.Rounded.Today),
                        SettingsEntry(
                            "alarm", "Alarm", "Wake up before the first block of your plan", Icons.Rounded.Alarm,
                            value = phone.wakeNext?.takeIf { phone.wakeOn }?.let { WakeAlarm.clock(it.at) },
                        ),
                        SettingsEntry("reminders", "Notifications", "Buzz, reminders and the evening notice", Icons.Rounded.Notifications),
                        SettingsEntry("widgets", "Widgets", "What they suggest, and your list and parts of each", Icons.Rounded.Widgets),
                        SettingsEntry("wallpaper", "Screens", "Lock screen, wallpaper and screen saver", Icons.Rounded.Smartphone),
                        SettingsEntry("storage", "Storage", "Daily notes, month or year files, totals", Icons.Rounded.Storage, value = storageValue),
                        SettingsEntry("data", "Export and import", "Export, import, backup, automation", Icons.Rounded.ImportExport),
                    ),
                    onAppPage = { id ->
                        stack.add(when (id) { "storage" -> Page.Storage; "reminders" -> Page.Reminders; "data" -> Page.Data; "import" -> Page.Import; "widgets" -> Page.Widgets; "plan" -> Page.PlanSettings; "wallpaper" -> Page.Wallpaper; "goals" -> Page.Goals; "alarm" -> Page.Alarm; else -> Page.Paths })
                    },
                )
                }
                Page.Storage -> StorageScreen(say, onBack = back)
                Page.Reminders -> RemindersScreen(onBack = back, openAi = { stack.add(Page.Ai) }, openGoals = { stack.add(Page.Goals) }, openAlarm = { stack.add(Page.Alarm) }, openScreens = { stack.add(Page.Wallpaper) })
                // Core's AI service page on its own, from Notifications' "Add tags for me": Back returns there.
                Page.Ai -> Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
                    DataPageTop("AI service", back)
                    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) { AiPanel() }
                }
                Page.Import -> ImportScreen(say, onBack = back)
                Page.Data -> DataScreen(say, onBack = back, openImport = { stack.add(Page.Import) })
                Page.Paths -> PathsScreen(say, onBack = back)
                Page.Widgets -> WidgetsScreen(onBack = back)
                Page.Plan -> PlanScreen(say, onBack = back, onManageTemplates = { stack.add(Page.PlanSettings) })
                Page.PlanSettings -> PlanSettingsScreen(onBack = back, say = say)
                Page.Wallpaper -> ScreensScreen(onBack = back)
                Page.Goals -> GoalsScreen(say, onBack = back)
                Page.Alarm -> AlarmScreen(onBack = back, say = say)
            }
        }
        // Stop or a switch anywhere in the app: its questions, one at a time.
        AfterStopHost(say)
        // The tab you are on tapped again: back to the top of that tab.
        if (stack.isEmpty()) Dock(
            tab, onTab = { tab = it },
            // With overlapping days out of sight (the count on the tab), the tap opens the newest of them to fix.
            onReselect = { if (it != "today") ReviewNav.toTop() else if (TimeLogNav.overlapsAway.value > 0) TimeLogNav.fixOverlaps() else TimeLogNav.toTop() },
            onSearch = { stack.add(Page.Log) },
        )
        // Notices sit above whatever is at the bottom: on the time log that is Start or Stop, so they never cover it.
        val above = when {
            stack.isNotEmpty() -> Space.s
            tab == "today" -> ControlsLift + (if (state.running == null) StartPillHeight else if (phone.cardFolded) SlimBarHeight else RunningPanelHeight) + Space.s
            else -> DockHeight + Space.s
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = above)) { ObsiSnackbar(it) }
        if (keysHelp) KeysSheet(onDismiss = { keysHelp = false })
        rateFor?.let { d -> ReviewDaySheet(d, say, onDismiss = { PlanNav.askRate.value = null }) }
        val colourFor by PathColour.ask.collectAsState()
        colourFor?.let { p -> PathColourSheet(p, onDismiss = { PathColour.ask.value = null }) }
    }
}

/** The page's name at the left, round buttons at the right: Plan today and Add past entry on the time log, then Settings, like ObsiRead. */
@Composable
private fun TopBar(
    title: String,
    home: Boolean,
    onAddPast: () -> Unit,
    onPlan: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = Space.gutter, end = Space.gutter, top = Space.s, bottom = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        // On the time log, a tap on the title goes back to the top (as on the Time log tab).
        Box(
            Modifier.weight(1f).then(
                if (!home) Modifier else Modifier.clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null, onClickLabel = "Back to the top", onClick = { TimeLogNav.toTop() },
                ),
            ),
        ) { ScreenTitle(title) }
        if (home) RoundIconButton(Icons.Rounded.Today, "Plan today", onPlan)
        if (home) RoundIconButton(Icons.Rounded.Add, "Add past entry", onAddPast)
        RoundIconButton(Icons.Rounded.Settings, "Settings", onSettings)
    }
}

/**
 * The bottom of the home screen, laid out like core's HomeDock: the floating tabs, and search as its own circle
 * beside them. Its fade is only as tall as the tabs, so the time log's Start and Stop above it stay crisp
 * (HomeDock's fade is sized for a media bar and would wash over them).
 */
@Composable
private fun BoxScope.Dock(tab: String, onTab: (String) -> Unit, onReselect: (String) -> Unit, onSearch: () -> Unit) {
    val page = MaterialTheme.colorScheme.surface
    val overlapsAway by TimeLogNav.overlapsAway.collectAsState()
    Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .height(DockHeight + Space.s + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding())
            .background(Brush.verticalGradient(0f to page.copy(alpha = 0f), 0.45f to page.copy(alpha = 0.92f), 1f to page)),
    )
    Row(
        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.systemBars).padding(bottom = Space.s)
            .padding(horizontal = Space.gutter, vertical = Space.xs).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            FloatingTabs(
                tabs = listOf(
                    TabItem("today", "Time log", Icons.AutoMirrored.Rounded.ListAlt, badge = overlapsAway.takeIf { it > 0 }?.toString()),
                    TabItem("review", "Review", Icons.Rounded.Insights),
                ),
                selected = tab,
                onSelect = onTab,
                onReselect = onReselect,
            )
        }
        Surface(
            onClick = onSearch, modifier = Modifier.size(60.dp),
            shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp,
        ) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Search, "Search entries", Modifier.size(26.dp)) } }
    }
}
